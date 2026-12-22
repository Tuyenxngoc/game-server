package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.dao.GiftCodeDAO;
import com.tuyenngoc.gameserver.dao.UserGiftCodeDAO;
import com.tuyenngoc.gameserver.dto.GiftCodeDTO;
import com.tuyenngoc.gameserver.dto.json.EquipmentChestJson;
import com.tuyenngoc.gameserver.dto.json.SpecialItemChestJson;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.Payment;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.EquipmentManager;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import com.tuyenngoc.gameserver.server.PaymentManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import com.tuyenngoc.gameserver.service.UserPersistenceService;
import com.tuyenngoc.gameserver.util.Utils;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class PaymentMessageHandler extends BaseMessageHandler {
    private final GiftCodeDAO giftCodeDAO;
    private final UserGiftCodeDAO userGiftCodeDAO;
    private final HikariCPManager hikariCPManager;
    private final UserPersistenceService userPersistenceService;

    public PaymentMessageHandler(GiftCodeDAO giftCodeDAO,
                                 UserGiftCodeDAO userGiftCodeDAO,
                                 HikariCPManager hikariCPManager,
                                 UserPersistenceService userPersistenceService) {
        super();
        this.giftCodeDAO = giftCodeDAO;
        this.userGiftCodeDAO = userGiftCodeDAO;
        this.hikariCPManager = hikariCPManager;
        this.userPersistenceService = userPersistenceService;
    }

    public void handleCardRecharge(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        String type = dis.readUTF().trim();
        String serial = dis.readUTF().trim();
        String pin = dis.readUTF().trim();

        if (type.equals("giftcode") && !serial.isEmpty()) {
            handleGiftCode(session, serial);
            return;
        }
        messageSender.sendServerMessage(us(session), serial + " " + pin);
    }

    private void handleGiftCode(Session session, String code) {
        GiftCodeDTO giftCode = giftCodeDAO.findById(code);
        if (giftCode == null) {
            messageSender.sendServerMessage(us(session), GameString.GIFT_CODE_INVALID);
            return;
        }
        if (giftCode.getLimit() <= 0) {
            messageSender.sendServerMessage(us(session), GameString.GIFT_CODE_LIMIT_REACHED);
            return;
        }
        if (giftCode.getExpiryDate() != null && LocalDateTime.now().isAfter(giftCode.getExpiryDate())) {
            String formattedDate = Utils.formatLocalDateTime(giftCode.getExpiryDate());
            messageSender.sendServerMessage(us(session), GameString.createGiftCodeExpiryMessage(formattedDate));
            return;
        }

        boolean alreadyUsed = userGiftCodeDAO.existsByGiftCodeIdAndUserId(giftCode.getGiftCodeId(), us(session).getUserId());
        if (alreadyUsed) {
            messageSender.sendServerMessage(us(session), GameString.GIFT_CODE_ALREADY_USED);
            return;
        }

        int validEquipCount = 0;
        if (giftCode.getEquips() != null) {
            for (EquipmentChestJson json : giftCode.getEquips()) {
                if (EquipmentManager.getEquipment(json.getEquipmentId()) != null) {
                    validEquipCount++;
                }
            }
        }
        if (us(session).getEquipmentChest().size() + validEquipCount > GameConstants.MAX_EQUIPMENT_SLOTS) {
            messageSender.sendServerMessage(us(session), GameString.CHEST_NO_SPACE);
            return;
        }

        boolean claimed = hikariCPManager.transaction(connection -> {
            if (!giftCodeDAO.decrementUsageLimit(connection, giftCode.getGiftCodeId())) {
                throw new SQLException("Gift code usage limit exhausted for id=" + giftCode.getGiftCodeId());
            }
            userGiftCodeDAO.create(connection, giftCode.getGiftCodeId(), us(session).getUserId());
        });

        if (!claimed) {
            messageSender.sendServerMessage(us(session), GameString.GIFT_CODE_LIMIT_REACHED);
            return;
        }

        List<String> rewardNotices = new ArrayList<>();
        if (giftCode.getXu() > 0) {
            us(session).updateXu(giftCode.getXu());
            rewardNotices.add(GameString.createGiftCodeRewardMessage(code, Utils.getStringNumber(giftCode.getXu()) + " xu"));
        }
        if (giftCode.getLuong() > 0) {
            us(session).updateLuong(giftCode.getLuong());
            rewardNotices.add(GameString.createGiftCodeRewardMessage(code, Utils.getStringNumber(giftCode.getLuong()) + " lượng"));
        }
        if (giftCode.getExp() > 0) {
            us(session).updateXp(giftCode.getExp());
            rewardNotices.add(GameString.createGiftCodeRewardMessage(code, Utils.getStringNumber(giftCode.getExp()) + " exp"));
        }
        if (giftCode.getItems() != null) {
            List<SpecialItemChest> additionalItems = new ArrayList<>();
            for (SpecialItemChestJson item : giftCode.getItems()) {
                SpecialItemChest newItem = new SpecialItemChest();
                newItem.setItem(SpecialItemManager.getSpecialItemById(item.getId()));
                if (newItem.getItem() == null) {
                    continue;
                }
                newItem.setQuantity(item.getQuantity());
                additionalItems.add(newItem);
                rewardNotices.add(GameString.createGiftCodeRewardMessageWithQuantity(code, newItem.getQuantity(), newItem.getItem().getName()));
            }
            us(session).updateInventory(null, null, additionalItems, null);
        }
        if (giftCode.getEquips() != null) {
            for (EquipmentChestJson json : giftCode.getEquips()) {
                EquipmentChest addEquip = new EquipmentChest();
                addEquip.setEquipment(EquipmentManager.getEquipment(json.getEquipmentId()));
                if (addEquip.getEquipment() == null) {
                    continue;
                }
                if (json.getAddPoints() != null) {
                    addEquip.setAddPoints(json.getAddPoints().clone());
                }
                if (json.getAddPercents() != null) {
                    addEquip.setAddPercents(json.getAddPercents().clone());
                }
                us(session).addEquipment(addEquip);
                rewardNotices.add(GameString.createGiftCodeRewardMessage(code, addEquip.getEquipment().getName()));
            }
        }

        userPersistenceService.saveUser(us(session));
        for (String notice : rewardNotices) {
            messageSender.sendAdminMessage(us(session), notice);
        }
        messageSender.sendServerMessage(us(session), GameString.GIFT_CODE_SUCCESS);
    }

    public void rechargeMoney(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        byte type = dis.readByte();
        switch (type) {
            case 0 -> {
                ms = new Message(Cmd.CHARGE_MONEY_2);
                DataOutputStream ds = ms.writer();
                ds.writeByte(0);
                for (Payment payment : PaymentManager.PAYMENT_MAP.values()) {
                    ds.writeUTF(payment.getId());
                    ds.writeUTF(payment.getInfo());
                    ds.writeUTF(payment.getUrl());
                }
                ds.flush();
                sendMessage(session, ms);
            }
            case 1 -> {
                String id = dis.readUTF();
                Payment payment = PaymentManager.PAYMENT_MAP.get(id);
                if (payment != null) {
                    ms = new Message(Cmd.CHARGE_MONEY_2);
                    DataOutputStream ds = ms.writer();
                    ds.writeByte(2);
                    ds.writeUTF(payment.getMssTo());
                    ds.writeUTF(payment.getMssContent());
                    ds.flush();
                    sendMessage(session, ms);
                }
            }
        }
    }
}
