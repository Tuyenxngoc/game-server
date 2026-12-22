package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.dao.UserCharacterDAO;
import com.tuyenngoc.gameserver.dto.UserCharacterDTO;
import com.tuyenngoc.gameserver.entity.Character;
import com.tuyenngoc.gameserver.entity.Equipment;
import com.tuyenngoc.gameserver.entity.SpecialItem;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.*;
import com.tuyenngoc.gameserver.service.UserPersistenceService;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicReference;

public class ShopMessageHandler extends BaseMessageHandler {
    // Tổng số nguyên liệu mọi loại được mua mỗi ngày; không vượt 127 vì User.materialsPurchased là byte
    public static final int MAX_MATERIAL_PURCHASE_LIMIT = 100;

    private final UserCharacterDAO userCharacterDAO;
    private final HikariCPManager hikariCPManager;
    private final UserPersistenceService userPersistenceService;

    public ShopMessageHandler(UserCharacterDAO userCharacterDAO,
                              HikariCPManager hikariCPManager,
                              UserPersistenceService userPersistenceService) {
        super();
        this.userCharacterDAO = userCharacterDAO;
        this.hikariCPManager = hikariCPManager;
        this.userPersistenceService = userPersistenceService;
    }

    ShopMessageHandler(MessageSender messageSender,
                       UserCharacterDAO userCharacterDAO,
                       HikariCPManager hikariCPManager,
                       UserPersistenceService userPersistenceService) {
        super(messageSender);
        this.userCharacterDAO = userCharacterDAO;
        this.hikariCPManager = hikariCPManager;
        this.userPersistenceService = userPersistenceService;
    }

    public void handlePurchaseItem(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        byte unit = dis.readByte();
        byte itemIndex = dis.readByte();
        byte quantity = dis.readByte();
        if (quantity <= 0 || itemIndex < 0 || itemIndex >= FightItemManager.FIGHT_ITEMS.size()) {
            return;
        }
        if (us(session).getFightItems()[itemIndex] + quantity > GameConstants.MAX_FIGHT_ITEM_QUANTITY) {
            return;
        }
        if (unit == 0) {
            int unitPrice = FightItemManager.FIGHT_ITEMS.get(itemIndex).getBuyXu();
            if (unitPrice <= 0) {
                return;
            }
            int total = unitPrice * quantity;
            if (us(session).getXu() < total || total <= 0) {
                return;
            }
            us(session).updateXu(-total);
        } else {
            int unitPrice = FightItemManager.FIGHT_ITEMS.get(itemIndex).getBuyLuong();
            if (unitPrice <= 0) {
                return;
            }
            int total = unitPrice * quantity;
            if (us(session).getLuong() < total || total <= 0) {
                return;
            }
            us(session).updateLuong(-total);
        }
        us(session).updateFightItems(itemIndex, quantity);
        ms = new Message(Cmd.BUY_ITEM);
        DataOutputStream ds = ms.writer();
        ds.writeByte(1);
        ds.writeByte(itemIndex);
        ds.writeByte(us(session).getFightItems()[itemIndex]);
        ds.writeInt(us(session).getXu());
        ds.writeInt(us(session).getLuong());
        ds.flush();
        sendMessage(session, ms);
        messageSender.sendServerMessage(us(session), GameString.PURCHASE_SUCCESS);
    }

    public void handleBuyCharacter(Session session, Message ms) throws IOException {
        DataInputStream dis = ms.reader();
        byte index = dis.readByte();
        byte unit = dis.readByte();
        if (index < 0 || index >= us(session).getOwnedCharacters().length - 3) {
            return;
        }
        index += 3;
        if (us(session).getOwnedCharacters()[index]) {
            return;
        }
        Character character = CharacterManager.CHARACTERS.get(index);
        boolean buyWithXu = (unit == 0);
        int price;
        if (buyWithXu) {
            if (character.getPriceXu() <= 0) {
                return;
            }
            if (us(session).getXu() < character.getPriceXu()) {
                messageSender.sendServerMessage(us(session), GameString.INSUFFICIENT_FUNDS);
                return;
            }
            price = character.getPriceXu();
            us(session).updateXu(-price);
        } else {
            if (character.getPriceLuong() <= 0) {
                return;
            }
            if (us(session).getLuong() < character.getPriceLuong()) {
                messageSender.sendServerMessage(us(session), GameString.INSUFFICIENT_FUNDS);
                return;
            }
            price = character.getPriceLuong();
            us(session).updateLuong(-price);
        }

        final byte characterIndex = index;
        long versionAfterDeduct = us(session).getMutationVersion();
        AtomicReference<UserCharacterDTO> createdCharacter = new AtomicReference<>();
        boolean success = hikariCPManager.transaction(connection -> {
            userCharacterDAO.create(connection, us(session).getUserId(), characterIndex);
            UserCharacterDTO dto = userCharacterDAO.findByUserIdAndCharacterId(connection, us(session).getUserId(), characterIndex);
            if (dto == null) {
                throw new java.sql.SQLException("Failed to load newly created character " + characterIndex);
            }
            createdCharacter.set(dto);
            userPersistenceService.saveUser(connection, us(session));
        });

        if (!success) {
            // Rollback in-memory deduction if DB transaction failed
            if (buyWithXu) {
                us(session).updateXu(price);
            } else {
                us(session).updateLuong(price);
            }
            messageSender.sendServerMessage(us(session), GameString.SERVER_ERROR);
            return;
        }

        us(session).markSaved(versionAfterDeduct);
        UserCharacterDTO userCharacterDTO = createdCharacter.get();
        us(session).getLevels()[index] = userCharacterDTO.getLevel();
        us(session).getXps()[index] = userCharacterDTO.getXp();
        us(session).getPoints()[index] = userCharacterDTO.getPoints();
        us(session).getAddedPoints()[index] = userCharacterDTO.getAdditionalPoints();
        us(session).getUserCharacterIds()[index] = userCharacterDTO.getUserCharacterId();
        us(session).getOwnedCharacters()[index] = true;
        us(session).getEquipData()[index] = userCharacterDTO.getData();

        ms = new Message(Cmd.BUY_GUN);
        DataOutputStream ds = ms.writer();
        ds.writeByte(index - 3);
        ds.flush();
        sendMessage(session, ms);
    }

    public void handleSendShopEquipments(Session session) throws IOException {
        Message ms = CacheManager.cachedShopEquipments;
        if (ms != null) {
            sendMessage(session, ms);
            return;
        }

        ms = new Message(Cmd.SHOP_EQUIP);
        DataOutputStream ds = ms.writer();
        List<Short> equipIds = EquipmentManager.SALE_INDEX_TO_ID;
        ds.writeShort(equipIds.size());
        for (Short id : equipIds) {
            Equipment equip = EquipmentManager.getEquipment(id);
            ds.writeByte(equip.getCharacterId());
            ds.writeByte(equip.getEquipType());
            ds.writeShort(equip.getEquipIndex());
            ds.writeUTF(equip.getName());
            ds.writeInt(equip.getPriceXu());
            ds.writeInt(equip.getPriceLuong());
            ds.writeByte(equip.getExpirationDays());
            ds.writeByte(equip.getLevelRequirement());
        }
        ds.flush();

        CacheManager.cachedShopEquipments = ms;

        sendMessage(session, ms);
    }

    public void handleSpecialItemShop(Session session, Message ms) throws IOException {
        if (us(session).isNotWaiting()) {
            return;
        }
        DataInputStream dis = ms.reader();
        byte type = dis.readByte();
        if (type == 0) {
            sendSpecialItem(session);
        } else {
            byte unit = dis.readByte();
            byte itemId = dis.readByte();
            byte quantity = dis.readByte();
            purchaseSpecialItem(session, unit, itemId, quantity);
        }
    }

    private void purchaseSpecialItem(Session session, byte unit, byte itemId, byte quantity) {
        // Kiểm tra số lượng mua hợp lệ
        if (quantity < 1 || (unit != 0 && unit != 1)) {
            return;
        }
        if (itemId == 50 && quantity != 1) {
            return;
        }

        // Kiểm tra số lượng đang có trong rương
        if (itemId != 50) {
            int ownedQuantity = us(session).getInventorySpecialItemCount(itemId);
            if (ownedQuantity + quantity > GameConstants.MAX_QUANTITY) {
                messageSender.sendServerMessage(us(session), GameString.CHEST_MAXIMUM_REACHED);
                return;
            }
            if (ownedQuantity == 0 && us(session).getSpecialItemChest().size() >= GameConstants.MAX_SPECIAL_ITEM_SLOTS) {
                messageSender.sendServerMessage(us(session), GameString.CHEST_NO_SPACE);
                return;
            }
        }

        SpecialItem item = SpecialItemManager.getSpecialItemById(itemId);
        if (item == null || !item.isOnSale()) {
            return;
        }
        int unitPrice = unit == 0 ? item.getPriceXu() : item.getPriceLuong();
        if (unitPrice <= 0) {
            return;
        }

        // Giới hạn số lần mua vật liệu
        if (item.isMaterial()) {
            if (us(session).getMaterialsPurchased() >= MAX_MATERIAL_PURCHASE_LIMIT) {
                messageSender.sendServerMessage(us(session), GameString.MATERIAL_PURCHASE_LIMIT);
                return;
            } else if (us(session).getMaterialsPurchased() + quantity > MAX_MATERIAL_PURCHASE_LIMIT) {
                messageSender.sendServerMessage(us(session), GameString.createMaterialPurchaseLimitMessage(
                        MAX_MATERIAL_PURCHASE_LIMIT - us(session).getMaterialsPurchased()));
                return;
            }
        }

        long totalPrice = (long) quantity * unitPrice;
        if (unit == 0) {//Mua bằng xu
            if (us(session).getXu() < totalPrice) {
                messageSender.sendServerMessage(us(session), GameString.INSUFFICIENT_FUNDS);
                return;
            }
            us(session).updateXu((int) -totalPrice);
        } else {//Mua bằng lượng
            if (us(session).getLuong() < totalPrice) {
                messageSender.sendServerMessage(us(session), GameString.INSUFFICIENT_FUNDS);
                return;
            }
            us(session).updateLuong((int) -totalPrice);
        }

        //Xử lý khi mua item đặc biệt
        boolean saveItem = handleSpecialItemPurchase(session, itemId);

        if (saveItem) {
            //Tạo item mới
            SpecialItemChest newItem = new SpecialItemChest(quantity, item);

            //Thêm vào rương đồ
            us(session).updateInventory(null, null, List.of(newItem), null);
        }

        //Cập nhật số lượng mua nếu là vật liệu
        if (item.isMaterial()) {
            us(session).incrementMaterialsPurchased(quantity);
        }

        //Gửi thông báo mua thành công
        messageSender.sendServerMessage(us(session), GameString.PURCHASE_SUCCESS);
    }

    private boolean handleSpecialItemPurchase(Session session, byte itemId) {
        if (itemId == 50) {
            us(session).resetPoints();
            us(session).sendCharacterInfo();
            return false;
        }

        return true;
    }

    private void sendSpecialItem(Session session) throws IOException {
        Message ms = CacheManager.cachedSpecialItemShop;
        if (ms != null) {
            sendMessage(session, ms);
            return;
        }

        ms = new Message(Cmd.SHOP_LINHTINH);
        DataOutputStream ds = ms.writer();
        Map<Byte, SpecialItem> sorted = new TreeMap<>(SpecialItemManager.SPECIAL_ITEMS);
        for (SpecialItem specialItem : sorted.values()) {
            if (!specialItem.isOnSale()) {
                continue;
            }
            ds.writeByte(specialItem.getId());
            ds.writeUTF(specialItem.getName());
            ds.writeUTF(specialItem.getDetail());
            ds.writeInt(specialItem.getPriceXu());
            ds.writeInt(specialItem.getPriceLuong());
            ds.writeByte(specialItem.getExpirationDays());
            ds.writeByte(specialItem.isShowSelection() ? 0 : 1);
        }
        ds.flush();

        CacheManager.cachedSpecialItemShop = ms;

        sendMessage(session, ms);
    }
}
