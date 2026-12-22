package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.config.ServerConfig;
import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.DailyMissionType;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.constant.UserAction;
import com.tuyenngoc.gameserver.entity.*;
import com.tuyenngoc.gameserver.network.InventoryTransactionState;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.EquipmentManager;
import com.tuyenngoc.gameserver.server.ExchangeLimitManager;
import com.tuyenngoc.gameserver.server.FabricateItemManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import com.tuyenngoc.gameserver.util.RandomUtil;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class InventoryMessageHandler extends BaseMessageHandler {
    private final ServerConfig serverConfig;
    private final ExchangeLimitManager exchangeLimitManager;

    public InventoryMessageHandler(ServerConfig serverConfig, ExchangeLimitManager exchangeLimitManager) {
        super();
        this.serverConfig = serverConfig;
        this.exchangeLimitManager = exchangeLimitManager;
    }

    InventoryMessageHandler(MessageSender messageSender, ServerConfig serverConfig, ExchangeLimitManager exchangeLimitManager) {
        super(messageSender);
        this.serverConfig = serverConfig;
        this.exchangeLimitManager = exchangeLimitManager;
    }

    protected int nextGemUpgradeRoll() {
        return RandomUtil.nextInt(100);
    }

    protected int nextFabricateRoll() {
        return RandomUtil.nextInt(100);
    }

    protected LocalDateTime currentDateTime() {
        return LocalDateTime.now();
    }

    public void extendItemDuration(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        byte action = dis.readByte();
        int key = dis.readInt();
        EquipmentChest equip = us(session).getEquipmentByKey(key);
        if (equip == null) {
            return;
        }
        int gia = 0;
        for (byte itemId : equip.getSlots()) {
            SpecialItem item = SpecialItemManager.getSpecialItemById(itemId);
            if (item != null) {
                gia += item.getPriceXu();
            }
        }
        gia /= 20;
        if (equip.getEquipment().getPriceXu() > 0) {
            gia += equip.getEquipment().getPriceXu();
        } else if (equip.getEquipment().getPriceLuong() > 0) {
            gia += equip.getEquipment().getPriceLuong() * 1000;
        }
        if (gia <= 0) {
            return;
        }
        if (action == 0) {
            ms = new Message(Cmd.GET_MORE_DAY);
            DataOutputStream ds = ms.writer();
            ds.writeInt(equip.getKey());
            ds.writeUTF(GameString.createEquipmentRenewalRequestMessage(gia));
            ds.flush();
            sendMessage(session, ms);
        } else {
            if (us(session).getXu() < gia) {
                messageSender.sendServerMessage(us(session), GameString.INSUFFICIENT_FUNDS);
                return;
            }
            us(session).updateXu(-gia);
            equip.setPurchaseDate(LocalDateTime.now());
            us(session).updateInventory(equip, null, null, null);
            messageSender.sendServerMessage(us(session), GameString.EXTEND_SUCCESS);
        }
    }

    public void equipVipItems(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        byte action = dis.readByte();
        int key = dis.readInt();
        User user = us(session);
        EquipmentChest equip = user.getEquipmentByKey(key);
        if (equip == null ||
                !equip.getEquipment().isDisguise() ||
                equip.getEquipment().getCharacterId() != user.getActiveCharacterId()
        ) {
            return;
        }
        EquipmentChest oldEquip = user.getCharacterEquips()[user.getActiveCharacterId()][5];
        if (action == 0) {
            if (oldEquip == null || oldEquip.getKey() != equip.getKey()) {
                return;
            }
            oldEquip.setInUse(false);
            user.getEquipData()[user.getActiveCharacterId()][5] = -1;
            user.getCharacterEquips()[user.getActiveCharacterId()][5] = null;
        } else {
            if (equip.isExpired() ||
                    equip.getEquipment().getLevelRequirement() > user.getCurrentLevel()
            ) {
                return;
            }
            if (oldEquip != null) {
                oldEquip.setInUse(false);
            }
            equip.setInUse(true);
            user.getEquipData()[user.getActiveCharacterId()][5] = equip.getKey();
            user.getCharacterEquips()[user.getActiveCharacterId()][5] = equip;
        }
        user.markDirty();
        ms = new Message(Cmd.VIP_EQUIP);
        DataOutputStream ds = ms.writer();
        ds.writeByte(action);
        if (action != 0) {
            for (short a : equip.getEquipment().getDisguiseEquippedIndexes()) {
                ds.writeShort(a);
            }
        }
        ds.flush();
        sendMessage(session, ms);
    }

    public void imbueGem(Session session, Message ms) throws IOException {
        InventoryTransactionState txState = session.getInventoryTransactionState();
        List<EquipmentChest> equipList = txState.getSelectedEquips();
        List<SpecialItemChest> specialItemList = txState.getSelectedSpecialItems();

        DataInputStream dis = ms.reader();
        byte action = dis.readByte();
        if (action == 0) {
            //Đặt lại dữ liệu
            txState.setUserAction(null);
            txState.setFabricateItem(null);
            txState.setFabricateBatchCount(1);
            equipList.clear();
            specialItemList.clear();

            byte size = dis.readByte();
            if (size <= 0 || size > 100) {
                return;
            }
            for (byte i = 0; i < size; i++) {
                int id = dis.readInt();
                short quantity = (short) dis.readUnsignedByte();

                //Kiểm tra dữ liệu hợp lệ
                if (quantity == 0 || id < 0) {
                    continue;
                }

                //Lấy thông tin vật phẩm từ rương người chơi
                if (id >= Byte.MAX_VALUE) {//Trường hợp trang bị
                    EquipmentChest equipment = us(session).getEquipmentByKey(id);
                    if (equipment == null || equipList.contains(equipment)) {
                        continue;
                    }
                    equipList.add(equipment);
                } else {//Trường hợp là ngọc
                    SpecialItemChest specialItem = us(session).getSpecialItemById((byte) id);
                    if (specialItem == null || specialItem.getItem() == null || specialItem.getQuantity() < quantity) {
                        equipList.clear();
                        specialItemList.clear();
                        messageSender.sendServerMessage(us(session), GameString.COMBINE_ERROR);
                        return;
                    }
                    boolean alreadySelected = specialItemList.stream()
                            .anyMatch(selected -> selected.getItem().getId() == specialItem.getItem().getId());
                    if (alreadySelected) {
                        continue;
                    }
                    specialItemList.add(new SpecialItemChest(quantity, specialItem.getItem()));
                }
            }

            //Thoát nếu không tồn tại trong rương
            if (equipList.isEmpty() && specialItemList.isEmpty()) {
                return;
            }

            //Ghép ngọc vào trang bị
            if (!equipList.isEmpty() && !specialItemList.isEmpty()) {
                if (equipList.size() == 1 &&
                        specialItemList.size() == 1 &&
                        specialItemList.getFirst().getItem().isGem()
                ) {
                    txState.setUserAction(UserAction.INSERT_GEM_INTO_EQUIPMENT);
                    sendMessageConfirm(session, GameString.GEM_COMBINE_REQUEST);
                } else {
                    messageSender.sendServerMessage(us(session), GameString.COMBINE_ERROR);
                }
                return;
            }

            if (!specialItemList.isEmpty()) {
                LocalDateTime now = currentDateTime();
                FabricateItemManager.MatchResult match = FabricateItemManager.match(specialItemList, now);
                if (match != null) {
                    FabricateItem fabricateItem = match.recipe();
                    int batchCount = match.batchCount();
                    User user = us(session);
                    if (!hasEnoughCurrencyForFabricate(user, fabricateItem, batchCount)) {
                        messageSender.sendServerMessage(user, GameString.INSUFFICIENT_FUNDS);
                        return;
                    }
                    if (!canReceiveFabricateRewards(user, fabricateItem, batchCount)) {
                        messageSender.sendServerMessage(user, GameString.CHEST_NO_SPACE);
                        return;
                    }
                    if (!FabricateItemManager.isWithinLimits(fabricateItem, user.getUserId(), batchCount, now.toLocalDate())) {
                        messageSender.sendServerMessage(user, GameString.FABRICATE_LIMIT_REACHED);
                        return;
                    }
                    txState.setFabricateItem(fabricateItem);
                    txState.setFabricateBatchCount(batchCount);
                    txState.setUserAction(UserAction.COMBINE_SPECIAL_ITEM);
                    String confirmMessage = fabricateItem.getConfirmationMessage();
                    if (confirmMessage == null) {
                        confirmMessage = "";
                    }
                    if (batchCount > 1 && !confirmMessage.isEmpty()) {
                        confirmMessage = confirmMessage + " (x" + batchCount + ")";
                    }
                    sendMessageConfirm(session, confirmMessage);
                    return;
                }

                if (specialItemList.size() == 1) {
                    SpecialItemChest specialItemChest = specialItemList.getFirst();
                    if (specialItemChest.getItem().isGem()) {
                        if (specialItemChest.getQuantity() == 5 && ((specialItemChest.getItem().getId() + 1) % 10 != 0)) {
                            if (!canReceiveUpgradedGem(us(session), specialItemChest)) {
                                messageSender.sendServerMessage(us(session), GameString.CHEST_NO_SPACE);
                                return;
                            }
                            txState.setUserAction(UserAction.UPGRADE_GEM);
                            sendMessageConfirm(session, GameString.createGemFusionRequestMessage((90 - (specialItemChest.getItem().getId() % 10) * 10)));
                        } else {
                            txState.setUserAction(UserAction.SELL_GEM);
                            txState.setTotalTransactionAmount(specialItemChest.getSellPrice());
                            sendMessageConfirm(session, GameString.createGemSellRequestMessage(specialItemChest.getQuantity(), txState.getTotalTransactionAmount()));
                        }
                        return;
                    }

                    if (specialItemChest.getItem().isUsable()) {
                        confirmSpecialItemUse(session, specialItemChest);
                        return;
                    }
                }
            }
            messageSender.sendServerMessage(us(session), GameString.COMBINE_ERROR);
        } else {
            UserAction userAction = txState.getUserAction();
            if (userAction == null) {
                return;
            }
            try {
                User user = us(session);
                switch (userAction) {
                    case INSERT_GEM_INTO_EQUIPMENT -> {
                        if (!hasValidEquipments(user, equipList) || !hasValidSpecialItems(user, specialItemList)) {
                            messageSender.sendServerMessage(user, GameString.COMBINE_ERROR);
                            return;
                        }
                        EquipmentChest equip = equipList.getFirst();
                        SpecialItemChest specialItem = specialItemList.getFirst();
                        if (equip.getEmptySlot() >= specialItem.getQuantity()) {
                            for (int i = 0; i < specialItem.getQuantity(); i++) {
                                equip.setNewSlot(specialItem.getItem().getId());
                                equip.decrementEmptySlot();
                                equip.addPoints(specialItem.getItem().getAbility());
                            }
                            user.updateInventory(equip, null, null, specialItemList);
                            messageSender.sendServerMessage(user, GameString.GEM_COMBINE_SUCCESS);
                        } else {
                            messageSender.sendServerMessage(user, GameString.GEM_COMBINE_NO_SLOT);
                        }
                    }

                    case UPGRADE_GEM -> {
                        if (!hasValidSpecialItems(user, specialItemList)) {
                            messageSender.sendServerMessage(user, GameString.COMBINE_ERROR);
                            return;
                        }
                        SpecialItemChest specialItemChest = specialItemList.getFirst();
                        //Rương có thể thay đổi giữa bước chọn và bước xác nhận nên phải kiểm tra lại
                        if (!canReceiveUpgradedGem(user, specialItemChest)) {
                            messageSender.sendServerMessage(user, GameString.CHEST_NO_SPACE);
                            return;
                        }
                        int successRate = (90 - (specialItemChest.getItem().getId() % 10) * 10);
                        int randomNumber = nextGemUpgradeRoll();
                        if (randomNumber < successRate) {
                            SpecialItem upgradedItem = SpecialItemManager.getSpecialItemById((byte) (specialItemChest.getItem().getId() + 1));
                            if (upgradedItem == null) {
                                messageSender.sendServerMessage(user, GameString.COMBINE_ERROR);
                                break;
                            }
                            SpecialItemChest newItem = new SpecialItemChest();
                            newItem.setQuantity((short) 1);
                            newItem.setItem(upgradedItem);

                            user.updateInventory(null, null, List.of(newItem), List.of(specialItemChest));
                            updateGemUpgradeMission(session, upgradedItem, newItem.getQuantity());
                            messageSender.sendServerMessage(user, GameString.createGemUpgradeSuccessMessage(newItem.getQuantity(), upgradedItem.getName()));
                        } else {
                            specialItemChest.setQuantity((short) 1);
                            user.updateInventory(null, null, null, List.of(specialItemChest));
                            messageSender.sendServerMessage(user, GameString.COMBINE_FAILURE);
                        }
                    }

                    case SELL_GEM -> {
                        if (user.isChestLocked()) {
                            messageSender.sendServerMessage(user, GameString.CHEST_LOCKED_NO_SELL);
                            return;
                        }
                        if (!hasValidSpecialItems(user, specialItemList)) {
                            messageSender.sendServerMessage(user, GameString.COMBINE_ERROR);
                            return;
                        }
                        user.updateInventory(null, null, null, specialItemList);
                        user.updateXu(txState.getTotalTransactionAmount());
                        messageSender.sendServerMessage(user, GameString.PURCHASE_SUCCESS);
                    }

                    case USE_SPECIAL_ITEM -> {
                        if (!hasValidSpecialItems(user, specialItemList)) {
                            messageSender.sendServerMessage(user, GameString.COMBINE_ERROR);
                            return;
                        }
                        handleUseSpecialItem(session, specialItemList.getFirst());
                    }

                    case COMBINE_SPECIAL_ITEM -> {
                        FabricateItem fabricateItem = txState.getFabricateItem();
                        int batchCount = txState.getFabricateBatchCount();
                        LocalDateTime now = currentDateTime();
                        if (fabricateItem == null || batchCount <= 0
                                || !fabricateItem.isAvailableAt(now)
                                || !hasValidSpecialItems(user, specialItemList)) {
                            messageSender.sendServerMessage(user, GameString.COMBINE_ERROR);
                            return;
                        }
                        if (!hasEnoughCurrencyForFabricate(user, fabricateItem, batchCount)) {
                            messageSender.sendServerMessage(user, GameString.INSUFFICIENT_FUNDS);
                            return;
                        }
                        if (!canReceiveFabricateRewards(user, fabricateItem, batchCount)) {
                            messageSender.sendServerMessage(user, GameString.CHEST_NO_SPACE);
                            return;
                        }
                        if (!FabricateItemManager.tryAcquireLimits(fabricateItem, user.getUserId(), batchCount, now.toLocalDate())) {
                            messageSender.sendServerMessage(user, GameString.FABRICATE_LIMIT_REACHED);
                            return;
                        }

                        if (fabricateItem.getXuRequire() > 0) {
                            user.updateXu(-(int) Math.min((long) fabricateItem.getXuRequire() * batchCount, Integer.MAX_VALUE));
                        }
                        if (fabricateItem.getLuongRequire() > 0) {
                            user.updateLuong(-(int) Math.min((long) fabricateItem.getLuongRequire() * batchCount, Integer.MAX_VALUE));
                        }

                        int successRate = fabricateItem.getSuccessRate();
                        int successCount = 0;
                        if (successRate >= 100) {
                            successCount = batchCount;
                        } else if (successRate > 0) {
                            for (int i = 0; i < batchCount; i++) {
                                if (nextFabricateRoll() < successRate) {
                                    successCount++;
                                }
                            }
                        }

                        List<SpecialItemChest> addItems = buildFabricateRewardItems(fabricateItem, successCount);
                        user.updateInventory(null, null, addItems, specialItemList);

                        if (successCount > 0) {
                            if (fabricateItem.getRewardXu() > 0) {
                                user.updateXu((int) Math.min((long) fabricateItem.getRewardXu() * successCount, Integer.MAX_VALUE));
                            }
                            if (fabricateItem.getRewardLuong() > 0) {
                                user.updateLuong((int) Math.min((long) fabricateItem.getRewardLuong() * successCount, Integer.MAX_VALUE));
                            }
                            if (fabricateItem.getRewardCup() > 0) {
                                user.updateCup((int) Math.min((long) fabricateItem.getRewardCup() * successCount, Integer.MAX_VALUE));
                            }
                            if (fabricateItem.getRewardExp() > 0) {
                                user.updateXp((int) Math.min((long) fabricateItem.getRewardExp() * successCount, Integer.MAX_VALUE));
                            }

                            String completionMessage = fabricateItem.getCompletionMessage();
                            if (batchCount > 1 && successCount < batchCount) {
                                String msg = (completionMessage != null && !completionMessage.isEmpty())
                                        ? completionMessage + " (" + successCount + "/" + batchCount + ")"
                                        : "Ghép thành công " + successCount + "/" + batchCount + " lần!";
                                messageSender.sendServerMessage(user, msg);
                            } else if (completionMessage != null && !completionMessage.isEmpty()) {
                                messageSender.sendServerMessage(user, completionMessage);
                            }
                        } else {
                            messageSender.sendServerMessage(user, GameString.COMBINE_FAILURE);
                        }
                    }
                }
            } finally {
                //Đặt lại dữ liệu kể cả khi return sớm
                txState.setUserAction(null);
                txState.setFabricateItem(null);
                txState.setFabricateBatchCount(1);
                txState.setTotalTransactionAmount(0);
                equipList.clear();
                specialItemList.clear();
            }
        }
    }

    private void updateGemUpgradeMission(Session session, SpecialItem upgradedItem, int quantity) {
        if (upgradedItem == null || !upgradedItem.isGem() || quantity <= 0) {
            return;
        }
        us(session).updateDailyMission(DailyMissionType.UPGRADE_GEM, quantity);
        switch (upgradedItem.getId() % 10) {
            case 7 -> us(session).updateMission(9, quantity);  // Tạo ngọc cấp 8
            case 8 -> us(session).updateMission(10, quantity); // Tạo ngọc cấp 9
            case 9 -> us(session).updateMission(11, quantity); // Tạo ngọc cấp 10
        }
    }

    /**
     * Checks that the chest can hold the upgraded gem if the upgrade succeeds.
     *
     * @param user   the upgrading user
     * @param source the selected source gems (item and quantity to consume)
     * @return {@code true} if the upgraded gem fits without exceeding slot or stack limits
     */
    private boolean canReceiveUpgradedGem(User user, SpecialItemChest source) {
        SpecialItemChest existingTarget = user.getSpecialItemById((byte) (source.getItem().getId() + 1));
        if (existingTarget != null) {
            //increaseQuantity sẽ cắt ở MAX_QUANTITY → người chơi mất 5 viên mà không nhận gì
            return existingTarget.getQuantity() + 1 <= GameConstants.MAX_QUANTITY;
        }
        //Cần ô mới; chỉ được bù nếu ô ngọc nguồn bị dùng hết sau khi trừ
        SpecialItemChest sourceInChest = user.getSpecialItemById(source.getItem().getId());
        boolean sourceSlotFreed = sourceInChest != null && sourceInChest.getQuantity() <= source.getQuantity();
        int slotsAfterUpgrade = user.getSpecialItemChest().size() + 1 - (sourceSlotFreed ? 1 : 0);
        return slotsAfterUpgrade <= GameConstants.MAX_SPECIAL_ITEM_SLOTS;
    }

    private boolean hasValidEquipments(User user, List<EquipmentChest> equipList) {
        if (equipList.isEmpty()) {
            return false;
        }
        for (EquipmentChest equip : equipList) {
            if (equip == null || user.getEquipmentByKey(equip.getKey()) != equip) {
                return false;
            }
        }
        return true;
    }

    private boolean hasValidSpecialItems(User user, List<SpecialItemChest> specialItemList) {
        if (specialItemList.isEmpty()) {
            return false;
        }
        for (SpecialItemChest selected : specialItemList) {
            if (selected == null || selected.getItem() == null || selected.getQuantity() <= 0) {
                return false;
            }
            SpecialItemChest inChest = user.getSpecialItemById(selected.getItem().getId());
            if (inChest == null || inChest.getQuantity() < selected.getQuantity()) {
                return false;
            }
        }
        return true;
    }

    private boolean hasEnoughCurrencyForFabricate(User user, FabricateItem fabricateItem, int batchCount) {
        if (fabricateItem.getXuRequire() > 0 && (long) fabricateItem.getXuRequire() * batchCount > user.getXu()) {
            return false;
        }
        if (fabricateItem.getLuongRequire() > 0 && (long) fabricateItem.getLuongRequire() * batchCount > user.getLuong()) {
            return false;
        }
        return true;
    }

    private boolean canReceiveFabricateRewards(User user, FabricateItem fabricateItem, int batchCount) {
        List<SpecialItemChest> rewardItems = fabricateItem.getRewardItem();
        if (rewardItems == null || rewardItems.isEmpty() || batchCount <= 0) {
            return true;
        }
        Map<Byte, Long> rewardTotals = new HashMap<>();
        for (SpecialItemChest reward : rewardItems) {
            if (reward == null || reward.getItem() == null || reward.getQuantity() <= 0) {
                continue;
            }
            rewardTotals.merge(reward.getItem().getId(), (long) reward.getQuantity() * batchCount, Long::sum);
        }
        int newSlotsNeeded = 0;
        for (Map.Entry<Byte, Long> entry : rewardTotals.entrySet()) {
            SpecialItemChest existing = user.getSpecialItemById(entry.getKey());
            if (existing == null) {
                newSlotsNeeded++;
                if (entry.getValue() > GameConstants.MAX_QUANTITY) {
                    return false;
                }
            } else if (existing.getQuantity() + entry.getValue() > GameConstants.MAX_QUANTITY) {
                return false;
            }
        }
        return user.getSpecialItemChest().size() + newSlotsNeeded <= GameConstants.MAX_SPECIAL_ITEM_SLOTS;
    }

    private List<SpecialItemChest> buildFabricateRewardItems(FabricateItem fabricateItem, int successCount) {
        if (successCount <= 0 || fabricateItem.getRewardItem() == null || fabricateItem.getRewardItem().isEmpty()) {
            return List.of();
        }
        List<SpecialItemChest> addItems = new ArrayList<>();
        for (SpecialItemChest reward : fabricateItem.getRewardItem()) {
            if (reward == null || reward.getItem() == null || reward.getQuantity() <= 0) {
                continue;
            }
            long scaledQty = (long) reward.getQuantity() * successCount;
            short clampedQty = (short) Math.min(scaledQty, GameConstants.MAX_QUANTITY);
            addItems.add(new SpecialItemChest(clampedQty, reward.getItem()));
        }
        return addItems;
    }

    private void handleUseSpecialItem(Session session, SpecialItemChest specialItemChest) {
        switch (specialItemChest.getItem().getId()) {
            case 54 -> {
                if (specialItemChest.getQuantity() != 1) {
                    messageSender.sendServerMessage(us(session), GameString.COMBINE_ERROR);
                    return;
                }
                us(session).addDaysToXpX2Time(1);
                us(session).updateInventory(null, null, null, List.of(specialItemChest));
                messageSender.sendServerMessage(us(session), GameString.ITEM_X2_XP_USAGE_SUCCESS);
            }

            case 86 -> {
                if (!serverConfig.isTet() ||
                        (specialItemChest.getQuantity() != 50 && specialItemChest.getQuantity() != 100 && specialItemChest.getQuantity() != 150)) {
                    us(session).updateXp(1000 * specialItemChest.getQuantity());
                    us(session).updateInventory(null, null, null, List.of(specialItemChest));
                    messageSender.sendServerMessage(us(session), "Dùng bánh trưng thành công");
                    return;
                }
                if (us(session).getEquipmentChest().size() + 5 > GameConstants.MAX_EQUIPMENT_SLOTS) {
                    messageSender.sendServerMessage(us(session), GameString.CHEST_NO_SPACE);
                    return;
                }
                if (specialItemChest.getQuantity() == 50) {
                    if (!exchangeLimitManager.tryAcquireGoldSlot(0)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị vàng cấp 1");
                        return;
                    }

                    for (byte i = 0; i < 5; i++) {
                        byte[] addPoints = new byte[5];
                        byte[] addPercents = new byte[5];
                        for (byte n = 0; n < 5; n++) {
                            addPoints[n] = (byte) RandomUtil.nextInt(15, 20);
                            addPercents[n] = (byte) RandomUtil.nextInt(8, 10);
                        }
                        EquipmentChest newEquip = new EquipmentChest();
                        newEquip.setEquipment(EquipmentManager.getEquipment(us(session).getActiveCharacterId(), i, (short) (30 + i)));
                        newEquip.setVipLevel((byte) 1);
                        newEquip.setAddPoints(addPoints);
                        newEquip.setAddPercents(addPercents);

                        us(session).addEquipment(newEquip);
                    }

                    us(session).updateInventory(null, null, null, List.of(specialItemChest));
                    messageSender.sendServerMessage(us(session), GameString.NEW_YEAR_EVENT_GIFT_MESSAGE);
                } else if (specialItemChest.getQuantity() == 100) {
                    if (!exchangeLimitManager.tryAcquireGoldSlot(1)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị vàng cấp 2");
                        return;
                    }

                    for (byte i = 0; i < 5; i++) {
                        byte[] addPoints = new byte[5];
                        byte[] addPercents = new byte[5];
                        for (byte n = 0; n < 5; n++) {
                            addPoints[n] = (byte) RandomUtil.nextInt(20, 25);
                            addPercents[n] = (byte) RandomUtil.nextInt(10, 12);
                        }
                        EquipmentChest newEquip = new EquipmentChest();
                        newEquip.setEquipment(EquipmentManager.getEquipment(us(session).getActiveCharacterId(), i, (short) (30 + i)));
                        newEquip.setVipLevel((byte) 2);
                        newEquip.setAddPoints(addPoints);
                        newEquip.setAddPercents(addPercents);

                        us(session).addEquipment(newEquip);
                    }

                    us(session).updateInventory(null, null, null, List.of(specialItemChest));
                    messageSender.sendServerMessage(us(session), GameString.NEW_YEAR_EVENT_GIFT_MESSAGE);
                } else if (specialItemChest.getQuantity() == 150) {
                    if (!exchangeLimitManager.tryAcquireGoldSlot(2)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị vàng cấp 3");
                        return;
                    }

                    for (byte i = 0; i < 5; i++) {
                        byte[] addPoints = new byte[5];
                        byte[] addPercents = new byte[5];
                        for (byte n = 0; n < 5; n++) {
                            addPoints[n] = (byte) RandomUtil.nextInt(25, 30);
                            addPercents[n] = (byte) RandomUtil.nextInt(12, 14);
                        }
                        EquipmentChest newEquip = new EquipmentChest();
                        newEquip.setEquipment(EquipmentManager.getEquipment(us(session).getActiveCharacterId(), i, (short) (30 + i)));
                        newEquip.setVipLevel((byte) 3);
                        newEquip.setAddPoints(addPoints);
                        newEquip.setAddPercents(addPercents);

                        us(session).addEquipment(newEquip);
                    }

                    us(session).updateInventory(null, null, null, List.of(specialItemChest));
                    messageSender.sendServerMessage(us(session), GameString.NEW_YEAR_EVENT_GIFT_MESSAGE);
                }
            }

            case 87 -> {
                if (!serverConfig.isTet() ||
                        (specialItemChest.getQuantity() != 50 && specialItemChest.getQuantity() != 100 && specialItemChest.getQuantity() != 150)) {
                    us(session).updateXp(500 * specialItemChest.getQuantity());
                    us(session).updateInventory(null, null, null, List.of(specialItemChest));
                    messageSender.sendServerMessage(us(session), "Dùng bánh tét thành công");
                    return;
                }
                if (us(session).getEquipmentChest().size() + 5 > GameConstants.MAX_EQUIPMENT_SLOTS) {
                    messageSender.sendServerMessage(us(session), GameString.CHEST_NO_SPACE);
                    return;
                }
                if (specialItemChest.getQuantity() == 50) {
                    if (!exchangeLimitManager.tryAcquireSilverSlot(0)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị bạc cấp 1");
                        return;
                    }

                    byte[][] maxPoints = {{5, 15, 5, 5, 5}, {15, 5, 5, 5, 5}, {5, 5, 15, 5, 5}, {5, 5, 5, 15, 5}, {5, 5, 5, 5, 15}};
                    byte[][] minPoints = {{5, 10, 5, 5, 5}, {10, 5, 5, 5, 5}, {5, 5, 10, 5, 5}, {5, 5, 5, 10, 5}, {5, 5, 5, 5, 10}};
                    byte[][] maxPercents = {{0, 4, 0, 0, 4}, {4, 0, 0, 4, 0}, {0, 0, 4, 0, 4}, {4, 4, 0, 0, 0}, {0, 0, 4, 4, 0}};
                    byte[][] minPercents = {{0, 2, 0, 0, 2}, {2, 0, 0, 2, 0}, {0, 0, 2, 0, 2}, {2, 2, 0, 0, 0}, {0, 0, 2, 2, 0}};
                    for (byte i = 0; i < 5; i++) {
                        byte[] generatedPoints = new byte[5];
                        byte[] generatedPercents = new byte[5];

                        byte[] currentMaxPoints = maxPoints[i];
                        byte[] currentMinPoints = minPoints[i];
                        byte[] currentMaxPercents = maxPercents[i];
                        byte[] currentMinPercents = minPercents[i];

                        for (byte n = 0; n < 5; n++) {
                            generatedPoints[n] = (byte) RandomUtil.nextInt(currentMinPoints[n], currentMaxPoints[n]);
                            generatedPercents[n] = (byte) RandomUtil.nextInt(currentMinPercents[n], currentMaxPercents[n]);
                        }

                        EquipmentChest newEquipment = new EquipmentChest();
                        newEquipment.setEquipment(EquipmentManager.getEquipment(us(session).getActiveCharacterId(), i, (short) (25 + i)));
                        newEquipment.setVipLevel((byte) 1);
                        newEquipment.setAddPoints(generatedPoints);
                        newEquipment.setAddPercents(generatedPercents);

                        us(session).addEquipment(newEquipment);
                    }

                    us(session).updateInventory(null, null, null, List.of(specialItemChest));
                    messageSender.sendServerMessage(us(session), GameString.NEW_YEAR_EVENT_GIFT_MESSAGE);
                } else if (specialItemChest.getQuantity() == 100) {
                    if (!exchangeLimitManager.tryAcquireSilverSlot(1)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị bạc cấp 2");
                        return;
                    }

                    byte[][] maxPoints = {{7, 20, 7, 7, 7}, {20, 7, 7, 7, 7}, {7, 7, 20, 7, 7}, {7, 7, 7, 20, 7}, {7, 7, 7, 7, 20}};
                    byte[][] minPoints = {{7, 15, 7, 7, 7}, {15, 7, 7, 7, 7}, {7, 7, 15, 7, 7}, {7, 7, 7, 15, 7}, {7, 7, 7, 7, 15}};
                    byte[][] maxPercents = {{0, 6, 0, 0, 6}, {6, 0, 0, 6, 0}, {0, 0, 6, 0, 6}, {6, 6, 0, 0, 0}, {0, 0, 6, 6, 0}};
                    byte[][] minPercents = {{0, 4, 0, 0, 4}, {4, 0, 0, 4, 0}, {0, 0, 4, 0, 4}, {4, 4, 0, 0, 0}, {0, 0, 4, 4, 0}};
                    for (byte i = 0; i < 5; i++) {
                        byte[] generatedPoints = new byte[5];
                        byte[] generatedPercents = new byte[5];

                        byte[] currentMaxPoints = maxPoints[i];
                        byte[] currentMinPoints = minPoints[i];
                        byte[] currentMaxPercents = maxPercents[i];
                        byte[] currentMinPercents = minPercents[i];

                        for (byte n = 0; n < 5; n++) {
                            generatedPoints[n] = (byte) RandomUtil.nextInt(currentMinPoints[n], currentMaxPoints[n]);
                            generatedPercents[n] = (byte) RandomUtil.nextInt(currentMinPercents[n], currentMaxPercents[n]);
                        }

                        EquipmentChest newEquipment = new EquipmentChest();
                        newEquipment.setEquipment(EquipmentManager.getEquipment(us(session).getActiveCharacterId(), i, (short) (25 + i)));
                        newEquipment.setVipLevel((byte) 2);
                        newEquipment.setAddPoints(generatedPoints);
                        newEquipment.setAddPercents(generatedPercents);

                        us(session).addEquipment(newEquipment);
                    }

                    us(session).updateInventory(null, null, null, List.of(specialItemChest));
                    messageSender.sendServerMessage(us(session), GameString.NEW_YEAR_EVENT_GIFT_MESSAGE);
                } else if (specialItemChest.getQuantity() == 150) {
                    if (!exchangeLimitManager.tryAcquireSilverSlot(2)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị bạc cấp 3");
                        return;
                    }

                    byte[][] maxPoints = {{9, 25, 9, 9, 9}, {25, 9, 9, 9, 9}, {9, 9, 25, 9, 9}, {9, 9, 9, 25, 9}, {9, 9, 9, 9, 25}};
                    byte[][] minPoints = {{9, 20, 9, 9, 9}, {20, 9, 9, 9, 9}, {9, 9, 20, 9, 9}, {9, 9, 9, 20, 9}, {9, 9, 9, 9, 20}};
                    byte[][] maxPercents = {{0, 8, 0, 0, 8}, {8, 0, 0, 8, 0}, {0, 0, 8, 0, 8}, {8, 8, 0, 0, 0}, {0, 0, 8, 8, 0}};
                    byte[][] minPercents = {{0, 6, 0, 0, 6}, {6, 0, 0, 6, 0}, {0, 0, 6, 0, 6}, {6, 6, 0, 0, 0}, {0, 0, 6, 6, 0}};
                    for (byte i = 0; i < 5; i++) {
                        byte[] generatedPoints = new byte[5];
                        byte[] generatedPercents = new byte[5];

                        byte[] currentMaxPoints = maxPoints[i];
                        byte[] currentMinPoints = minPoints[i];
                        byte[] currentMaxPercents = maxPercents[i];
                        byte[] currentMinPercents = minPercents[i];

                        for (byte n = 0; n < 5; n++) {
                            generatedPoints[n] = (byte) RandomUtil.nextInt(currentMinPoints[n], currentMaxPoints[n]);
                            generatedPercents[n] = (byte) RandomUtil.nextInt(currentMinPercents[n], currentMaxPercents[n]);
                        }

                        EquipmentChest newEquipment = new EquipmentChest();
                        newEquipment.setEquipment(EquipmentManager.getEquipment(us(session).getActiveCharacterId(), i, (short) (25 + i)));
                        newEquipment.setVipLevel((byte) 3);
                        newEquipment.setAddPoints(generatedPoints);
                        newEquipment.setAddPercents(generatedPercents);

                        us(session).addEquipment(newEquipment);
                    }

                    us(session).updateInventory(null, null, null, List.of(specialItemChest));
                    messageSender.sendServerMessage(us(session), GameString.NEW_YEAR_EVENT_GIFT_MESSAGE);
                }
            }

            case 93 -> {
                List<SpecialItemChest> generatedItems = new ArrayList<>();
                StringBuilder rewardMessage = new StringBuilder("Sử dụng thành công, bạn nhận được: ");

                Map<Byte, Short> itemQuantityMap = new HashMap<>();
                for (int i = 0; i < specialItemChest.getQuantity(); i++) {
                    short randomQuantity = (short) RandomUtil.nextInt(1, 5);
                    byte randomItemId = (byte) RandomUtil.nextInt(62, 68);

                    if (itemQuantityMap.containsKey(randomItemId)) {
                        itemQuantityMap.put(randomItemId, (short) (itemQuantityMap.get(randomItemId) + randomQuantity));
                    } else {
                        itemQuantityMap.put(randomItemId, randomQuantity);
                    }
                }

                for (Map.Entry<Byte, Short> entry : itemQuantityMap.entrySet()) {
                    byte itemId = entry.getKey();
                    short totalQuantity = entry.getValue();
                    SpecialItemChest generatedItem = new SpecialItemChest(totalQuantity, SpecialItemManager.getSpecialItemById(itemId));
                    generatedItems.add(generatedItem);

                    rewardMessage.append(totalQuantity).append(" ").append(generatedItem.getItem().getName()).append(", ");
                }

                if (!rewardMessage.isEmpty()) {
                    rewardMessage.setLength(rewardMessage.length() - 2);
                }

                us(session).updateInventory(null, null, generatedItems, List.of(specialItemChest));
                messageSender.sendServerMessage(us(session), rewardMessage.toString());
            }
        }
    }

    private void confirmSpecialItemUse(Session session, SpecialItemChest specialItemChest) throws IOException {
        InventoryTransactionState txState = session.getInventoryTransactionState();
        switch (specialItemChest.getItem().getId()) {
            case 54 -> {
                if (specialItemChest.getQuantity() == 1) {
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, GameString.ITEM_X2_XP_USAGE_REQUEST);
                } else {
                    messageSender.sendServerMessage(us(session), GameString.COMBINE_ERROR);
                }
            }

            case 86 -> {
                if (!serverConfig.isTet()) {
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn dùng bánh trưng không?");
                    return;
                }

                if (specialItemChest.getQuantity() == 50 || specialItemChest.getQuantity() == 100 || specialItemChest.getQuantity() == 150) {
                    if (us(session).getEquipmentChest().size() + 5 > GameConstants.MAX_EQUIPMENT_SLOTS) {
                        messageSender.sendServerMessage(us(session), GameString.CHEST_NO_SPACE);
                        return;
                    }
                }

                if (specialItemChest.getQuantity() == 50) {
                    if (exchangeLimitManager.isGoldLimitReached(0)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị vàng cấp 1");
                        return;
                    }
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn đổi 50 bánh trưng hoàn thiện để lấy một bộ trang bị vàng cấp 1 không?");
                } else if (specialItemChest.getQuantity() == 100) {
                    if (exchangeLimitManager.isGoldLimitReached(1)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị vàng cấp 2");
                        return;
                    }
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn đổi 100 bánh trưng hoàn thiện để lấy một bộ trang bị vàng cấp 2 không?");
                } else if (specialItemChest.getQuantity() == 150) {
                    if (exchangeLimitManager.isGoldLimitReached(2)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị vàng cấp 3");
                        return;
                    }
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn đổi 150 bánh trưng hoàn thiện để lấy một bộ trang bị vàng cấp 3 không?");
                } else {
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn dùng bánh trưng không?");
                }
            }

            case 87 -> {
                if (!serverConfig.isTet()) {
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn dùng bánh tét không?");
                    return;
                }

                if (specialItemChest.getQuantity() == 50 || specialItemChest.getQuantity() == 100 || specialItemChest.getQuantity() == 150) {
                    if (us(session).getEquipmentChest().size() + 5 > GameConstants.MAX_EQUIPMENT_SLOTS) {
                        messageSender.sendServerMessage(us(session), GameString.CHEST_NO_SPACE);
                        return;
                    }
                }

                if (specialItemChest.getQuantity() == 50) {
                    if (exchangeLimitManager.isSilverLimitReached(0)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị bạc cấp 1");
                        return;
                    }
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn đổi 50 bánh tét hoàn thiện để lấy một bộ trang bị bạc cấp 1 không?");
                } else if (specialItemChest.getQuantity() == 100) {
                    if (exchangeLimitManager.isSilverLimitReached(1)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị bạc cấp 2");
                        return;
                    }
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn đổi 100 bánh tét hoàn thiện để lấy một bộ trang bị bạc cấp 2 không?");
                } else if (specialItemChest.getQuantity() == 150) {
                    if (exchangeLimitManager.isSilverLimitReached(2)) {
                        messageSender.sendServerMessage(us(session), "Đã hết số lượng trang bị bạc cấp 3");
                        return;
                    }
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn đổi 150 bánh tét hoàn thiện để lấy một bộ trang bị bạc cấp 3 không?");
                } else {
                    txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                    sendMessageConfirm(session, "Bạn có muốn dùng bánh tét không?");
                }
            }

            case 93 -> {
                txState.setUserAction(UserAction.USE_SPECIAL_ITEM);
                sendMessageConfirm(session, GameString.createBlackFridayGiftBoxConfirmation(specialItemChest.getQuantity()));
            }

            default -> messageSender.sendServerMessage(us(session), GameString.COMBINE_ERROR);
        }
    }

    private void sendMessageConfirm(Session session, String message) throws IOException {
        Message ms = new Message(Cmd.IMBUE);
        DataOutputStream ds = ms.writer();
        ds.writeByte(0);
        ds.writeUTF(message);
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleChangeEquipment(Session session, Message ms) throws IOException {
        boolean changeSuccessful = false;
        for (int i = 0; i < 5; i++) {
            int key = ms.reader().readInt();
            EquipmentChest equip = us(session).getEquipmentByKey(key);
            if (equip == null ||
                    equip.isInUse() ||
                    equip.isExpired() ||
                    equip.getEquipment().isDisguise() ||
                    equip.getEquipment().getLevelRequirement() > us(session).getCurrentLevel() ||
                    equip.getEquipment().getCharacterId() != us(session).getActiveCharacterId() || equip.getEquipment().getEquipType() != i
            ) {
                continue;
            }
            EquipmentChest oldEquip = us(session).getCharacterEquips()[us(session).getActiveCharacterId()][i];
            if (oldEquip != null) {
                oldEquip.setInUse(false);
            }
            equip.setInUse(true);
            us(session).getCharacterEquips()[us(session).getActiveCharacterId()][i] = equip;
            us(session).getEquipData()[us(session).getActiveCharacterId()][i] = equip.getKey();
            changeSuccessful = true;
        }
        if (changeSuccessful) {
            us(session).markDirty();
        }
        ms = new Message(Cmd.CHANGE_EQUIP);
        DataOutputStream ds = ms.writer();
        ds.writeByte(changeSuccessful ? 1 : 0);
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleEquipmentTransactions(Session session, Message ms) throws IOException {
        InventoryTransactionState txState = session.getInventoryTransactionState();
        List<EquipmentChest> equipList = txState.getSelectedEquips();

        DataInputStream dis = ms.reader();
        byte action = dis.readByte();
        switch (action) {
            case 0 -> {//Mua trang bị
                short saleIndex = dis.readShort();
                byte unit = dis.readByte();
                purchaseEquipment(session, saleIndex, unit);
            }
            case 1 -> {//Gửi lệnh bán trang bị
                //Đặt lại giá trị
                txState.setUserAction(null);
                txState.setTotalTransactionAmount(0);
                equipList.clear();

                //Lấy dữ liệu và tính tiền
                byte size = dis.readByte();
                if (size <= 0 || size > 100) {
                    return;
                }
                int totalAmount = 0;
                for (int i = 0; i < size; i++) {
                    int key = dis.readInt();
                    EquipmentChest equip = us(session).getEquipmentByKey(key);
                    if (equip == null || equipList.contains(equip)) {
                        continue;
                    }
                    int remainingDays = equip.getRemainingDays();
                    int expirationDays = equip.getEquipment().getExpirationDays();
                    if (remainingDays > 0 && expirationDays > 0) {
                        if (equip.getEquipment().getPriceXu() > 0) {
                            totalAmount += Math.round((float) (equip.getEquipment().getPriceXu() * remainingDays) / (expirationDays * 2));
                        } else if (equip.getEquipment().getPriceLuong() > 0) {
                            totalAmount += Math.round((float) (equip.getEquipment().getPriceLuong() * 1000 * remainingDays) / (expirationDays * 2));
                        }
                    }
                    equipList.add(equip);
                }

                //Gửi thông báo
                ms = new Message(Cmd.BUY_EQUIP);
                DataOutputStream ds = ms.writer();
                if (!equipList.isEmpty()) {//Trường hợp có trang bị hợp lệ
                    ds.writeByte(1);
                    if (equipList.size() == 1 && equipList.getFirst().getEmptySlot() < 3) {//Tháo ngọc
                        txState.setUserAction(UserAction.REMOVE_GEM_FROM_EQUIPMENT);
                        int removeCost = 0;

                        //Tính tiền gia hạn theo 25% giá ngọc
                        for (byte slotItemId : equipList.getFirst().getSlots()) {
                            SpecialItem item = SpecialItemManager.getSpecialItemById(slotItemId);
                            if (item != null) {
                                removeCost += (int) (item.getPriceXu() * 0.25);
                            }
                        }
                        txState.setTotalTransactionAmount(removeCost);
                        ds.writeUTF(GameString.createGemRemovalRequestMessage(removeCost));
                    } else {//Bán trang bị
                        txState.setUserAction(UserAction.SELL_EQUIPMENT);
                        txState.setTotalTransactionAmount(totalAmount);
                        ds.writeUTF(GameString.createEquipmentSellRequestMessage(equipList.size(), totalAmount));
                    }
                } else {//Trường hợp không trang bị nào hợp lệ
                    ds.writeByte(0);
                }
                ds.flush();
                sendMessage(session, ms);
            }
            case 2 -> {//Xác nhận bán trang bị
                try {
                    User user = us(session);
                    UserAction userAction = txState.getUserAction();
                    int totalTransactionAmount = txState.getTotalTransactionAmount();
                    if (userAction == UserAction.REMOVE_GEM_FROM_EQUIPMENT) {//Xác nhận tháo ngọc
                        if (!hasValidEquipments(user, equipList)) {
                            return;
                        }
                        EquipmentChest selectedEquipment = equipList.getFirst();
                        if (selectedEquipment.getEmptySlot() >= 3) {
                            return;
                        }
                        if (user.getXu() < totalTransactionAmount) {
                            messageSender.sendServerMessage(user, GameString.INSUFFICIENT_FUNDS);
                            return;
                        }

                        //Trừ phí tháo ngọc
                        user.updateXu(-totalTransactionAmount);

                        //Lấy lại ngọc đã ghép
                        List<SpecialItemChest> recoveredGems = new ArrayList<>();
                        for (byte slotItemId : selectedEquipment.getSlots()) {
                            if (slotItemId > -1) {
                                SpecialItemChest gem = new SpecialItemChest((short) 1, SpecialItemManager.getSpecialItemById(slotItemId));
                                if (gem.getItem() != null) {
                                    recoveredGems.add(gem);

                                    //Trừ điểm đã cộng vào trang bị
                                    selectedEquipment.subtractPoints(gem.getItem().getAbility());
                                }
                            }
                        }

                        //Đặt các slot ngọc thành trống
                        selectedEquipment.setSlots(new byte[]{-1, -1, -1});
                        selectedEquipment.setEmptySlot((byte) 3);

                        //Cập nhật rương
                        user.updateInventory(selectedEquipment, null, recoveredGems, null);

                        //Gửi thông báo thành công
                        messageSender.sendServerMessage(user, GameString.GEM_REMOVAL_SUCCESS);
                    } else if (userAction == UserAction.SELL_EQUIPMENT) {//Xác nhận bán trang bị
                        //Kiểm tra có khóa rương không
                        if (user.isChestLocked()) {
                            messageSender.sendServerMessage(user, GameString.CHEST_LOCKED_NO_SELL);
                            return;
                        }
                        if (!hasValidEquipments(user, equipList)) {
                            return;
                        }

                        for (EquipmentChest equipment : equipList) {
                            if (equipment.isInUse()) {
                                messageSender.sendServerMessage(user, GameString.EQUIP_SELL_ERROR_IN_USE);
                                return;
                            }
                            if (equipment.getEmptySlot() < 3) {
                                messageSender.sendServerMessage(user, GameString.EQUIP_SELL_ERROR_REMOVE_GEMS);
                                return;
                            }
                        }
                        for (EquipmentChest validEquipment : equipList) {
                            user.updateInventory(null, validEquipment, null, null);
                        }
                        user.updateXu(totalTransactionAmount);
                        messageSender.sendServerMessage(user, GameString.PURCHASE_SUCCESS);
                    }
                } finally {
                    txState.setUserAction(null);
                    txState.setTotalTransactionAmount(0);
                    equipList.clear();
                }
            }
        }
    }

    private void purchaseEquipment(Session session, short saleIndex, byte unit) {
        if (us(session).getEquipmentChest().size() >= GameConstants.MAX_EQUIPMENT_SLOTS) {
            messageSender.sendServerMessage(us(session), GameString.CHEST_NO_SPACE);
            return;
        }
        if (unit != 0 && unit != 1) {
            return;
        }
        Equipment equipment = EquipmentManager.getEquipmentBySaleIndex(saleIndex);
        if (equipment == null) {
            return;
        }
        int price = unit == 0 ? equipment.getPriceXu() : equipment.getPriceLuong();
        if (price <= 0) {
            return;
        }
        if (unit == 0) {
            if (us(session).getXu() < price) {
                messageSender.sendServerMessage(us(session), GameString.INSUFFICIENT_FUNDS);
                return;
            }
            us(session).updateXu(-price);
        } else {
            if (us(session).getLuong() < price) {
                messageSender.sendServerMessage(us(session), GameString.INSUFFICIENT_FUNDS);
                return;
            }
            us(session).updateLuong(-price);
        }
        EquipmentChest newEquip = new EquipmentChest();
        newEquip.setEquipment(equipment);
        us(session).addEquipment(newEquip);
        messageSender.sendServerMessage(us(session), GameString.PURCHASE_SUCCESS);
    }
}
