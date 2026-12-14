package com.teamobi.mobiarmy2.service;

import com.teamobi.mobiarmy2.constant.GameConstants;
import com.teamobi.mobiarmy2.dao.ClanDAO;
import com.teamobi.mobiarmy2.dto.*;
import com.teamobi.mobiarmy2.dto.json.ClanItemJson;
import com.teamobi.mobiarmy2.entity.ClanItemShop;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.server.ClanItemManager;
import com.teamobi.mobiarmy2.server.ClanXpManager;
import com.teamobi.mobiarmy2.server.HikariCPManager;
import com.teamobi.mobiarmy2.util.Utils;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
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

    private static final ConcurrentHashMap<Short, ReentrantLock> clanLocks = new ConcurrentHashMap<>();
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

    public void updateXp(short clanId, int userId, int xpUp) {
        if (xpUp == 0) {
            return;
        }

        ReentrantLock lock = getClanLock(clanId);
        lock.lock();
        try {
            int currentXp = clanDAO.getXp(clanId);
            long newXp = (long) currentXp + xpUp;
            if (newXp > GameConstants.MAX_XP) {
                newXp = GameConstants.MAX_XP;
            } else if (newXp < 0) {
                newXp = 0;
            }

            int level = ClanXpManager.getLevelByXP(newXp);
            clanDAO.updateXp(clanId, userId, (int) newXp, level);
            if (xpUp > 0) {
                clanDAO.updateClanMemberPoints(clanId, userId, xpUp);
            }
        } finally {
            lock.unlock();
        }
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
