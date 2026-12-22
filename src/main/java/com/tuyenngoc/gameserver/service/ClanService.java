package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.dao.ClanDAO;
import com.tuyenngoc.gameserver.dto.*;
import com.tuyenngoc.gameserver.dto.json.ClanItemJson;
import com.tuyenngoc.gameserver.entity.ClanItemShop;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.server.ClanItemManager;
import com.tuyenngoc.gameserver.server.ClanXpManager;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import com.tuyenngoc.gameserver.util.Utils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;

public class ClanService {

    public enum PurchaseClanItemResult {
        SUCCESS,
        CLAN_NOT_FOUND,
        NOT_AUTHORIZED,
        LEVEL_INSUFFICIENT,
        NOT_ENOUGH_XU,
        NOT_ENOUGH_LUONG,
        ERROR
    }

    private record ClanMemberKey(short clanId, int userId) {
    }

    private static final ConcurrentHashMap<Short, ReentrantLock> clanLocks = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<ClanMemberKey, Long> pendingXp = new ConcurrentHashMap<>();
    private final ClanDAO clanDAO;
    private final HikariCPManager hikariCPManager;
    private final UserPersistenceService userPersistenceService;

    public ClanService(ClanDAO clanDAO, HikariCPManager hikariCPManager, UserPersistenceService userPersistenceService) {
        this.clanDAO = clanDAO;
        this.hikariCPManager = hikariCPManager;
        this.userPersistenceService = userPersistenceService;
    }

    private ReentrantLock getClanLock(short clanId) {
        return clanLocks.computeIfAbsent(clanId, k -> new ReentrantLock());
    }

    /**
     * Queues XP earned by a clan member. Nothing is written to the database until
     * {@link #flushPendingXp()}, so this method never blocks and is safe to call from the fight loop.
     * Calls with {@code clanId <= 0} (no clan) or {@code xpGain <= 0} are ignored.
     */
    public void addXp(short clanId, int userId, int xpGain) {
        if (clanId <= 0 || xpGain <= 0) {
            return;
        }
        pendingXp.merge(new ClanMemberKey(clanId, userId), (long) xpGain, Long::sum);
    }

    /**
     * Writes all queued clan XP to the database, one transaction per clan, and recomputes each clan's level.
     * XP of a clan whose transaction fails stays queued and is retried on the next call.
     *
     * @return number of clans written successfully
     */
    public int flushPendingXp() {
        int flushedClans = 0;
        for (Map.Entry<Short, Map<Integer, Long>> clan : drainPendingXp().entrySet()) {
            short clanId = clan.getKey();
            Map<Integer, Long> gainsByUserId = clan.getValue();
            boolean committed = hikariCPManager.transaction(connection -> {
                for (Map.Entry<Integer, Long> gain : gainsByUserId.entrySet()) {
                    int xpGain = (int) Math.min(gain.getValue(), GameConstants.MAX_XP);
                    clanDAO.addMemberXp(connection, clanId, gain.getKey(), xpGain);
                }
                int totalXp = clanDAO.getXp(connection, clanId);
                clanDAO.updateLevel(connection, clanId, ClanXpManager.getLevelByXP(totalXp));
            });
            if (committed) {
                flushedClans++;
            } else {
                gainsByUserId.forEach((userId, xp) ->
                        pendingXp.merge(new ClanMemberKey(clanId, userId), xp, Long::sum));
            }
        }
        return flushedClans;
    }

    private Map<Short, Map<Integer, Long>> drainPendingXp() {
        Map<Short, Map<Integer, Long>> gainsByClan = new HashMap<>();
        for (ClanMemberKey key : pendingXp.keySet()) {
            // remove() nguyên tử theo từng key: XP fight-loop cộng thêm sau thời điểm này sẽ tạo entry mới
            // và được ghi ở lần flush sau, nên không mất cũng không ghi trùng.
            Long xp = pendingXp.remove(key);
            if (xp != null) {
                gainsByClan.computeIfAbsent(key.clanId(), k -> new HashMap<>()).put(key.userId(), xp);
            }
        }
        return gainsByClan;
    }

    public boolean[] getClanItems(short clanId) {
        boolean[] result = new boolean[ClanItemManager.getClanItemArraySize()];
        LocalDateTime now = LocalDateTime.now();
        ClanItemJson[] items = clanDAO.getClanItems(clanId);
        if (items == null) {
            return result;
        }

        for (ClanItemJson item : items) {
            if (item == null || item.getTime() == null) {
                continue;
            }
            int idx = item.getId() - 1;
            if (idx >= 0 && idx < result.length && item.getTime().isAfter(now)) {
                result[idx] = true;
            }
        }

        return result;
    }

    public PurchaseClanItemResult purchaseClanItem(short clanId, int userId, ClanItemShop clanItemShop, boolean isBuyXu) {
        ReentrantLock lock = getClanLock(clanId);
        lock.lock();
        try {
            AtomicReference<PurchaseClanItemResult> outcome = new AtomicReference<>(PurchaseClanItemResult.ERROR);
            boolean committed = hikariCPManager.transaction(connection -> {
                ClanDAO.ClanPurchaseSnapshot snapshot = clanDAO.getClanPurchaseSnapshotForUpdate(connection, clanId);
                if (snapshot == null) {
                    outcome.set(PurchaseClanItemResult.CLAN_NOT_FOUND);
                    return;
                }
                if (snapshot.masterId() != userId) {
                    outcome.set(PurchaseClanItemResult.NOT_AUTHORIZED);
                    return;
                }
                if (snapshot.level() < clanItemShop.getLevel()) {
                    outcome.set(PurchaseClanItemResult.LEVEL_INSUFFICIENT);
                    return;
                }

                if (isBuyXu) {
                    if (snapshot.xu() < clanItemShop.getXu()) {
                        outcome.set(PurchaseClanItemResult.NOT_ENOUGH_XU);
                        return;
                    }
                    clanDAO.updateXu(connection, clanId, -clanItemShop.getXu());
                    clanDAO.recordClanPurchaseLog(connection, "Mua item đội -" + Utils.getStringNumber(clanItemShop.getXu()) + " xu", userId);
                } else {
                    if (snapshot.luong() < clanItemShop.getLuong()) {
                        outcome.set(PurchaseClanItemResult.NOT_ENOUGH_LUONG);
                        return;
                    }
                    clanDAO.updateLuong(connection, clanId, -clanItemShop.getLuong());
                    clanDAO.recordClanPurchaseLog(connection, "Mua item đội -" + Utils.getStringNumber(clanItemShop.getLuong()) + " lượng", userId);
                }

                ClanItemJson[] items = snapshot.items() != null ? snapshot.items() : new ClanItemJson[0];
                boolean found = false;
                LocalDateTime now = LocalDateTime.now();

                for (ClanItemJson item : items) {
                    if (item != null && item.getId() == clanItemShop.getId()) {
                        if (item.getTime() == null || item.getTime().isBefore(now)) {
                            item.setTime(now);
                        }
                        item.setTime(item.getTime().plusHours(clanItemShop.getTime()));
                        found = true;
                        break;
                    }
                }

                if (!found) {
                    List<ClanItemJson> updatedItems = new ArrayList<>(Arrays.asList(items));
                    ClanItemJson newItem = new ClanItemJson();
                    newItem.setId(clanItemShop.getId());
                    newItem.setTime(now.plusHours(clanItemShop.getTime()));
                    updatedItems.add(newItem);
                    items = updatedItems.toArray(new ClanItemJson[0]);
                }

                clanDAO.updateClanItems(connection, clanId, items);
                outcome.set(PurchaseClanItemResult.SUCCESS);
            });

            return committed ? outcome.get() : PurchaseClanItemResult.ERROR;
        } finally {
            lock.unlock();
        }
    }

    public boolean contributeToClan(User user, int quantity, boolean isXu) {
        short clanId = user.getClanId();
        ReentrantLock lock = getClanLock(clanId);
        lock.lock();
        try {
            if (isXu) {
                user.updateXu(-quantity);
            } else {
                user.updateLuong(-quantity);
            }
            long versionAfterDeduct = user.getMutationVersion();

            boolean success = hikariCPManager.transaction(connection -> {
                userPersistenceService.saveUser(connection, user);
                if (isXu) {
                    clanDAO.updateXu(connection, clanId, quantity);
                    clanDAO.gopClanContribute(connection, "Góp " + Utils.getStringNumber(quantity) + " xu", user.getUserId(), quantity, 0);
                } else {
                    clanDAO.updateLuong(connection, clanId, quantity);
                    clanDAO.gopClanContribute(connection, "Góp " + Utils.getStringNumber(quantity) + " lượng", user.getUserId(), 0, quantity);
                }
            });

            if (success) {
                user.markSaved(versionAfterDeduct);
            } else {
                // Rollback in-memory deduction if DB transaction failed
                if (isXu) {
                    user.updateXu(quantity);
                } else {
                    user.updateLuong(quantity);
                }
            }
            return success;
        } finally {
            lock.unlock();
        }
    }

    public byte[] getClanIconBytes(short clanId) {
        short iconFile = clanDAO.getClanIcon(clanId);
        return Utils.getFile(String.format(GameConstants.CLAN_ICON_PATH, iconFile));
    }

    public ClanInfoDTO getClanInfo(short clanId) {
        return clanDAO.getClanInfo(clanId);
    }

    public TopClanResultDTO getTopClan(byte requestedPage) {
        short count = clanDAO.getCountClan();

        byte page = normalizePage(requestedPage, count, 10);

        List<ClanDTO> topClan = clanDAO.getTopTeams(page);
        return new TopClanResultDTO(page, topClan);
    }

    public int[] getClanMoney(short clanId) {
        return clanDAO.getClanMoney(clanId);
    }

    public ClanMembersResultDTO getClanMembers(short clanId, byte requestedPage) {
        Integer count = clanDAO.getMembersOfClan(clanId);
        if (count == null) return null;

        byte page = normalizePage(requestedPage, count, 10);

        List<ClanMemDTO> members = clanDAO.getClanMember(clanId, page);
        return new ClanMembersResultDTO(page, members);
    }

    private byte normalizePage(byte requestedPage, int totalItems, int pageSize) {
        int totalPages = Math.min(Byte.MAX_VALUE, (int) Math.max(1, Math.ceil((double) totalItems / pageSize)));
        if (requestedPage < 0) return (byte) (totalPages - 1);
        if (requestedPage >= totalPages) return 0;
        return requestedPage;
    }

}
