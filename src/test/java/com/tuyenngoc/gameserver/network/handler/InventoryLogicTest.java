package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.config.ServerConfig;
import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.entity.*;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.network.handler.FormulaMessageHandler;
import com.tuyenngoc.gameserver.network.handler.InventoryMessageHandler;
import com.tuyenngoc.gameserver.network.handler.ShopMessageHandler;
import com.tuyenngoc.gameserver.server.EquipmentManager;
import com.tuyenngoc.gameserver.server.ExchangeLimitManager;
import com.tuyenngoc.gameserver.server.FabricateItemManager;
import com.tuyenngoc.gameserver.server.FormulaManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.*;

class InventoryLogicTest {

    private Map<Short, Equipment> originalEquipments;
    private List<Short> originalSaleIndexToId;
    private Map<Byte, Map<Byte, List<Short>>> originalEquipsByCharAndType;
    private Map<Byte, SpecialItem> originalSpecialItems;
    private List<FabricateItem> originalFabricateItems;
    private Map<Byte, Map<Byte, List<Formula>>> originalFormulas;
    private List<Message> sentMessages;
    private MessageSender recordingSender;

    @BeforeEach
    void setUp() {
        originalEquipments = new HashMap<>(EquipmentManager.EQUIPMENTS);
        originalSaleIndexToId = new ArrayList<>(EquipmentManager.SALE_INDEX_TO_ID);
        originalEquipsByCharAndType = new HashMap<>(EquipmentManager.EQUIPMENTS_BY_CHARACTER_AND_TYPE);
        originalSpecialItems = new HashMap<>(SpecialItemManager.SPECIAL_ITEMS);
        originalFabricateItems = FabricateItemManager.snapshot();
        originalFormulas = new HashMap<>(FormulaManager.FORMULAS);

        EquipmentManager.EQUIPMENTS.clear();
        EquipmentManager.SALE_INDEX_TO_ID.clear();
        EquipmentManager.EQUIPMENTS_BY_CHARACTER_AND_TYPE.clear();
        SpecialItemManager.SPECIAL_ITEMS.clear();
        FabricateItemManager.clear();
        FormulaManager.FORMULAS.clear();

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
        FabricateItemManager.restore(originalFabricateItems);
        FormulaManager.FORMULAS.clear();
        FormulaManager.FORMULAS.putAll(originalFormulas);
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
    void userHasEquipmentChecksEquipmentIdAndGetEquipsSkipsExpired() {
        Equipment char1Equip = createTemplateEquipment((short) 20, (byte) 0, 1000, -1, false);
        char1Equip.setCharacterId((byte) 1);

        Equipment differentEquipSameIndex = createTemplateEquipment((short) 22, (byte) 1, 500, -1, false);
        differentEquipSameIndex.setCharacterId((byte) 1);
        differentEquipSameIndex.setEquipIndex(char1Equip.getEquipIndex());

        User user = newUser(1);
        EquipmentChest chestItem = new EquipmentChest();
        chestItem.setEquipment(char1Equip);
        chestItem.setVipLevel((byte) 1);
        user.addEquipment(chestItem);

        assertFalse(user.hasEquipment(differentEquipSameIndex.getEquipmentId(), (byte) 1),
                "hasEquipment must not match another equipment sharing the same equipIndex");
        assertTrue(user.hasEquipment(char1Equip.getEquipmentId(), (byte) 1));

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

    @Test
    void formulaCraftingValidatesEquipmentIdMergedItemsAndStatRanges() throws Exception {
        FormulaMessageHandler formulaHandler = new FormulaMessageHandler(recordingSender);

        Equipment requiredGun = createTemplateEquipment((short) 100, (byte) 0, 5000, -1, false);
        requiredGun.setEquipIndex((short) 5);
        Equipment wrongTypeHat = createTemplateEquipment((short) 101, (byte) 1, 500, -1, false);
        wrongTypeHat.setEquipIndex((short) 5); // same characterId & equipIndex, different equipType/equipmentId
        Equipment resultGun = createTemplateEquipment((short) 102, (byte) 0, 10000, -1, false);
        resultGun.setEquipIndex((short) 6);

        SpecialItem material = new SpecialItem();
        material.setId((byte) 80);
        material.setName("Formula Scroll");
        material.setDetail("");
        material.setPriceXu(2000);
        material.setPriceLuong(-1);

        SpecialItem gem = new SpecialItem();
        gem.setId((byte) 81);
        gem.setName("Gem");
        gem.setDetail("");
        gem.setPriceXu(100);
        gem.setPriceLuong(-1);

        Formula formula = new Formula();
        formula.setMaterial(material);
        formula.setLevel((byte) 0);
        formula.setLevelRequired((byte) 10);
        formula.setEquipType((byte) 0);
        formula.setCharacterId((byte) 0);
        formula.setRequiredEquip(requiredGun);
        formula.setResultEquip(resultGun);
        formula.setAddPointsMin(new byte[]{1, 1, 1, 1, 1});
        formula.setAddPointsMax(new byte[]{2, 2, 2, 2, 2});
        formula.setAddPercentsMin(new byte[]{0, 0, 0, 0, 0});
        formula.setAddPercentsMax(new byte[]{1, 1, 1, 1, 1});
        formula.setDetails(new String[]{"Test"});
        // Duplicate item IDs in requiredItems: total gem needed = 2 + 2 = 4
        formula.setRequiredItems(List.of(
                new SpecialItemChest((short) 2, gem),
                new SpecialItemChest((short) 2, gem)
        ));
        FormulaManager.addFormula(formula);

        User user = newUser(1);
        user.setXu(10_000);
        Session session = newSession(user);

        // 1. User only owns wrongTypeHat (same equipIndex=5, different equipType/equipmentId) -> must fail
        EquipmentChest wrongHatChest = new EquipmentChest();
        wrongHatChest.setEquipment(wrongTypeHat);
        wrongHatChest.setVipLevel((byte) 0);
        user.addEquipment(wrongHatChest);
        user.addSpecialItemChest(new SpecialItemChest((short) 5, gem));

        ByteArrayOutputStream craftReq = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(craftReq);
        dos.writeByte(material.getId());
        dos.writeByte(2); // action = craft
        dos.writeByte(0); // formula index
        dos.flush();

        formulaHandler.handleMergeEquipments(session, new Message(Cmd.FOMULA, craftReq.toByteArray()));
        assertEquals(10_000, user.getXu(), "Must not deduct xu when required equipmentId is missing");
        assertEquals(5, user.getInventorySpecialItemCount(gem.getId()));
        assertTrue(user.hasEquipment(wrongTypeHat.getEquipmentId(), (byte) 0));

        // 2. Give user the exact requiredGun, but only 3 gems (less than merged total 4) -> must fail
        EquipmentChest requiredGunChest = new EquipmentChest();
        requiredGunChest.setEquipment(requiredGun);
        requiredGunChest.setVipLevel((byte) 0);
        user.addEquipment(requiredGunChest);
        user.getSpecialItemById(gem.getId()).setQuantity((short) 3);

        formulaHandler.handleMergeEquipments(session, new Message(Cmd.FOMULA, craftReq.toByteArray()));
        assertEquals(10_000, user.getXu(), "Must not deduct xu when aggregated required item count is insufficient");
        assertEquals(3, user.getInventorySpecialItemCount(gem.getId()));
        assertTrue(user.hasEquipment(requiredGun.getEquipmentId(), (byte) 0));

        // 3. Invalid stat range (min > max) -> must fail cleanly without deducting xu or items
        user.getSpecialItemById(gem.getId()).setQuantity((short) 4);
        formula.setAddPointsMin(new byte[]{5, 1, 1, 1, 1});
        formulaHandler.handleMergeEquipments(session, new Message(Cmd.FOMULA, craftReq.toByteArray()));
        assertEquals(10_000, user.getXu(), "Must not deduct xu when formula stat range is invalid");
        assertEquals(4, user.getInventorySpecialItemCount(gem.getId()));
        assertTrue(user.hasEquipment(requiredGun.getEquipmentId(), (byte) 0));

        // 4. Valid stat range + sufficient merged items + exact requiredGun -> must succeed
        formula.setAddPointsMin(new byte[]{1, 1, 1, 1, 1});
        formulaHandler.handleMergeEquipments(session, new Message(Cmd.FOMULA, craftReq.toByteArray()));
        assertEquals(8_000, user.getXu(), "Must deduct materialPriceXu when user has no formula scroll");
        assertEquals(0, user.getInventorySpecialItemCount(gem.getId()), "Must consume merged total of 4 gems");
        assertFalse(user.hasEquipment(requiredGun.getEquipmentId(), (byte) 0), "Must consume required equipment");
        assertTrue(user.hasEquipment(resultGun.getEquipmentId(), (byte) 1), "Must grant crafted equipment at vipLevel + 1");
    }

    @Test
    void concurrentBanhChungVip3GoldExchangeNeverExceedsServerLimit() throws Exception {
        SpecialItem banhChung = new SpecialItem();
        banhChung.setId((byte) 86);
        banhChung.setName("Banh chung");
        banhChung.setDetail("tet");
        banhChung.setUsable(true);
        SpecialItemManager.SPECIAL_ITEMS.put((byte) 86, banhChung);

        for (byte equipType = 0; equipType < 5; equipType++) {
            Equipment equip = createTemplateEquipment((short) (30 + equipType), equipType, 0, -1, false);
            equip.setCharacterId((byte) 0);
            equip.setEquipIndex((short) (30 + equipType));
            EquipmentManager.addEquipment(equip);
        }

        ServerConfig tetConfig = new ServerConfig();
        tetConfig.setTet(true);
        ExchangeLimitManager limitManager = new ExchangeLimitManager();
        MessageSender concurrentSender = new MessageSender(null) {
            @Override
            public void sendTo(Session session, Message ms) {
            }

            @Override
            public void sendTo(User user, Message ms) {
            }
        };
        InventoryMessageHandler handler = new InventoryMessageHandler(concurrentSender, tetConfig, limitManager);

        int playerCount = 16;
        List<User> users = new ArrayList<>(playerCount);
        List<Session> sessions = new ArrayList<>(playerCount);

        ByteArrayOutputStream select150 = new ByteArrayOutputStream();
        DataOutputStream s150Dos = new DataOutputStream(select150);
        s150Dos.writeByte(0);
        s150Dos.writeByte(1);
        s150Dos.writeInt(86);
        s150Dos.writeByte(150);
        s150Dos.flush();
        byte[] selectPayload = select150.toByteArray();

        for (int i = 0; i < playerCount; i++) {
            User user = newUser(i + 1);
            user.getSpecialItemChest().put((byte) 86, new SpecialItemChest((short) 150, banhChung));
            Session session = newSession(user);
            // All players pass the confirmation step while slots are still available
            handler.imbueGem(session, new Message(Cmd.IMBUE, selectPayload));
            assertNotNull(session.getInventoryTransactionState().getUserAction());
            users.add(user);
            sessions.add(session);
        }

        CountDownLatch ready = new CountDownLatch(playerCount);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>(playerCount);
            for (Session session : sessions) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        handler.imbueGem(session, new Message(Cmd.IMBUE, new byte[]{1}));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        }

        int winners = 0;
        for (User user : users) {
            if (user.getEquipmentChest().size() == 5) {
                winners++;
                assertEquals(0, user.getInventorySpecialItemCount((byte) 86));
            } else {
                assertEquals(0, user.getEquipmentChest().size());
                assertEquals(150, user.getInventorySpecialItemCount((byte) 86));
            }
        }
        assertEquals(2, winners, "VIP-3 Gold exchange must allow at most 2 winners per 3-hour cycle");
        assertTrue(limitManager.isGoldLimitReached(2));
    }

    @Test
    void craftedEquipmentStatsFollowQualityTiers() throws Exception {
        Equipment requiredGun = createTemplateEquipment((short) 100, (byte) 0, 5000, -1, false);
        Equipment goldGun = createTemplateEquipment((short) 102, (byte) 0, 10000, -1, false);
        SpecialItem scroll = createSpecialItem((byte) 80, "Formula Scroll");
        scroll.setPriceXu(1);

        Formula formula = new Formula();
        formula.setMaterial(scroll);
        formula.setRequiredEquip(requiredGun);
        formula.setResultEquip(goldGun);
        formula.setAddPointsMin(new byte[]{25, 25, 25, 25, 25});
        formula.setAddPointsMax(new byte[]{30, 30, 30, 30, 30});
        formula.setAddPercentsMin(new byte[]{12, 12, 12, 12, 12});
        formula.setAddPercentsMax(new byte[]{14, 14, 14, 14, 14});
        FormulaManager.addFormula(formula);

        FormulaMessageHandler formulaHandler = new FormulaMessageHandler(recordingSender);
        User user = newUser(1);
        Session session = newSession(user);
        int crafts = 40;
        for (int i = 0; i < crafts; i++) {
            EquipmentChest requiredChest = new EquipmentChest();
            requiredChest.setEquipment(requiredGun);
            user.addEquipment(requiredChest);
            formulaHandler.handleMergeEquipments(session, new Message(Cmd.FOMULA, new byte[]{80, 2, 0}));
        }

        assertEquals(crafts, user.getEquipmentChest().size());
        for (EquipmentChest crafted : user.getEquipmentChest().values()) {
            assertEquals(goldGun, crafted.getEquipment());
            assertMatchesQualityTier(crafted, formula.getAddPointsMin(), formula.getAddPointsMax(),
                    formula.getAddPercentsMin(), formula.getAddPercentsMax());
        }
    }

    @Test
    void craftMessageAnnouncesQualityTierAndWhatWasPaid() throws Exception {
        Equipment requiredGun = createTemplateEquipment((short) 100, (byte) 0, 5000, -1, false);
        Equipment goldGun = createTemplateEquipment((short) 102, (byte) 0, 10000, -1, false);
        goldGun.setName("súng vàng");
        SpecialItem scroll = createSpecialItem((byte) 80, "Formula Scroll");
        scroll.setPriceXu(50_000);

        Formula formula = new Formula();
        formula.setMaterial(scroll);
        formula.setLevel((byte) 2);
        formula.setRequiredEquip(requiredGun);
        formula.setResultEquip(goldGun);
        formula.setAddPointsMin(filled((byte) 25));
        formula.setAddPointsMax(filled((byte) 30));
        formula.setAddPercentsMin(filled((byte) 12));
        formula.setAddPercentsMax(filled((byte) 14));
        FormulaManager.addFormula(formula);

        FormulaMessageHandler formulaHandler = new FormulaMessageHandler(recordingSender);
        User user = newUser(1);
        user.setXu(5_000_000);
        user.addSpecialItemChest(new SpecialItemChest((short) 20, scroll));
        Session session = newSession(user);

        for (int i = 0; i < 40; i++) {
            EquipmentChest requiredChest = new EquipmentChest();
            requiredChest.setEquipment(requiredGun);
            requiredChest.setVipLevel((byte) 2);
            user.addEquipment(requiredChest);
            Set<Integer> keysBefore = new HashSet<>(user.getEquipmentChest().keySet());

            formulaHandler.handleMergeEquipments(session, new Message(Cmd.FOMULA, new byte[]{80, 2, 0}));

            EquipmentChest crafted = user.getEquipmentChest().values().stream()
                    .filter(equip -> !keysBefore.contains(equip.getKey())).findFirst().orElseThrow();
            String message = lastCraftMessage();
            assertEquals(message.contains("[Tuyệt Tác]"), message.startsWith("TUYỆT TÁC! "), message);
            assertTrue(message.contains("súng vàng cấp 3 [" + tierNameFromGoldStats(crafted) + "]"), message);
            // Có 20 công thức: 20 lần đầu dùng công thức, sau đó mới tới xu
            assertTrue(message.endsWith(i < 20 ? "Đã dùng 1 công thức." : "Đã trừ 50.000 xu."), message);
        }
        assertEquals(4_000_000, user.getXu());
        assertEquals(0, user.getInventorySpecialItemCount((byte) 80));
    }

    @Test
    void failedCraftKeepsFailureMessage() throws Exception {
        Formula formula = new Formula();
        formula.setMaterial(createSpecialItem((byte) 80, "Formula Scroll"));
        formula.setRequiredEquip(createTemplateEquipment((short) 100, (byte) 0, 5000, -1, false));
        formula.setResultEquip(createTemplateEquipment((short) 102, (byte) 0, 10000, -1, false));
        FormulaManager.addFormula(formula);

        new FormulaMessageHandler(recordingSender).handleMergeEquipments(
                newSession(newUser(1)), new Message(Cmd.FOMULA, new byte[]{80, 2, 0}));

        assertEquals(GameString.ITEM_CRAFT_FAILURE, lastCraftMessage());
    }

    private String tierNameFromGoldStats(EquipmentChest equip) {
        int maxPoint = 0;
        int minPoint = Integer.MAX_VALUE;
        boolean hasMaxed = false;
        boolean allNearMax = true;
        for (int i = 0; i < 5; i++) {
            int point = equip.getAddPoints()[i];
            int percent = equip.getAddPercents()[i];
            maxPoint = Math.max(maxPoint, point);
            minPoint = Math.min(minPoint, point);
            hasMaxed |= point == 30 || percent == 14;
            allNearMax &= point >= 29 && percent >= 13;
        }
        if (hasMaxed) {
            return "Tuyệt Tác";
        }
        if (allNearMax) {
            return "Hoàn Mỹ";
        }
        // Điểm 27 có ở cả hai bậc: khi mọi điểm đều là 27 thì không suy ngược được, lấy theo thông báo
        if (minPoint == 27 && maxPoint == 27) {
            return lastCraftMessage().contains("[Thô Sơ]") ? "Thô Sơ" : "Tinh Xảo";
        }
        return maxPoint > 27 ? "Tinh Xảo" : "Thô Sơ";
    }

    private String lastCraftMessage() {
        for (int i = sentMessages.size() - 1; i >= 0; i--) {
            Message ms = sentMessages.get(i);
            if (ms.getCommand() == Cmd.FOMULA) {
                try {
                    DataInputStream dis = new DataInputStream(new ByteArrayInputStream(ms.getData()));
                    assertEquals(0, dis.readByte());
                    return dis.readUTF();
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            }
        }
        throw new AssertionError("No craft result was sent");
    }

    @Test
    void tetGoldSetStatsFollowQualityTiers() throws Exception {
        byte[][] pointRanges = {{15, 20}, {20, 25}, {25, 30}};
        byte[][] percentRanges = {{8, 10}, {10, 12}, {12, 14}};
        for (int vip = 0; vip < 3; vip++) {
            for (EquipmentChest equip : exchangeTetSets((byte) 86, (short) 30, (vip + 1) * 50)) {
                assertEquals(vip + 1, equip.getVipLevel());
                assertMatchesQualityTier(equip, filled(pointRanges[vip][0]), filled(pointRanges[vip][1]),
                        filled(percentRanges[vip][0]), filled(percentRanges[vip][1]));
            }
        }
    }

    @Test
    void tetSilverSetStatsFollowQualityTiersAndKeepFixedStats() throws Exception {
        int[] mainStatByType = {1, 0, 2, 3, 4};
        int[][] percentStatsByType = {{1, 4}, {0, 3}, {2, 4}, {0, 1}, {2, 3}};
        byte[] fixedPoints = {5, 7, 9};
        byte[][] mainRanges = {{10, 15}, {15, 20}, {20, 25}};
        byte[][] percentRanges = {{2, 4}, {4, 6}, {6, 8}};
        for (int vip = 0; vip < 3; vip++) {
            for (EquipmentChest equip : exchangeTetSets((byte) 87, (short) 25, (vip + 1) * 50)) {
                assertEquals(vip + 1, equip.getVipLevel());
                byte type = equip.getEquipment().getEquipType();
                byte[] pointsMin = filled(fixedPoints[vip]);
                byte[] pointsMax = filled(fixedPoints[vip]);
                pointsMin[mainStatByType[type]] = mainRanges[vip][0];
                pointsMax[mainStatByType[type]] = mainRanges[vip][1];
                byte[] percentsMin = new byte[5];
                byte[] percentsMax = new byte[5];
                for (int stat : percentStatsByType[type]) {
                    percentsMin[stat] = percentRanges[vip][0];
                    percentsMax[stat] = percentRanges[vip][1];
                }
                assertMatchesQualityTier(equip, pointsMin, pointsMax, percentsMin, percentsMax);
            }
        }
    }

    private List<EquipmentChest> exchangeTetSets(byte cakeId, short firstEquipIndex, int quantity) throws IOException {
        SpecialItem cake = createSpecialItem(cakeId, "Cake");
        cake.setUsable(true);
        for (byte equipType = 0; equipType < 5; equipType++) {
            EquipmentManager.addEquipment(createTemplateEquipment(
                    (short) (firstEquipIndex + equipType), equipType, 0, -1, false));
        }
        ServerConfig tetConfig = new ServerConfig();
        tetConfig.setTet(true);

        int players = 10;
        List<EquipmentChest> equips = new ArrayList<>();
        for (int i = 0; i < players; i++) {
            User user = newUser(i + 1);
            user.getSpecialItemChest().put(cakeId, new SpecialItemChest((short) quantity, cake));
            Session session = newSession(user);
            InventoryMessageHandler handler =
                    new InventoryMessageHandler(recordingSender, tetConfig, new ExchangeLimitManager());
            handler.imbueGem(session, createImbueSelectMessage(new int[][]{{cakeId, quantity}}));
            handler.imbueGem(session, new Message(Cmd.IMBUE, new byte[]{1}));
            equips.addAll(user.getEquipmentChest().values());
        }
        assertEquals(players * 5, equips.size());
        return equips;
    }

    private static byte[] filled(byte value) {
        return new byte[]{value, value, value, value, value};
    }

    /**
     * A maxed stat only exists on the rarest tier, where at most three stats are maxed and the rest sit at max - 1.
     */
    private static void assertMatchesQualityTier(EquipmentChest equip, byte[] pointsMin, byte[] pointsMax,
                                                 byte[] percentsMin, byte[] percentsMax) {
        int maxed = 0;
        int belowNearMax = 0;
        for (int i = 0; i < 10; i++) {
            boolean isPoint = i < 5;
            int value = isPoint ? equip.getAddPoints()[i] : equip.getAddPercents()[i - 5];
            int min = isPoint ? pointsMin[i] : percentsMin[i - 5];
            int max = isPoint ? pointsMax[i] : percentsMax[i - 5];
            assertTrue(value >= min && value <= max, "Stat " + i + " = " + value + " outside [" + min + ", " + max + "]");
            if (min == max) {
                continue;
            }
            if (value == max) {
                maxed++;
            } else if (value < max - 1) {
                belowNearMax++;
            }
        }
        assertTrue(maxed <= 3, "At most 3 stats may be maxed but found " + maxed);
        assertTrue(maxed == 0 || belowNearMax == 0, "Item with a maxed stat must have every other stat at max - 1");
    }

    @Test
    void shopAllowsStackAboveOneHundredUpToMaxQuantity() throws Exception {
        SpecialItem gem = createSaleItem((byte) 20, false);
        User user = newUser(1);
        user.getSpecialItemChest().put(gem.getId(), new SpecialItemChest((short) 100, gem));
        ShopMessageHandler shopHandler = new ShopMessageHandler(recordingSender, null, null, null);

        shopHandler.handleSpecialItemShop(newSession(user), buySpecialItemMessage(gem.getId(), 100));
        assertEquals(200, user.getInventorySpecialItemCount(gem.getId()));

        user.getSpecialItemById(gem.getId()).setQuantity((short) (GameConstants.MAX_QUANTITY - 1));
        int xuBefore = user.getXu();
        shopHandler.handleSpecialItemShop(newSession(user), buySpecialItemMessage(gem.getId(), 2));
        assertEquals(GameConstants.MAX_QUANTITY - 1, user.getInventorySpecialItemCount(gem.getId()));
        assertEquals(xuBefore, user.getXu(), "Must not charge for items the stack cannot hold");
        assertEquals(GameString.CHEST_MAXIMUM_REACHED, lastServerMessage());
    }

    @Test
    void shopRejectsNewItemWhenAllSlotsAreUsed() throws Exception {
        SpecialItem owned = createSaleItem((byte) 0, false);
        User user = newUser(1);
        for (byte id = 0; id < GameConstants.MAX_SPECIAL_ITEM_SLOTS; id++) {
            user.getSpecialItemChest().put(id, new SpecialItemChest((short) 1, createSaleItem(id, false)));
        }
        SpecialItem extra = createSaleItem(GameConstants.MAX_SPECIAL_ITEM_SLOTS, false);
        ShopMessageHandler shopHandler = new ShopMessageHandler(recordingSender, null, null, null);

        int xuBefore = user.getXu();
        shopHandler.handleSpecialItemShop(newSession(user), buySpecialItemMessage(extra.getId(), 1));
        assertEquals(0, user.getInventorySpecialItemCount(extra.getId()));
        assertEquals(xuBefore, user.getXu());
        assertEquals(GameString.CHEST_NO_SPACE, lastServerMessage());

        shopHandler.handleSpecialItemShop(newSession(user), buySpecialItemMessage(owned.getId(), 1));
        assertEquals(2, user.getInventorySpecialItemCount(owned.getId()), "Existing stacks need no new slot");
    }

    @Test
    void shopLimitsMaterialsToOneHundredPerDayAcrossAllMaterials() throws Exception {
        SpecialItem iron = createSaleItem((byte) 63, true);
        SpecialItem silver = createSaleItem((byte) 65, true);
        User user = newUser(1);
        Session session = newSession(user);
        ShopMessageHandler shopHandler = new ShopMessageHandler(recordingSender, null, null, null);

        shopHandler.handleSpecialItemShop(session, buySpecialItemMessage(iron.getId(), 60));
        shopHandler.handleSpecialItemShop(session, buySpecialItemMessage(silver.getId(), 41));
        assertEquals(60, user.getInventorySpecialItemCount(iron.getId()));
        assertEquals(0, user.getInventorySpecialItemCount(silver.getId()));

        shopHandler.handleSpecialItemShop(session, buySpecialItemMessage(silver.getId(), 40));
        assertEquals(40, user.getInventorySpecialItemCount(silver.getId()));
        assertEquals(100, user.getMaterialsPurchased());

        shopHandler.handleSpecialItemShop(session, buySpecialItemMessage(iron.getId(), 1));
        assertEquals(60, user.getInventorySpecialItemCount(iron.getId()));
        assertEquals(GameString.MATERIAL_PURCHASE_LIMIT, lastServerMessage());
    }

    private SpecialItem createSaleItem(byte id, boolean material) {
        SpecialItem item = createSpecialItem(id, "Item" + id);
        item.setPriceXu(10);
        item.setOnSale(true);
        item.setMaterial(material);
        return item;
    }

    private Message buySpecialItemMessage(byte itemId, int quantity) {
        return new Message(Cmd.SHOP_LINHTINH, new byte[]{1, 0, itemId, (byte) quantity});
    }

    private SpecialItem createSpecialItem(byte id, String name) {
        SpecialItem item = new SpecialItem();
        item.setId(id);
        item.setName(name);
        item.setDetail(name + " detail");
        SpecialItemManager.SPECIAL_ITEMS.put(id, item);
        return item;
    }

    private Message createImbueSelectMessage(int[][] itemIdAndQty) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(bos);
        dos.writeByte(0);
        dos.writeByte(itemIdAndQty.length);
        for (int[] pair : itemIdAndQty) {
            dos.writeInt(pair[0]);
            dos.writeByte(pair[1]);
        }
        dos.flush();
        return new Message(Cmd.IMBUE, bos.toByteArray());
    }

    @Test
    void fabricateItemDeductsRequiredCurrencyAndItemsAndGrantsRewards() throws IOException {
        SpecialItem matA = createSpecialItem((byte) 60, "MatA");
        SpecialItem matB = createSpecialItem((byte) 61, "MatB");
        SpecialItem rewardItem = createSpecialItem((byte) 62, "RewardBox");

        FabricateItem recipe = new FabricateItem();
        recipe.setId(1);
        recipe.setXuRequire(5_000);
        recipe.setLuongRequire(10);
        recipe.getItemRequire().add(new SpecialItemChest((short) 2, matA));
        recipe.getItemRequire().add(new SpecialItemChest((short) 3, matB));
        recipe.setRewardXu(1_000);
        recipe.setRewardLuong(2);
        recipe.setRewardCup(5);
        recipe.setRewardExp(200);
        recipe.getRewardItem().add(new SpecialItemChest((short) 4, rewardItem));
        recipe.setConfirmationMessage("Confirm craft?");
        recipe.setCompletionMessage("Crafted!");
        FabricateItemManager.register(recipe);

        User user = newUser(1);
        user.setXu(10_000);
        user.setLuong(20);
        user.setCup(50);
        user.getSpecialItemChest().put((byte) 60, new SpecialItemChest((short) 5, matA));
        user.getSpecialItemChest().put((byte) 61, new SpecialItemChest((short) 3, matB));

        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 2}, {61, 3}}));
        assertNotNull(session.getInventoryTransactionState().getFabricateItem());

        handler.imbueGem(session, new Message(Cmd.IMBUE, new byte[]{1}));

        assertEquals(6_000, user.getXu(), "Xu should reflect -5000 require + 1000 reward");
        assertEquals(12, user.getLuong(), "Luong should reflect -10 require + 2 reward");
        assertEquals(55, user.getCup());
        assertEquals(200, user.getCurrentXp());
        assertEquals(3, user.getInventorySpecialItemCount((byte) 60));
        assertEquals(0, user.getInventorySpecialItemCount((byte) 61));
        assertEquals(4, user.getInventorySpecialItemCount((byte) 62));
        assertEquals("Crafted!", lastServerMessage());
    }

    @Test
    void fabricateItemRejectsInsufficientCurrencyAtConfirmAndExecute() throws IOException {
        SpecialItem matA = createSpecialItem((byte) 60, "MatA");
        SpecialItem rewardItem = createSpecialItem((byte) 62, "RewardBox");

        FabricateItem recipe = new FabricateItem();
        recipe.setId(2);
        recipe.setXuRequire(5_000);
        recipe.setLuongRequire(10);
        recipe.getItemRequire().add(new SpecialItemChest((short) 2, matA));
        recipe.getRewardItem().add(new SpecialItemChest((short) 1, rewardItem));
        recipe.setConfirmationMessage("Confirm?");
        recipe.setCompletionMessage("Done!");
        FabricateItemManager.register(recipe);

        User user = newUser(1);
        user.setXu(4_999);
        user.setLuong(10);
        user.getSpecialItemChest().put((byte) 60, new SpecialItemChest((short) 2, matA));

        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        // Fail at confirm when xu < xuRequire
        handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 2}}));
        assertNull(session.getInventoryTransactionState().getUserAction());
        assertEquals(GameString.INSUFFICIENT_FUNDS, lastServerMessage());

        // Pass confirm when currency is sufficient, then spend luong before execute
        user.setXu(5_000);
        handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 2}}));
        assertNotNull(session.getInventoryTransactionState().getUserAction());

        user.setLuong(9);
        handler.imbueGem(session, new Message(Cmd.IMBUE, new byte[]{1}));

        assertEquals(GameString.INSUFFICIENT_FUNDS, lastServerMessage());
        assertEquals(5_000, user.getXu());
        assertEquals(9, user.getLuong());
        assertEquals(2, user.getInventorySpecialItemCount((byte) 60));
        assertEquals(0, user.getInventorySpecialItemCount((byte) 62));
    }

    @Test
    void fabricateItemDoesNotMatchSubsetWhenExtraItemIsInvalid() throws IOException {
        SpecialItem matA = createSpecialItem((byte) 60, "MatA");
        SpecialItem matB = createSpecialItem((byte) 61, "MatB");

        FabricateItem recipe = new FabricateItem();
        recipe.setId(3);
        recipe.getItemRequire().add(new SpecialItemChest((short) 1, matA));
        recipe.setConfirmationMessage("Confirm A?");
        recipe.setCompletionMessage(null);
        FabricateItemManager.register(recipe);

        User user = newUser(1);
        user.getSpecialItemChest().put((byte) 60, new SpecialItemChest((short) 1, matA));
        user.getSpecialItemChest().put((byte) 61, new SpecialItemChest((short) 1, matB));

        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        // Request matA(1) + matB(5) while user only has matB(1): must reject, not match recipe for matA(1)
        handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 1}, {61, 5}}));
        assertNull(session.getInventoryTransactionState().getUserAction());
        assertEquals(GameString.COMBINE_ERROR, lastServerMessage());
    }

    @Test
    void fabricateItemRejectsRewardExceedingMaxQuantityAndHandlesNullMessages() throws IOException {
        SpecialItem matA = createSpecialItem((byte) 60, "MatA");
        SpecialItem rewardItem = createSpecialItem((byte) 62, "RewardBox");

        FabricateItem recipe = new FabricateItem();
        recipe.setId(4);
        recipe.getItemRequire().add(new SpecialItemChest((short) 1, matA));
        recipe.getRewardItem().add(new SpecialItemChest((short) 5, rewardItem));
        recipe.setConfirmationMessage(null);
        recipe.setCompletionMessage(null);
        FabricateItemManager.register(recipe);

        User user = newUser(1);
        user.getSpecialItemChest().put((byte) 60, new SpecialItemChest((short) 2, matA));
        user.getSpecialItemChest().put((byte) 62, new SpecialItemChest((short) (GameConstants.MAX_QUANTITY - 2), rewardItem));

        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        // Exceeds MAX_QUANTITY -> rejected
        handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 1}}));
        assertNull(session.getInventoryTransactionState().getUserAction());
        assertEquals(GameString.CHEST_NO_SPACE, lastServerMessage());

        // Fits within MAX_QUANTITY and null messages do not throw NPE
        user.getSpecialItemChest().put((byte) 62, new SpecialItemChest((short) 10, rewardItem));
        assertDoesNotThrow(() -> {
            handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 1}}));
            handler.imbueGem(session, new Message(Cmd.IMBUE, new byte[]{1}));
        });
        assertEquals(1, user.getInventorySpecialItemCount((byte) 60));
        assertEquals(15, user.getInventorySpecialItemCount((byte) 62));
    }

    @Test
    void fabricateItemManagerRejectsDuplicateRequireAndRespectsActiveTimeWindow() throws IOException {
        SpecialItem matA = createSpecialItem((byte) 60, "MatA");
        SpecialItem rewardItem = createSpecialItem((byte) 62, "RewardBox");

        LocalDateTime start = LocalDateTime.of(2026, 12, 15, 10, 0);
        LocalDateTime end = LocalDateTime.of(2026, 12, 15, 20, 0);

        FabricateItem recipe1 = new FabricateItem();
        recipe1.setId(10);
        recipe1.getItemRequire().add(new SpecialItemChest((short) 2, matA));
        recipe1.getRewardItem().add(new SpecialItemChest((short) 1, rewardItem));
        recipe1.setStartTime(start);
        recipe1.setEndTime(end);
        recipe1.setConfirmationMessage("Event craft?");
        recipe1.setCompletionMessage("Event done!");
        assertTrue(FabricateItemManager.register(recipe1));

        // Duplicate item_require must be rejected
        FabricateItem duplicate = new FabricateItem();
        duplicate.setId(11);
        duplicate.getItemRequire().add(new SpecialItemChest((short) 2, matA));
        assertFalse(FabricateItemManager.register(duplicate));

        List<SpecialItemChest> selected = List.of(new SpecialItemChest((short) 2, matA));
        assertNull(FabricateItemManager.match(selected, start.minusMinutes(1)));
        assertNotNull(FabricateItemManager.match(selected, start.plusHours(1)));
        assertNull(FabricateItemManager.match(selected, end.plusMinutes(1)));

        recipe1.setActive(false);
        assertNull(FabricateItemManager.match(selected, start.plusHours(1)));
    }

    @Test
    void fabricateItemSupportsBatchCraftingAndRespectsAllowBatchFlag() throws IOException {
        SpecialItem matA = createSpecialItem((byte) 60, "MatA");
        SpecialItem matB = createSpecialItem((byte) 61, "MatB");
        SpecialItem rewardItem = createSpecialItem((byte) 62, "RewardBox");

        FabricateItem recipe = new FabricateItem();
        recipe.setId(20);
        recipe.setXuRequire(1_000);
        recipe.setLuongRequire(2);
        recipe.getItemRequire().add(new SpecialItemChest((short) 2, matA));
        recipe.getItemRequire().add(new SpecialItemChest((short) 3, matB));
        recipe.setRewardXu(500);
        recipe.getRewardItem().add(new SpecialItemChest((short) 1, rewardItem));
        recipe.setConfirmationMessage("Craft box?");
        recipe.setCompletionMessage("Done!");
        recipe.setAllowBatch(true);
        FabricateItemManager.register(recipe);

        User user = newUser(1);
        user.setXu(10_000);
        user.setLuong(10);
        user.getSpecialItemChest().put((byte) 60, new SpecialItemChest((short) 10, matA));
        user.getSpecialItemChest().put((byte) 61, new SpecialItemChest((short) 15, matB));

        Session session = newSession(user);
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null);

        // Select 3x batch: matA(6) + matB(9)
        handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 6}, {61, 9}}));
        assertEquals(3, session.getInventoryTransactionState().getFabricateBatchCount());

        handler.imbueGem(session, new Message(Cmd.IMBUE, new byte[]{1}));

        assertEquals(8_500, user.getXu(), "Xu should be 10000 - 3000 + 1500");
        assertEquals(4, user.getLuong(), "Luong should be 10 - 6");
        assertEquals(4, user.getInventorySpecialItemCount((byte) 60));
        assertEquals(6, user.getInventorySpecialItemCount((byte) 61));
        assertEquals(3, user.getInventorySpecialItemCount((byte) 62));

        // Disable batch -> 2x selection must not match
        recipe.setAllowBatch(false);
        handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 4}, {61, 6}}));
        assertNull(session.getInventoryTransactionState().getUserAction());
        assertEquals(GameString.COMBINE_ERROR, lastServerMessage());
    }

    @Test
    void fabricateItemAppliesSuccessRatePerBatchRoll() throws IOException {
        SpecialItem matA = createSpecialItem((byte) 60, "MatA");
        SpecialItem rewardItem = createSpecialItem((byte) 62, "RewardBox");

        FabricateItem recipe = new FabricateItem();
        recipe.setId(30);
        recipe.setXuRequire(1_000);
        recipe.getItemRequire().add(new SpecialItemChest((short) 1, matA));
        recipe.setRewardXu(500);
        recipe.getRewardItem().add(new SpecialItemChest((short) 2, rewardItem));
        recipe.setSuccessRate(50);
        recipe.setConfirmationMessage("Craft?");
        recipe.setCompletionMessage("Success");
        FabricateItemManager.register(recipe);

        // Controlled rolls: 10 (pass), 80 (fail), 49 (pass) -> 2/3 succeed; then 90 (fail) -> 0/1
        int[] rolls = {10, 80, 49, 90};
        int[] rollIdx = {0};
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null) {
            @Override
            protected int nextFabricateRoll() {
                return rolls[rollIdx[0]++];
            }
        };

        User user = newUser(1);
        user.setXu(10_000);
        user.getSpecialItemChest().put((byte) 60, new SpecialItemChest((short) 4, matA));
        Session session = newSession(user);

        // Batch x3 -> 2 succeed, 1 fails
        handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 3}}));
        handler.imbueGem(session, new Message(Cmd.IMBUE, new byte[]{1}));

        assertEquals(8_000, user.getXu(), "Xu: 10000 - 3000 + 1000");
        assertEquals(1, user.getInventorySpecialItemCount((byte) 60));
        assertEquals(4, user.getInventorySpecialItemCount((byte) 62), "2 successes * 2 reward items");
        assertEquals("Success (2/3)", lastServerMessage());

        // Single craft -> fails (roll 90 >= 50)
        handler.imbueGem(session, createImbueSelectMessage(new int[][]{{60, 1}}));
        handler.imbueGem(session, new Message(Cmd.IMBUE, new byte[]{1}));

        assertEquals(7_000, user.getXu(), "Xu still deducted on failure");
        assertEquals(0, user.getInventorySpecialItemCount((byte) 60));
        assertEquals(4, user.getInventorySpecialItemCount((byte) 62), "No reward on failure");
        assertEquals(GameString.COMBINE_FAILURE, lastServerMessage());
    }

    @Test
    void fabricateItemEnforcesDailyAndGlobalLimitsAtomically() throws Exception {
        SpecialItem matA = createSpecialItem((byte) 60, "MatA");
        SpecialItem rewardItem = createSpecialItem((byte) 62, "RewardBox");

        FabricateItem recipe = new FabricateItem();
        recipe.setId(40);
        recipe.getItemRequire().add(new SpecialItemChest((short) 1, matA));
        recipe.getRewardItem().add(new SpecialItemChest((short) 1, rewardItem));
        recipe.setDailyLimit(1);
        recipe.setGlobalLimit(3);
        recipe.setConfirmationMessage("Limited craft?");
        recipe.setCompletionMessage("OK");
        FabricateItemManager.register(recipe);

        LocalDateTime[] clock = {LocalDateTime.of(2026, 12, 15, 12, 0)};
        InventoryMessageHandler handler = new InventoryMessageHandler(recordingSender, null, null) {
            @Override
            protected LocalDateTime currentDateTime() {
                return clock[0];
            }
        };

        // 8 concurrent users try to craft when globalLimit = 3
        int playerCount = 8;
        List<User> users = new ArrayList<>();
        List<Session> sessions = new ArrayList<>();
        for (int i = 0; i < playerCount; i++) {
            User u = newUser(100 + i);
            u.getSpecialItemChest().put((byte) 60, new SpecialItemChest((short) 2, matA));
            Session s = newSession(u);
            handler.imbueGem(s, createImbueSelectMessage(new int[][]{{60, 1}}));
            users.add(u);
            sessions.add(s);
        }

        CountDownLatch ready = new CountDownLatch(playerCount);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor()) {
            List<Future<?>> futures = new ArrayList<>();
            for (Session s : sessions) {
                futures.add(executor.submit(() -> {
                    ready.countDown();
                    try {
                        start.await();
                        handler.imbueGem(s, new Message(Cmd.IMBUE, new byte[]{1}));
                    } catch (Exception e) {
                        throw new RuntimeException(e);
                    }
                }));
            }
            ready.await();
            start.countDown();
            for (Future<?> f : futures) {
                f.get();
            }
        }

        int winners = 0;
        for (User u : users) {
            if (u.getInventorySpecialItemCount((byte) 62) == 1) {
                winners++;
            }
        }
        assertEquals(3, winners, "Global limit must allow at most 3 crafts");

        // Advance to next day -> limits reset automatically
        clock[0] = clock[0].plusDays(1);
        User nextDayUser = users.getFirst();
        Session nextDaySession = sessions.getFirst();
        handler.imbueGem(nextDaySession, createImbueSelectMessage(new int[][]{{60, 1}}));
        handler.imbueGem(nextDaySession, new Message(Cmd.IMBUE, new byte[]{1}));

        // Trying a 2nd time on the same day must be blocked by dailyLimit = 1
        nextDayUser.getSpecialItemChest().put((byte) 60, new SpecialItemChest((short) 1, matA));
        handler.imbueGem(nextDaySession, createImbueSelectMessage(new int[][]{{60, 1}}));
        assertNull(nextDaySession.getInventoryTransactionState().getUserAction());
        assertEquals(GameString.FABRICATE_LIMIT_REACHED, lastServerMessage());
    }
}
