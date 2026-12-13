package com.teamobi.mobiarmy2.network.handler;

import com.teamobi.mobiarmy2.config.ServerConfig;
import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.constant.GameConstants;
import com.teamobi.mobiarmy2.constant.GameString;
import com.teamobi.mobiarmy2.entity.Equipment;
import com.teamobi.mobiarmy2.entity.EquipmentChest;
import com.teamobi.mobiarmy2.entity.SpecialItem;
import com.teamobi.mobiarmy2.entity.SpecialItemChest;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.network.Message;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.network.Session;
import com.teamobi.mobiarmy2.server.EquipmentManager;
import com.teamobi.mobiarmy2.server.ExchangeLimitManager;
import com.teamobi.mobiarmy2.server.FabricateItemManager;
import com.teamobi.mobiarmy2.server.SpecialItemManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class InventoryLogicTest {

    private Map<Short, Equipment> originalEquipments;
    private List<Short> originalSaleIndexToId;
    private Map<Byte, Map<Byte, List<Short>>> originalEquipsByCharAndType;
    private Map<Byte, SpecialItem> originalSpecialItems;
    private List<com.teamobi.mobiarmy2.entity.FabricateItem> originalFabricateItems;
    private List<Message> sentMessages;
    private MessageSender recordingSender;

    @BeforeEach
    void setUp() {
        originalEquipments = new HashMap<>(EquipmentManager.EQUIPMENTS);
        originalSaleIndexToId = new ArrayList<>(EquipmentManager.SALE_INDEX_TO_ID);
        originalEquipsByCharAndType = new HashMap<>(EquipmentManager.EQUIPMENTS_BY_CHARACTER_AND_TYPE);
        originalSpecialItems = new HashMap<>(SpecialItemManager.SPECIAL_ITEMS);
        originalFabricateItems = new ArrayList<>(FabricateItemManager.FABRICATE_ITEMS);

        EquipmentManager.EQUIPMENTS.clear();
        EquipmentManager.SALE_INDEX_TO_ID.clear();
        EquipmentManager.EQUIPMENTS_BY_CHARACTER_AND_TYPE.clear();
        SpecialItemManager.SPECIAL_ITEMS.clear();
        FabricateItemManager.FABRICATE_ITEMS.clear();

        sentMessages = new ArrayList<>();
        recordingSender = new MessageSender(null) {
            @Override
            public void sendTo(Session session, Message ms) {
                sentMessages.add(ms);
            }

            @Override
            public void sendTo(User user, Message ms) {
                sentMessages.add(ms);
            }
        };
    }

    @AfterEach
    void tearDown() {
        EquipmentManager.EQUIPMENTS.clear();
        EquipmentManager.EQUIPMENTS.putAll(originalEquipments);
        EquipmentManager.SALE_INDEX_TO_ID.clear();
        EquipmentManager.SALE_INDEX_TO_ID.addAll(originalSaleIndexToId);
        EquipmentManager.EQUIPMENTS_BY_CHARACTER_AND_TYPE.clear();
        EquipmentManager.EQUIPMENTS_BY_CHARACTER_AND_TYPE.putAll(originalEquipsByCharAndType);
        SpecialItemManager.SPECIAL_ITEMS.clear();
        SpecialItemManager.SPECIAL_ITEMS.putAll(originalSpecialItems);
        FabricateItemManager.FABRICATE_ITEMS.clear();
        FabricateItemManager.FABRICATE_ITEMS.addAll(originalFabricateItems);
    }

    private User newUser(int userId) {
        User user = new User(null, recordingSender);
        user.setUserId(userId);
        user.setActiveCharacterId((byte) 0);
        user.setLevels(new int[]{20, 1, 1, 1, 1, 1, 1, 1, 1, 1});
        user.setXps(new int[10]);
        user.setPoints(new int[10]);
        user.setAddedPoints(new short[10][5]);
        user.setCharacterEquips(new EquipmentChest[10][6]);
        user.setEquipData(new int[10][6]);
        for (int i = 0; i < 10; i++) {
            user.getEquipData()[i] = new int[]{-1, -1, -1, -1, -1, -1};
        }
        user.setEquipmentChest(new HashMap<>());
        user.setSpecialItemChest(new HashMap<>());
        user.setXu(100_000);
        user.setLuong(1_000);
        user.resetDirtyState();
        return user;
    }

    private Session newSession(User user) {
        Session session = new Session(1L, null, null, 16);
        session.setUser(user);
        return session;
    }

    private Equipment createTemplateEquipment(short id, byte equipType, int priceXu, int priceLuong, boolean isDisguise) {
        Equipment equip = new Equipment();
        equip.setEquipmentId(id);
        equip.setCharacterId((byte) 0);
        equip.setEquipType(equipType);
        equip.setEquipIndex(id);
        equip.setName("Equip_" + id);
        equip.setPriceXu(priceXu);
        equip.setPriceLuong(priceLuong);
        equip.setExpirationDays((byte) 30);
        equip.setLevelRequirement((byte) 1);
        equip.setAddPoints(new byte[]{5, 5, 5, 5, 5});
        equip.setAddPercents(new byte[]{1, 1, 1, 1, 1});
        equip.setOnSale(true);
        equip.setDisguise(isDisguise);
        equip.setDisguiseEquippedIndexes(new short[]{1, 2, 3, 4, 5});
        EquipmentManager.addEquipment(equip);
        return equip;
    }

    private String lastServerMessage() throws IOException {
        for (int i = sentMessages.size() - 1; i >= 0; i--) {
            Message ms = sentMessages.get(i);
            if (ms.getCommand() == Cmd.SERVER_MESSAGE) {
                DataInputStream dis = new DataInputStream(new ByteArrayInputStream(ms.getData()));
                return dis.readUTF();
            }
        }
        return null;
    }

    @Test
    void addEquipmentClonesTemplateArraysSoGemImbueDoesNotMutateTemplate() {
        Equipment template = createTemplateEquipment((short) 1, (byte) 0, 1000, -1, false);
        User user1 = newUser(1);
        User user2 = newUser(2);

        EquipmentChest e1 = new EquipmentChest();
        e1.setEquipment(template);
        user1.addEquipment(e1);

        EquipmentChest e2 = new EquipmentChest();
        e2.setEquipment(template);
        user2.addEquipment(e2);

        e1.addPoints(new short[]{10, 0, 0, 0, 0});

        assertEquals(15, e1.getAddPoints()[0]);
        assertEquals(5, template.getAddPoints()[0], "Template addPoints must not be mutated");
        assertEquals(5, e2.getAddPoints()[0], "Other player's equipment must not be affected");
    }

    @Test
    void equipmentChestAddPointsClampsInsteadOfOverflowingByte() {
        EquipmentChest chest = new EquipmentChest();
        chest.setAddPoints(new byte[]{100, 0, 0, 0, 0});

        chest.addPoints(new short[]{50, 0, 0, 0, 0});
        assertEquals(Byte.MAX_VALUE, chest.getAddPoints()[0], "addPoints should clamp at 127 instead of wrapping negative");

        chest.subtractPoints(new short[]{300, 0, 0, 0, 0});
        assertEquals(Byte.MIN_VALUE, chest.getAddPoints()[0]);
    }

    @Test
    void changeEquipmentAndVipEquipMarkUserDirty() throws IOException {
        Equipment normalEquip = createTemplateEquipment((short) 1, (byte) 0, 1000, -1, false);
        Equipment disguiseEquip = createTemplateEquipment((short) 2, (byte) 5, 1000, -1, true);

        User user = newUser(1);
        EquipmentChest normal = new EquipmentChest();
        normal.setEquipment(normalEquip);
        user.addEquipment(normal);

        EquipmentChest disguise = new EquipmentChest();
        disguise.setEquipment(disguiseEquip);
        user.addEquipment(disguise);

        user.resetDirtyState();
        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(bos);
        dos.writeInt(normal.getKey());
        for (int i = 1; i < 5; i++) {
            dos.writeInt(-1);
        }
        dos.flush();
        handler.handleChangeEquipment(session, new Message(Cmd.CHANGE_EQUIP, bos.toByteArray()));

        assertTrue(normal.isInUse());
        assertTrue(user.isDirty(), "handleChangeEquipment must mark user dirty");

        user.resetDirtyState();
        ByteArrayOutputStream vipBos = new ByteArrayOutputStream();
        DataOutputStream vipDos = new DataOutputStream(vipBos);
        vipDos.writeByte(1); // equip
        vipDos.writeInt(disguise.getKey());
        vipDos.flush();
        handler.equipVipItems(session, new Message(Cmd.VIP_EQUIP, vipBos.toByteArray()));

        assertTrue(disguise.isInUse());
        assertTrue(user.isDirty(), "equipVipItems must mark user dirty");
    }

    @Test
    void vipEquipAllowsUnequippingExpiredDisguiseAndRejectsWrongKey() throws IOException {
        Equipment disguiseEquip1 = createTemplateEquipment((short) 2, (byte) 5, 1000, -1, true);
        Equipment disguiseEquip2 = createTemplateEquipment((short) 3, (byte) 5, 1000, -1, true);

        User user = newUser(1);
        EquipmentChest disguise1 = new EquipmentChest();
        disguise1.setEquipment(disguiseEquip1);
        user.addEquipment(disguise1);

        EquipmentChest disguise2 = new EquipmentChest();
        disguise2.setEquipment(disguiseEquip2);
        user.addEquipment(disguise2);

        // Equip disguise1 then expire it
        disguise1.setInUse(true);
        user.getCharacterEquips()[0][5] = disguise1;
        user.getEquipData()[0][5] = disguise1.getKey();
        disguise1.setPurchaseDate(LocalDateTime.now().minusDays(40));
        assertTrue(disguise1.isExpired());

        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        // Attempt to unequip using disguise2's key -> must NOT unequip disguise1
        ByteArrayOutputStream wrongBos = new ByteArrayOutputStream();
        DataOutputStream wrongDos = new DataOutputStream(wrongBos);
        wrongDos.writeByte(0);
        wrongDos.writeInt(disguise2.getKey());
        wrongDos.flush();
        handler.equipVipItems(session, new Message(Cmd.VIP_EQUIP, wrongBos.toByteArray()));
        assertSame(disguise1, user.getCharacterEquips()[0][5]);

        // Unequip expired disguise1 using its own key -> must succeed
        ByteArrayOutputStream okBos = new ByteArrayOutputStream();
        DataOutputStream okDos = new DataOutputStream(okBos);
        okDos.writeByte(0);
        okDos.writeInt(disguise1.getKey());
        okDos.flush();
        handler.equipVipItems(session, new Message(Cmd.VIP_EQUIP, okBos.toByteArray()));

        assertNull(user.getCharacterEquips()[0][5]);
        assertFalse(disguise1.isInUse());
        assertEquals(-1, user.getEquipData()[0][5]);
    }

    @Test
    void imbueGemRejectsDuplicateSpecialItemIdWithDifferentQuantity() throws IOException {
        SpecialItem gem = new SpecialItem();
        gem.setId((byte) 0);
        gem.setName("Gem_0");
        gem.setDetail("+stat");
        gem.setGem(true);
        gem.setPriceSellXu(100);
        SpecialItemManager.SPECIAL_ITEMS.put((byte) 0, gem);

        User user = newUser(1);
        user.getSpecialItemChest().put((byte) 0, new SpecialItemChest((short) 5, gem));
        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        // Client sends the same gem ID twice with quantity 3 each (user only has 5)
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(bos);
        dos.writeByte(0); // select
        dos.writeByte(2); // size = 2
        dos.writeInt(0);
        dos.writeByte(3);
        dos.writeInt(0);
        dos.writeByte(3);
        dos.flush();

        handler.imbueGem(session, new Message(Cmd.IMBUE, bos.toByteArray()));

        assertEquals(1, session.getInventoryTransactionState().getSelectedSpecialItems().size(),
                "Duplicate special item IDs must be ignored");
    }

    @Test
    void sellGemAndSellEquipmentRevalidateChestOnConfirm() throws IOException {
        SpecialItem gem = new SpecialItem();
        gem.setId((byte) 0);
        gem.setName("Gem_0");
        gem.setDetail("+stat");
        gem.setGem(true);
        gem.setPriceSellXu(500);
        SpecialItemManager.SPECIAL_ITEMS.put((byte) 0, gem);

        Equipment equipTemplate = createTemplateEquipment((short) 1, (byte) 0, 2000, -1, false);

        User user = newUser(1);
        user.setXu(0);
        user.getSpecialItemChest().put((byte) 0, new SpecialItemChest((short) 2, gem));
        EquipmentChest equip = new EquipmentChest();
        equip.setEquipment(equipTemplate);
        user.addEquipment(equip);

        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        // Select gem to sell
        ByteArrayOutputStream selectGem = new ByteArrayOutputStream();
        DataOutputStream sgDos = new DataOutputStream(selectGem);
        sgDos.writeByte(0);
        sgDos.writeByte(1);
        sgDos.writeInt(0);
        sgDos.writeByte(2);
        sgDos.flush();
        handler.imbueGem(session, new Message(Cmd.IMBUE, selectGem.toByteArray()));

        // Remove gem from chest before confirmation
        user.getSpecialItemChest().clear();

        ByteArrayOutputStream confirmGem = new ByteArrayOutputStream();
        confirmGem.write(1);
        handler.imbueGem(session, new Message(Cmd.IMBUE, confirmGem.toByteArray()));

        assertEquals(0, user.getXu(), "Xu must not be awarded when gem is no longer in chest");

        // Select equipment to sell
        ByteArrayOutputStream selectEquip = new ByteArrayOutputStream();
        DataOutputStream seDos = new DataOutputStream(selectEquip);
        seDos.writeByte(1); // action = 1 (sell request)
        seDos.writeByte(1); // size = 1
        seDos.writeInt(equip.getKey());
        seDos.flush();
        handler.handleEquipmentTransactions(session, new Message(Cmd.BUY_EQUIP, selectEquip.toByteArray()));

        // Remove equipment before confirmation
        user.getEquipmentChest().clear();

        ByteArrayOutputStream confirmEquip = new ByteArrayOutputStream();
        confirmEquip.write(2); // action = 2 (confirm)
        handler.handleEquipmentTransactions(session, new Message(Cmd.BUY_EQUIP, confirmEquip.toByteArray()));

        assertEquals(0, user.getXu(), "Xu must not be awarded when equipment is no longer in chest");
    }

    @Test
    void purchaseEquipmentRejectsZeroPriceAndInvalidUnit() throws IOException {
        // Equipment only sold for Luong (priceXu = 0, priceLuong = 10)
        Equipment equip = createTemplateEquipment((short) 1, (byte) 0, 0, 10, false);

        User user = newUser(1);
        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        // Try buying with xu (unit = 0, priceXu = 0) -> must reject
        ByteArrayOutputStream buyXu = new ByteArrayOutputStream();
        DataOutputStream bxDos = new DataOutputStream(buyXu);
        bxDos.writeByte(0); // action = buy
        bxDos.writeShort(equip.getSaleIndex());
        bxDos.writeByte(0); // unit = xu
        bxDos.flush();
        handler.handleEquipmentTransactions(session, new Message(Cmd.BUY_EQUIP, buyXu.toByteArray()));
        assertEquals(0, user.getEquipmentChest().size(), "Must not allow free purchase when priceXu == 0");

        // Try buying with invalid unit = 2 -> must reject
        ByteArrayOutputStream buyInvalid = new ByteArrayOutputStream();
        DataOutputStream biDos = new DataOutputStream(buyInvalid);
        biDos.writeByte(0);
        biDos.writeShort(equip.getSaleIndex());
        biDos.writeByte(2); // invalid unit
        biDos.flush();
        handler.handleEquipmentTransactions(session, new Message(Cmd.BUY_EQUIP, buyInvalid.toByteArray()));
        assertEquals(0, user.getEquipmentChest().size(), "Must reject invalid currency unit");
        assertEquals(1_000, user.getLuong());
    }

    @Test
    void useX2XpWithQuantityGreaterThanOneDoesNotArmUserAction() throws IOException {
        SpecialItem x2Xp = new SpecialItem();
        x2Xp.setId((byte) 54);
        x2Xp.setName("X2 XP");
        x2Xp.setDetail("x2");
        x2Xp.setUsable(true);
        SpecialItemManager.SPECIAL_ITEMS.put((byte) 54, x2Xp);

        User user = newUser(1);
        user.getSpecialItemChest().put((byte) 54, new SpecialItemChest((short) 3, x2Xp));
        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        ByteArrayOutputStream select = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(select);
        dos.writeByte(0);
        dos.writeByte(1);
        dos.writeInt(54);
        dos.writeByte(2); // invalid quantity != 1
        dos.flush();

        handler.imbueGem(session, new Message(Cmd.IMBUE, select.toByteArray()));

        assertNull(session.getInventoryTransactionState().getUserAction(),
                "userAction must remain null when confirm is rejected");
        assertEquals(GameString.COMBINE_ERROR, lastServerMessage());
    }

    @Test
    void useBanhChungDuringTetWithNonExchangeQuantityGrantsXpAndChecksChestSpace() throws IOException {
        SpecialItem banhChung = new SpecialItem();
        banhChung.setId((byte) 86);
        banhChung.setName("Banh chung");
        banhChung.setDetail("tet");
        banhChung.setUsable(true);
        SpecialItemManager.SPECIAL_ITEMS.put((byte) 86, banhChung);

        ServerConfig tetConfig = new ServerConfig();
        tetConfig.setTet(true);
        ExchangeLimitManager limitManager = new ExchangeLimitManager();

        User user = newUser(1);
        user.getSpecialItemChest().put((byte) 86, new SpecialItemChest((short) 60, banhChung));
        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, tetConfig, limitManager);

        // Use quantity = 3 during Tet -> should confirm and grant 3000 XP
        ByteArrayOutputStream select3 = new ByteArrayOutputStream();
        DataOutputStream s3Dos = new DataOutputStream(select3);
        s3Dos.writeByte(0);
        s3Dos.writeByte(1);
        s3Dos.writeInt(86);
        s3Dos.writeByte(3);
        s3Dos.flush();
        handler.imbueGem(session, new Message(Cmd.IMBUE, select3.toByteArray()));
        assertNotNull(session.getInventoryTransactionState().getUserAction());

        ByteArrayOutputStream confirm = new ByteArrayOutputStream();
        confirm.write(1);
        handler.imbueGem(session, new Message(Cmd.IMBUE, confirm.toByteArray()));

        assertEquals(57, user.getInventorySpecialItemCount((byte) 86));

        // Fill equipment chest to 96 items -> exchanging 50 banh chung for 5 items must be rejected
        Equipment dummy = createTemplateEquipment((short) 10, (byte) 0, 1000, -1, false);
        for (int i = 0; i < GameConstants.MAX_EQUIPMENT_SLOTS - 4; i++) {
            EquipmentChest c = new EquipmentChest();
            c.setEquipment(dummy);
            user.addEquipment(c);
        }

        ByteArrayOutputStream select50 = new ByteArrayOutputStream();
        DataOutputStream s50Dos = new DataOutputStream(select50);
        s50Dos.writeByte(0);
        s50Dos.writeByte(1);
        s50Dos.writeInt(86);
        s50Dos.writeByte(50);
        s50Dos.flush();
        handler.imbueGem(session, new Message(Cmd.IMBUE, select50.toByteArray()));

        assertNull(session.getInventoryTransactionState().getUserAction(),
                "Exchange must be blocked when chest does not have 5 free slots");
        assertEquals(GameString.CHEST_NO_SPACE, lastServerMessage());
    }

    @Test
    void shopPurchaseSpecialItemRejectsZeroPriceInvalidUnitAndMultiResetItem() throws IOException {
        SpecialItem luongOnlyItem = new SpecialItem();
        luongOnlyItem.setId((byte) 10);
        luongOnlyItem.setName("LuongOnly");
        luongOnlyItem.setDetail("detail");
        luongOnlyItem.setPriceXu(0);
        luongOnlyItem.setPriceLuong(50);
        luongOnlyItem.setOnSale(true);
        SpecialItemManager.SPECIAL_ITEMS.put((byte) 10, luongOnlyItem);

        SpecialItem resetItem = new SpecialItem();
        resetItem.setId((byte) 50);
        resetItem.setName("ResetPoints");
        resetItem.setDetail("reset");
        resetItem.setPriceXu(1000);
        resetItem.setPriceLuong(10);
        resetItem.setOnSale(true);
        SpecialItemManager.SPECIAL_ITEMS.put((byte) 50, resetItem);

        User user = newUser(1);
        Session session = newSession(user);
        ShopMessageHandler shopHandler = new ShopMessageHandler(recordingSender, null, null, null);

        // Try buying luongOnlyItem with xu (priceXu == 0) -> must reject
        ByteArrayOutputStream buyZeroXu = new ByteArrayOutputStream();
        DataOutputStream bzx = new DataOutputStream(buyZeroXu);
        bzx.writeByte(1); // action = buy
        bzx.writeByte(0); // unit = xu
        bzx.writeByte(10); // itemId
        bzx.writeByte(1); // qty
        bzx.flush();
        shopHandler.handleSpecialItemShop(session, new Message(Cmd.SHOP_LINHTINH, buyZeroXu.toByteArray()));
        assertEquals(0, user.getInventorySpecialItemCount((byte) 10));

        // Try buying with invalid unit = 2 -> must reject
        ByteArrayOutputStream buyBadUnit = new ByteArrayOutputStream();
        DataOutputStream bbu = new DataOutputStream(buyBadUnit);
        bbu.writeByte(1);
        bbu.writeByte(2); // invalid unit
        bbu.writeByte(10);
        bbu.writeByte(1);
        bbu.flush();
        shopHandler.handleSpecialItemShop(session, new Message(Cmd.SHOP_LINHTINH, buyBadUnit.toByteArray()));
        assertEquals(0, user.getInventorySpecialItemCount((byte) 10));
        assertEquals(1_000, user.getLuong());

        // Try buying itemId 50 (reset points) with quantity = 2 -> must reject
        ByteArrayOutputStream buyMultiReset = new ByteArrayOutputStream();
        DataOutputStream bmr = new DataOutputStream(buyMultiReset);
        bmr.writeByte(1);
        bmr.writeByte(0); // xu
        bmr.writeByte(50);
        bmr.writeByte(2); // qty > 1
        bmr.flush();
        shopHandler.handleSpecialItemShop(session, new Message(Cmd.SHOP_LINHTINH, buyMultiReset.toByteArray()));
        assertEquals(100_000, user.getXu(), "Must not charge xu when buying multiple reset-point items");
    }

    @Test
    void userHasEquipmentChecksCharacterIdAndGetEquipsSkipsExpired() {
        Equipment char1Equip = createTemplateEquipment((short) 20, (byte) 0, 1000, -1, false);
        char1Equip.setCharacterId((byte) 1);

        User user = newUser(1);
        EquipmentChest chestItem = new EquipmentChest();
        chestItem.setEquipment(char1Equip);
        chestItem.setVipLevel((byte) 1);
        user.addEquipment(chestItem);

        assertFalse(user.hasEquipment(char1Equip.getEquipIndex(), (byte) 0, (byte) 1),
                "hasEquipment must not match equipment belonging to another character");
        assertTrue(user.hasEquipment(char1Equip.getEquipIndex(), (byte) 1, (byte) 1));

        // Expired equipped item must not appear in getEquips()
        Equipment char0Equip = createTemplateEquipment((short) 21, (byte) 0, 1000, -1, false);
        EquipmentChest equipped = new EquipmentChest();
        equipped.setEquipment(char0Equip);
        user.addEquipment(equipped);
        equipped.setInUse(true);
        user.getCharacterEquips()[0][0] = equipped;
        assertEquals(char0Equip.getEquipIndex(), user.getEquips()[0]);

        equipped.setPurchaseDate(LocalDateTime.now().minusDays(40));
        assertTrue(equipped.isExpired());
        assertNotEquals(char0Equip.getEquipIndex(), user.getEquips()[0],
                "Expired equipment must be ignored by getEquips()");
    }
}
