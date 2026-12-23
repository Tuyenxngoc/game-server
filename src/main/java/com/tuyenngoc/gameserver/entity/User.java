package com.tuyenngoc.gameserver.entity;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.constant.UserState;
import com.tuyenngoc.gameserver.fight.FightWait;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.TrainingManager;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.DailyMissionManager;
import com.tuyenngoc.gameserver.server.EquipmentManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import com.tuyenngoc.gameserver.server.UserXpManager;
import com.tuyenngoc.gameserver.util.Utils;
import lombok.Getter;
import lombok.Setter;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Getter
@Setter
public class User {
    // shopOrder dùng chung cho các món cùng bộ (bạc, vàng, kim cương...) nên đóng vai trò mã bộ
    private static final Comparator<EquipmentChest> EQUIPMENT_DISPLAY_ORDER = Comparator
            .comparingInt((EquipmentChest e) -> e.getEquipment().getCharacterId())
            .thenComparingInt(e -> e.getEquipment().getShopOrder())
            .thenComparingInt(e -> e.getEquipment().getEquipType())
            .thenComparingInt(EquipmentChest::getVipLevel)
            .thenComparingInt(EquipmentChest::getKey);
    private static final Comparator<SpecialItemChest> SPECIAL_ITEM_DISPLAY_ORDER =
            Comparator.comparingInt(i -> i.getItem().getId());

    private final Session session;
    private final MessageSender messageSender;
    private volatile UserState state = UserState.WAITING;
    private String accountId;
    private int userId;
    private String username;
    private short clanId;
    private int xu;
    private int luong;
    private int cup;
    private int rank;
    private volatile boolean isLogged;
    private boolean isChestLocked;
    private boolean isInvitationLocked;
    private byte activeCharacterId;
    private int eventPoint;
    private byte materialsPurchased;
    private short equipmentPurchased;
    private LocalDateTime xpX2Time;
    private long[] userCharacterIds;
    private boolean[] ownedCharacters;
    private int[] levels;
    private int[] xps;
    private int[] points;
    private short[][] addedPoints;
    private byte[] fightItems;
    private int[][] equipData;
    private int[] mission;
    private byte[] missionLevel;
    private DailyMissionState dailyMissionState;
    private EquipmentChest[][] characterEquips;
    private Set<Integer> friends;
    private Map<Byte, SpecialItemChest> specialItemChest;
    private Map<Integer, EquipmentChest> equipmentChest;
    private volatile FightWait fightWait;
    private TrainingManager trainingManager;
    private boolean bot;
    private volatile long mutationVersion = 0;
    private volatile long savedVersion = 0;

    public User(Session session, MessageSender messageSender) {
        this.session = session;
        this.messageSender = messageSender;
    }

    public synchronized int addFriend(int friendId, int maxFriends) {
        if (friends.size() >= maxFriends) {
            return 2;
        }
        if (!friends.add(friendId)) {
            return 1;
        }
        markDirty();
        return 0;
    }

    public synchronized boolean removeFriend(int friendId) {
        boolean removed = friends.remove(friendId);
        if (removed) {
            markDirty();
        }
        return removed;
    }

    public synchronized void markDirty() {
        if (!bot) {
            mutationVersion++;
        }
    }

    public synchronized void markSaved(long versionSnapshot) {
        if (versionSnapshot > savedVersion) {
            savedVersion = versionSnapshot;
        }
    }

    public synchronized void resetDirtyState() {
        savedVersion = mutationVersion;
    }

    public boolean isDirty() {
        return !bot && mutationVersion != savedVersion;
    }

    public boolean isNotWaiting() {
        return !state.equals(UserState.WAITING);
    }

    public boolean hasClan() {
        return clanId > 0;
    }

    public int getCurrentLevelPercent() {
        return UserXpManager.calculateLevelPercent(getCurrentXp(), getCurrentLevel());
    }

    public int getCurrentRequiredXp() {
        return UserXpManager.getNextLevelRequiredXp(getCurrentLevel());
    }

    public int getCurrentLevel() {
        return levels[activeCharacterId];
    }

    public int getCurrentXp() {
        return xps[activeCharacterId];
    }

    public int getCurrentPoint() {
        return points[activeCharacterId];
    }

    public short[] getCurrentAddedPoints() {
        return addedPoints[activeCharacterId];
    }

    public synchronized void updateXu(int xuUp) {
        if (bot || xuUp == 0) {
            return;
        }
        long sum = (long) xuUp + xu;
        if (sum > GameConstants.MAX_XU) {
            xu = GameConstants.MAX_XU;
        } else if (sum < GameConstants.MIN_XU) {
            xu = GameConstants.MIN_XU;
        } else {
            xu = (int) sum;
        }
        markDirty();

        if (messageSender != null) {
            sendUpdateMoney();
        }
    }

    public synchronized void updateLuong(int luongUp) {
        if (bot || luongUp == 0) {
            return;
        }
        long sum = (long) luongUp + luong;
        if (sum > GameConstants.MAX_LUONG) {
            luong = GameConstants.MAX_LUONG;
        } else if (sum < GameConstants.MIN_LUONG) {
            luong = GameConstants.MIN_LUONG;
        } else {
            luong = (int) sum;
        }
        markDirty();

        if (messageSender != null) {
            sendUpdateMoney();
        }
    }

    public synchronized void updateCup(int cupUp) {
        if (bot || cupUp == 0) {
            return;
        }
        long sum = (long) cupUp + cup;
        if (sum > GameConstants.MAX_CUP) {
            cup = GameConstants.MAX_CUP;
        } else if (sum < GameConstants.MIN_CUP) {
            cup = GameConstants.MIN_CUP;
        } else {
            cup = (int) sum;
        }
        markDirty();

        if (messageSender != null) {
            sendUpdateCup(cupUp);
        }
    }

    public boolean hasActiveXpX2() {
        return xpX2Time != null && xpX2Time.isAfter(LocalDateTime.now());
    }

    public int applyPersonalXpMultiplier(int xpUp) {
        if (bot || xpUp <= 0) {
            return 0;
        }
        long multiplied = hasActiveXpX2() ? (long) xpUp * 2L : xpUp;
        return (int) Math.min(multiplied, GameConstants.MAX_XP);
    }

    public synchronized void updateXp(int xpUp) {
        updateXp(xpUp, false);
    }

    public synchronized void updateXp(int xpUp, boolean isXpMultiplier) {
        if (bot || xpUp <= 0) {
            return;
        }

        int effectiveXp = isXpMultiplier ? applyPersonalXpMultiplier(xpUp) : xpUp;

        int oldXp = getCurrentXp();
        long totalXp = (long) effectiveXp + oldXp;
        if (totalXp > GameConstants.MAX_XP) {
            totalXp = GameConstants.MAX_XP;
        }

        int currentLevel = getCurrentLevel();
        int newLevel = UserXpManager.getLevelByXP(totalXp);

        int levelDiff = newLevel - currentLevel;
        if (levelDiff > 0) {
            levels[activeCharacterId] = newLevel;
            points[activeCharacterId] += levelDiff * GameConstants.POINT_ON_LEVEL;
        }
        xps[activeCharacterId] = (int) totalXp;
        markDirty();

        if (messageSender != null) {
            sendUpdateXp(effectiveXp, levelDiff > 0);
        }
    }

    public short[] getEquips() {
        short[] equips = new short[5];
        EquipmentChest[] equipEntries = characterEquips[activeCharacterId];

        if (equipEntries[5] != null && !equipEntries[5].isExpired() && equipEntries[5].getEquipment().isDisguise()) {
            short[] disguiseIndexes = equipEntries[5].getEquipment().getDisguiseEquippedIndexes();
            System.arraycopy(disguiseIndexes, 0, equips, 0, 5);
        } else {
            for (byte i = 0; i < 5; i++) {
                if (equipEntries[i] != null && !equipEntries[i].isExpired() && !equipEntries[i].getEquipment().isDisguise()) {
                    equips[i] = equipEntries[i].getEquipment().getEquipIndex();
                } else if (EquipmentManager.equipDefault != null
                        && EquipmentManager.equipDefault[activeCharacterId] != null
                        && EquipmentManager.equipDefault[activeCharacterId][i] != null) {
                    equips[i] = EquipmentManager.equipDefault[activeCharacterId][i].getEquipIndex();
                } else {
                    equips[i] = -1;
                }
            }
        }
        return equips;
    }

    public synchronized void updateFightItems(byte itemIndex, byte quantity) {
        if (bot || itemIndex < 0 || itemIndex >= fightItems.length) {
            return;
        }

        fightItems[itemIndex] += quantity;
        if (fightItems[itemIndex] < 0) {
            fightItems[itemIndex] = 0;
        }
        byte maxItem = GameConstants.MAX_FIGHT_ITEM_QUANTITY;
        if (fightItems[itemIndex] > maxItem) {
            fightItems[itemIndex] = maxItem;
        }
        fightItems[0] = fightItems[1] = maxItem;
        markDirty();
    }

    public synchronized void addEquipment(EquipmentChest addEquipment) {
        if (bot || addEquipment == null) {
            return;
        }

        addEquipment.setPurchaseDate(LocalDateTime.now());
        addEquipment.setInUse(false);
        if (addEquipment.getAddPoints() == null) {
            byte[] templatePoints = addEquipment.getEquipment().getAddPoints();
            addEquipment.setAddPoints(templatePoints != null ? templatePoints.clone() : new byte[5]);
        }
        if (addEquipment.getAddPercents() == null) {
            byte[] templatePercents = addEquipment.getEquipment().getAddPercents();
            addEquipment.setAddPercents(templatePercents != null ? templatePercents.clone() : new byte[5]);
        }
        addEquipment.setEmptySlot((byte) 3);
        addEquipment.setSlots(new byte[]{-1, -1, -1});
        int key;
        do {
            key = (userId << 16) | (equipmentPurchased & 0xFFFF);
            equipmentPurchased++;
        } while (equipmentChest.containsKey(key));
        addEquipment.setKey(key);
        addEquipmentChest(addEquipment);

        try {
            Message ms = new Message(Cmd.BUY_EQUIP);
            DataOutputStream ds = ms.writer();
            ds.writeByte(0);
            ds.writeInt(addEquipment.getKey());
            ds.writeByte(addEquipment.getEquipment().getCharacterId());
            ds.writeByte(addEquipment.getEquipment().getEquipType());
            ds.writeShort(addEquipment.getEquipment().getEquipIndex());
            ds.writeUTF(addEquipment.getEquipment().getName());
            ds.writeByte(addEquipment.getAddPoints().length * 2);
            for (int i = 0; i < addEquipment.getAddPoints().length; i++) {
                ds.writeByte(addEquipment.getAddPoints()[i]);
                ds.writeByte(addEquipment.getAddPercents()[i]);
            }
            ds.writeByte(addEquipment.getEquipment().getExpirationDays());
            ds.writeByte(addEquipment.getEquipment().isDisguise() ? 1 : 0);
            ds.writeByte(addEquipment.getVipLevel());
            ds.flush();
            if (messageSender != null) {
                messageSender.sendTo(this, ms);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public synchronized void updateInventory(
            EquipmentChest updateEquip,
            EquipmentChest removeEquip,
            List<SpecialItemChest> addItems,
            List<SpecialItemChest> removeItems
    ) {
        if (bot) {
            return;
        }
        try {
            ByteArrayOutputStream bas = new ByteArrayOutputStream();
            DataOutputStream ds = new DataOutputStream(bas);
            int updateQuantity = 0;

            if (updateEquip != null) {
                updateQuantity++;
                ds.writeByte(2);
                ds.writeInt(updateEquip.getKey());
                ds.writeByte(updateEquip.getAddPoints().length * 2);
                for (byte i = 0; i < updateEquip.getAddPoints().length; i++) {
                    ds.writeByte(updateEquip.getAddPoints()[i]);
                    ds.writeByte(updateEquip.getAddPercents()[i]);
                }
                ds.writeByte(updateEquip.getEmptySlot());
                ds.writeByte(updateEquip.getRemainingDays());
            }

            if (removeEquip != null) {
                equipmentChest.remove(removeEquip.getKey());

                updateQuantity++;
                ds.writeByte(0);
                ds.writeInt(removeEquip.getKey());
                ds.writeByte(1);
            }

            if (addItems != null) {
                for (SpecialItemChest newItem : addItems) {
                    if (newItem.getQuantity() <= 0) {
                        continue;
                    }
                    SpecialItemChest existingItem = getSpecialItemById(newItem.getItem().getId());
                    if (existingItem != null) {
                        existingItem.increaseQuantity(newItem.getQuantity());
                    } else {
                        addSpecialItemChest(newItem);
                    }

                    updateQuantity++;
                    ds.writeByte(newItem.getQuantity() > 1 ? 3 : 1);
                    ds.writeByte(newItem.getItem().getId());
                    if (newItem.getQuantity() > 1) {
                        ds.writeByte(newItem.getQuantity());
                    }
                    ds.writeUTF(newItem.getItem().getName());
                    ds.writeUTF(newItem.getItem().getDetail());
                }
            }

            if (removeItems != null) {
                for (SpecialItemChest itemToRemove : removeItems) {
                    if (itemToRemove.getQuantity() <= 0) {
                        continue;
                    }
                    SpecialItemChest existingItem = getSpecialItemById(itemToRemove.getItem().getId());
                    if (existingItem == null) {
                        continue;
                    }
                    existingItem.decreaseQuantity(itemToRemove.getQuantity());
                    if (existingItem.getQuantity() <= 0) {
                        specialItemChest.remove(itemToRemove.getItem().getId());
                    }

                    updateQuantity++;
                    ds.writeByte(0);
                    ds.writeInt(itemToRemove.getItem().getId());
                    ds.writeByte(itemToRemove.getQuantity());
                }
            }

            ds.flush();
            bas.flush();

            if (updateQuantity == 0) {
                return;
            }
            markDirty();

            Message ms = new Message(Cmd.INVENTORY_UPDATE);
            ds = ms.writer();
            ds.writeByte(updateQuantity);
            ds.write(bas.toByteArray());
            ds.flush();
            if (messageSender != null) {
                messageSender.sendTo(this, ms);
            }
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public synchronized void updatePoints(short[] pointsToAdd, int totalPointsToSubtract) {
        for (int i = 0; i < 5; i++) {
            addedPoints[activeCharacterId][i] += pointsToAdd[i];
        }
        points[activeCharacterId] -= totalPointsToSubtract;
        markDirty();
    }

    public enum MissionClaimResult {
        SUCCESS,
        NOT_FOUND,
        NOT_COMPLETED,
        ALREADY_COMPLETED
    }

    public synchronized void updateMission(int missionType, int quantity) {
        if (bot || quantity <= 0 || mission == null || missionType < 0 || missionType >= mission.length) {
            return;
        }
        long sum = (long) mission[missionType] + quantity;
        int nextValue = sum > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) sum;
        if (nextValue != mission[missionType]) {
            mission[missionType] = nextValue;
            markDirty();
        }
    }

    public synchronized MissionClaimResult claimMission(Mission missionEntry) {
        if (bot || missionEntry == null || mission == null || missionLevel == null) {
            return MissionClaimResult.NOT_FOUND;
        }
        byte missionType = missionEntry.getType();
        if (missionType < 0 || missionType >= mission.length || missionType >= missionLevel.length) {
            return MissionClaimResult.NOT_FOUND;
        }

        byte currentLevel = missionLevel[missionType] < 1 ? 1 : missionLevel[missionType];
        byte requiredLevel = missionEntry.getLevel();
        if (currentLevel > requiredLevel) {
            return MissionClaimResult.ALREADY_COMPLETED;
        }
        if (currentLevel < requiredLevel) {
            return MissionClaimResult.NOT_COMPLETED;
        }
        if (mission[missionType] < missionEntry.getRequirement()) {
            return MissionClaimResult.NOT_COMPLETED;
        }

        if (currentLevel < Byte.MAX_VALUE) {
            missionLevel[missionType] = (byte) (currentLevel + 1);
        }
        markDirty();

        if (missionEntry.getRewardXu() > 0) {
            updateXu(missionEntry.getRewardXu());
        }
        if (missionEntry.getRewardLuong() > 0) {
            updateLuong(missionEntry.getRewardLuong());
        }
        if (missionEntry.getRewardXp() > 0) {
            updateXp(missionEntry.getRewardXp());
        }
        if (missionEntry.getRewardCup() > 0) {
            updateCup(missionEntry.getRewardCup());
        }
        return MissionClaimResult.SUCCESS;
    }

    public synchronized DailyMissionState ensureDailyMissionsCurrent() {
        return ensureDailyMissionsCurrent(LocalDate.now());
    }

    /**
     * Đảm bảo bộ nhiệm vụ hằng ngày của người chơi luôn là của ngày {@code today}.
     * Nếu chưa có hoặc đã sang ngày mới (kể cả khi đang treo online qua 00:00),
     * tự động random lại bộ nhiệm vụ mới và đánh dấu dirty để lưu DB.
     */
    public synchronized DailyMissionState ensureDailyMissionsCurrent(LocalDate today) {
        if (bot || today == null) {
            return null;
        }
        if (DailyMissionManager.DAILY_MISSIONS.isEmpty() || DailyMissionManager.DAILY_MISSION_COUNT <= 0) {
            return dailyMissionState;
        }
        if (dailyMissionState == null
                || dailyMissionState.getDate() == null
                || !dailyMissionState.getDate().equals(today)
                || dailyMissionState.getEntries() == null
                || dailyMissionState.getEntries().isEmpty()) {
            List<DailyMission> picked = DailyMissionManager.pickRandomDailyMissions(
                    DailyMissionManager.DAILY_MISSION_COUNT);
            DailyMissionState fresh = new DailyMissionState();
            fresh.setDate(today);
            List<DailyMissionState.Entry> entries = new ArrayList<>(picked.size());
            for (DailyMission dm : picked) {
                entries.add(new DailyMissionState.Entry(dm.getId(), 0, false));
            }
            fresh.setEntries(entries);
            dailyMissionState = fresh;
            markDirty();
        }
        return dailyMissionState;
    }

    public synchronized void updateDailyMission(byte dailyMissionType, int quantity) {
        updateDailyMission(dailyMissionType, quantity, LocalDate.now());
    }

    public synchronized void updateDailyMission(byte dailyMissionType, int quantity, LocalDate today) {
        if (bot || quantity <= 0) {
            return;
        }
        DailyMissionState state = ensureDailyMissionsCurrent(today);
        if (state == null || state.getEntries() == null) {
            return;
        }
        boolean updated = false;
        for (DailyMissionState.Entry entry : state.getEntries()) {
            if (entry.isClaimed()) {
                continue;
            }
            DailyMission template = DailyMissionManager.getMissionById(entry.getMissionId());
            if (template == null || template.getType() != dailyMissionType) {
                continue;
            }
            int cap = template.getRequirement();
            if (entry.getProgress() >= cap) {
                continue;
            }
            long sum = (long) entry.getProgress() + quantity;
            int next = sum > cap ? cap : (int) sum;
            if (next != entry.getProgress()) {
                entry.setProgress(next);
                updated = true;
            }
        }
        if (updated) {
            markDirty();
        }
    }

    public synchronized MissionClaimResult claimDailyMission(byte protocolMissionId) {
        return claimDailyMission(protocolMissionId, LocalDate.now());
    }

    public synchronized MissionClaimResult claimDailyMission(byte protocolMissionId, LocalDate today) {
        if (bot || protocolMissionId >= 0 || protocolMissionId == Byte.MIN_VALUE) {
            return MissionClaimResult.NOT_FOUND;
        }
        DailyMissionState state = ensureDailyMissionsCurrent(today);
        if (state == null || state.getEntries() == null) {
            return MissionClaimResult.NOT_FOUND;
        }
        byte dailyId = (byte) -protocolMissionId;
        DailyMission template = DailyMissionManager.getMissionById(dailyId);
        if (template == null) {
            return MissionClaimResult.NOT_FOUND;
        }
        DailyMissionState.Entry targetEntry = null;
        for (DailyMissionState.Entry entry : state.getEntries()) {
            if (entry.getMissionId() == dailyId) {
                targetEntry = entry;
                break;
            }
        }
        if (targetEntry == null) {
            return MissionClaimResult.NOT_FOUND;
        }
        if (targetEntry.isClaimed()) {
            return MissionClaimResult.ALREADY_COMPLETED;
        }
        if (targetEntry.getProgress() < template.getRequirement()) {
            return MissionClaimResult.NOT_COMPLETED;
        }

        targetEntry.setClaimed(true);
        markDirty();

        if (template.getRewardXu() > 0) {
            updateXu(template.getRewardXu());
        }
        if (template.getRewardLuong() > 0) {
            updateLuong(template.getRewardLuong());
        }
        if (template.getRewardXp() > 0) {
            updateXp(template.getRewardXp());
        }
        if (template.getRewardCup() > 0) {
            updateCup(template.getRewardCup());
        }
        return MissionClaimResult.SUCCESS;
    }

    public EquipmentChest getEquipmentByKey(int key) {
        return equipmentChest.get(key);
    }

    public SpecialItemChest getSpecialItemById(byte id) {
        return specialItemChest.get(id);
    }

    public synchronized void resetPoints() {
        int total = -30;
        for (short point : addedPoints[activeCharacterId]) {
            total += point;
        }
        addedPoints[activeCharacterId] = new short[]{0, 0, 10, 10, 10};
        points[activeCharacterId] += total;
        markDirty();
    }

    public synchronized void incrementMaterialsPurchased(byte quantity) {
        materialsPurchased += quantity;
        markDirty();
    }

    public short getInventorySpecialItemCount(byte id) {
        SpecialItemChest specialItemChest = getSpecialItemById(id);
        if (specialItemChest == null) {
            return 0;
        }
        return specialItemChest.getQuantity();
    }

    public synchronized void addEquipmentChest(EquipmentChest addEquipmentChest) {
        equipmentChest.put(addEquipmentChest.getKey(), addEquipmentChest);
        markDirty();
    }

    public synchronized void addSpecialItemChest(SpecialItemChest addSpecialItemChest) {
        specialItemChest.put(addSpecialItemChest.getItem().getId(), addSpecialItemChest);
        markDirty();
    }

    public synchronized void addDaysToXpX2Time(int days) {
        LocalDateTime now = LocalDateTime.now();
        if (xpX2Time == null || xpX2Time.isBefore(now)) {
            xpX2Time = now;
        }
        xpX2Time = xpX2Time.plusDays(days);
        markDirty();
    }

    public synchronized boolean hasEquipment(short equipmentId, byte vipLevel) {
        return getEquipment(equipmentId, vipLevel) != null;
    }

    public synchronized EquipmentChest getEquipment(short equipmentId, byte vipLevel) {
        return equipmentChest.values().stream()
                .filter(equip -> equip != null && equip.getEquipment() != null &&
                        equip.getEquipment().getEquipmentId() == equipmentId &&
                        equip.getVipLevel() == vipLevel &&
                        equip.getEmptySlot() == 3 &&
                        !equip.isInUse() &&
                        !equip.isExpired())
                .findFirst()
                .orElse(null);
    }

    public byte getItemFightQuantity(int index) {
        if (index >= 0 && index < fightItems.length) {
            return fightItems[index];
        }
        return 0;
    }

    public short getGunId() {
        if (characterEquips[activeCharacterId][0] != null) {
            return this.characterEquips[activeCharacterId][0].getEquipment().getEquipIndex();
        }
        if (EquipmentManager.equipDefault != null
                && EquipmentManager.equipDefault[activeCharacterId] != null
                && EquipmentManager.equipDefault[activeCharacterId][0] != null) {
            return EquipmentManager.equipDefault[activeCharacterId][0].getEquipIndex();
        }
        return activeCharacterId;
    }

    public int calculateTeamPoints(byte bonusPercent) {
        short percents = bonusPercent;
        short points = addedPoints[activeCharacterId][4];// Điểm cộng thêm cho chỉ số đồng đội

        EquipmentChest[] equippedItems = characterEquips[activeCharacterId];
        for (EquipmentChest equip : equippedItems) {
            if (equip == null || equip.isExpired()) {
                continue;//Bỏ qua nếu trang bị không tồn tại hoặc đã hết hạn
            }

            // Cộng thêm điểm và % cộng thêm từ trang bị đang mặc cho chỉ số đồng đội
            points += equip.getAddPoints()[4];
            percents += equip.getAddPercents()[4];
        }

        // Tính điểm đồng đội: 10 đơn vị mỗi điểm + % cộng thêm từ trang bị và bonusPercent
        int teamPoints = points * 10;
        teamPoints = Utils.calculatePercentBonus(teamPoints, percents);

        return teamPoints;
    }

    public int[] calculateCharacterAbilities(short teamPoints) {
        int[] ability = new int[4];

        // base ability của nhân vật
        short[] source = addedPoints[activeCharacterId];
        int[] baseAbility = new int[source.length];

        for (int i = 0; i < source.length; i++) {
            baseAbility[i] = source[i];
        }

        // cộng điểm team
        for (int i = 0; i < baseAbility.length; i++) {
            baseAbility[i] += teamPoints;
        }

        // tổng điểm và % từ trang bị
        short[] totalPointEquip = new short[5];
        short[] totalPercentEquip = new short[5];

        EquipmentChest[] equippedItems = characterEquips[activeCharacterId];
        for (EquipmentChest equip : equippedItems) {
            if (equip == null || equip.isExpired()) {
                continue;//Bỏ qua nếu trang bị không tồn tại hoặc đã hết hạn
            }

            byte[] addPoints = equip.getAddPoints();
            byte[] addPercents = equip.getAddPercents();

            for (byte i = 0; i < 5; i++) {
                totalPointEquip[i] += addPoints[i];
                totalPercentEquip[i] += addPercents[i];
            }
        }

        // HP
        int hpPoint = baseAbility[0] + totalPointEquip[0];
        ability[0] = Utils.calculatePercentBonus(1000 + hpPoint * 10, totalPercentEquip[0]);

        // DAMAGE
        int damPoint = baseAbility[1] + totalPointEquip[1];
        ability[1] = damPoint / 3 + 100 + totalPercentEquip[1]; // % damage

        // DEFENSE
        int defPoint = baseAbility[2] + totalPointEquip[2];
        ability[2] = Utils.calculatePercentBonus(defPoint * 10, totalPercentEquip[2]);

        // LUCK
        int luckPoint = baseAbility[3] + totalPointEquip[3];
        ability[3] = Utils.calculatePercentBonus(luckPoint * 10, totalPercentEquip[3]);

        return ability;
    }

    /**
     * Damage percent of the active character from its own upgrade points only (no equipment, clan or team points),
     * using the same formula as {@link #calculateCharacterAbilities}.
     */
    public int calculateBaseDamagePercent() {
        short[] points = getCurrentAddedPoints();
        return Math.max(0, points[1]) / 3 + 100;
    }

    /**
     * Max HP scaled by the defense reduction ({@code Player.DEFENSE_HALF_EFFECT_POINT}), from upgrade points only:
     * how much raw damage the active character can absorb without equipment.
     */
    public double calculateBaseEffectiveHp() {
        short[] points = getCurrentAddedPoints();
        int maxHp = 1000 + Math.max(0, points[0]) * 10;
        int defense = Math.max(0, points[2]) * 10;
        return (double) maxHp * (Player.DEFENSE_HALF_EFFECT_POINT + defense) / Player.DEFENSE_HALF_EFFECT_POINT;
    }

    public void addSpecialItem(byte id, short quantity) {
        SpecialItem specialItem = SpecialItemManager.getSpecialItemById(id);
        if (specialItem == null) {
            return;
        }
        SpecialItemChest newItem = new SpecialItemChest(quantity, specialItem);
        updateInventory(null, null, List.of(newItem), null);
    }

    public void sendUpdateMoney() {
        if (bot || messageSender == null) {
            return;
        }
        try {
            Message ms = new Message(Cmd.UPDATE_MONEY);
            DataOutputStream ds = ms.writer();
            ds.writeInt(xu);
            ds.writeInt(luong);
            ds.flush();
            messageSender.sendTo(this, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendUpdateCup(int cupUp) {
        if (bot || messageSender == null) {
            return;
        }
        try {
            Message ms = new Message(Cmd.CUP);
            DataOutputStream ds = ms.writer();
            ds.writeByte(Utils.clamp(cupUp, Byte.MIN_VALUE, Byte.MAX_VALUE));
            ds.writeInt(cup);
            ds.flush();
            messageSender.sendTo(this, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendUpdateXp(int xpUp, boolean updateLevel) {
        if (bot || messageSender == null) {
            return;
        }
        try {
            Message ms = new Message(Cmd.UPDATE_EXP);
            DataOutputStream ds = ms.writer();
            ds.writeInt(xpUp);
            ds.writeInt(getCurrentXp());
            ds.writeInt(getCurrentRequiredXp());
            if (updateLevel) {
                ds.writeByte(1);
                ds.writeByte(getCurrentLevel());
                ds.writeByte(getCurrentLevelPercent());
                ds.writeShort(getCurrentPoint());
            } else {
                ds.writeByte(0);
                ds.writeByte(getCurrentLevelPercent());
            }
            ds.flush();
            messageSender.sendTo(this, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendCharacterInfo() {
        try {
            Message ms = new Message(Cmd.CHARACTOR_INFO);
            DataOutputStream ds = ms.writer();
            ds.writeByte(getCurrentLevel());
            ds.writeByte(getCurrentLevelPercent());
            ds.writeShort(getCurrentPoint());
            for (short point : getCurrentAddedPoints()) {
                ds.writeShort(point);
            }
            ds.writeInt(getCurrentXp());
            ds.writeInt(getCurrentRequiredXp());
            ds.writeInt(cup);
            ds.flush();
            messageSender.sendTo(this, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public void sendEquipInfo() {
        try {
            Message ms = new Message(Cmd.CURR_EQUIP_DBKEY);
            DataOutputStream ds = ms.writer();
            for (int i = 0; i < 5; i++) {
                ds.writeInt(equipData[activeCharacterId][i]);
            }
            ds.flush();
            messageSender.sendTo(this, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    public synchronized void sendInventoryInfo() {
        List<EquipmentChest> equipments = new ArrayList<>(equipmentChest.values());
        equipments.sort(EQUIPMENT_DISPLAY_ORDER);
        List<SpecialItemChest> specialItems = new ArrayList<>(specialItemChest.values());
        specialItems.sort(SPECIAL_ITEM_DISPLAY_ORDER);

        try {
            Message ms = new Message(Cmd.INVENTORY);
            DataOutputStream ds = ms.writer();
            ds.writeByte(equipments.size());
            for (EquipmentChest equipment : equipments) {
                ds.writeInt(equipment.getKey());
                ds.writeByte(equipment.getEquipment().getCharacterId());
                ds.writeByte(equipment.getEquipment().getEquipType());
                ds.writeShort(equipment.getEquipment().getEquipIndex());
                ds.writeUTF(equipment.getEquipment().getName());
                ds.writeByte(equipment.getAddPoints().length * 2);
                for (int j = 0; j < equipment.getAddPoints().length; j++) {
                    ds.writeByte(equipment.getAddPoints()[j]);
                    ds.writeByte(equipment.getAddPercents()[j]);
                }
                ds.writeByte(equipment.getRemainingDays());
                ds.writeByte(equipment.getEmptySlot());
                ds.writeByte(equipment.getEquipment().isDisguise() ? 1 : 0);
                ds.writeByte(equipment.getVipLevel());
            }
            for (int i = 0; i < 5; i++) {
                ds.writeInt(getEquipData()[getActiveCharacterId()][i]);
            }
            ds.flush();
            messageSender.sendTo(this, ms);

            ms = new Message(Cmd.MATERIAL);
            ds = ms.writer();
            ds.writeByte(0);
            ds.writeByte(specialItems.size());
            for (SpecialItemChest item : specialItems) {
                ds.writeByte(item.getItem().getId());
                ds.writeShort(item.getQuantity());
                ds.writeUTF(item.getItem().getName());
                ds.writeUTF(item.getItem().getDetail());
            }
            ds.flush();
            messageSender.sendTo(this, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
}
