package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.entity.FabricateItem;
import com.tuyenngoc.gameserver.entity.SpecialItem;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.network.handler.InventoryMessageHandler;
import com.tuyenngoc.gameserver.server.FabricateItemManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class GemUpgradeMissionTest {

    private HashMap<Byte, SpecialItem> originalSpecialItems;
    private List<FabricateItem> originalFabricateItems;
    private List<Message> sentMessages;
    private MessageSender recordingSender;

    @BeforeEach
    void setUp() {
        originalSpecialItems = new HashMap<>(SpecialItemManager.SPECIAL_ITEMS);
        originalFabricateItems = FabricateItemManager.snapshot();
        SpecialItemManager.SPECIAL_ITEMS.clear();
        FabricateItemManager.clear();

        // Populate all 5 gem families (0..49), levels 1..10 each
        for (byte id = 0; id < 50; id++) {
            SpecialItem gem = new SpecialItem();
            gem.setId(id);
            gem.setName("Gem_" + id);
            gem.setDetail("+stat");
            gem.setGem(true);
            gem.setPriceSellXu(100);
            SpecialItemManager.SPECIAL_ITEMS.put(id, gem);
        }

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
        SpecialItemManager.SPECIAL_ITEMS.clear();
        SpecialItemManager.SPECIAL_ITEMS.putAll(originalSpecialItems);
        FabricateItemManager.restore(originalFabricateItems);
    }

    private User newUserWithGem(byte gemId, short quantity) {
        User user = new User(null, recordingSender);
        user.setUserId(1);
        user.setSpecialItemChest(new HashMap<>());
        user.setEquipmentChest(new HashMap<>());
        user.setMission(new int[18]);
        byte[] levels = new byte[18];
        Arrays.fill(levels, (byte) 1);
        user.setMissionLevel(levels);
        user.getSpecialItemChest().put(gemId, new SpecialItemChest(quantity, SpecialItemManager.getSpecialItemById(gemId)));
        user.resetDirtyState();
        return user;
    }

    private Session newSessionFor(User user) {
        Session session = new Session(1L, null, null, 16);
        session.setUser(user);
        return session;
    }

    private InventoryMessageHandler newHandler(AtomicInteger fixedRoll) {
        return new InventoryMessageHandler(recordingSender, null, null) {
            @Override
            protected int nextGemUpgradeRoll() {
                return fixedRoll.get();
            }
        };
    }

    private Message selectGemMessage(byte gemId, int quantity) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(bos);
        dos.writeByte(0); // action = 0 (select)
        dos.writeByte(1); // size = 1
        dos.writeInt(gemId);
        dos.writeByte(quantity);
        dos.flush();
        return new Message(Cmd.IMBUE, bos.toByteArray());
    }

    private Message confirmMessage() throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        DataOutputStream dos = new DataOutputStream(bos);
        dos.writeByte(1); // action = 1 (confirm)
        dos.flush();
        return new Message(Cmd.IMBUE, bos.toByteArray());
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
    void upgradingToGemLevel8CreditsMission9AcrossAllFiveGemFamilies() throws IOException {
        AtomicInteger roll = new AtomicInteger(0); // always succeeds (< 30%)
        byte[] lv7GemIds = {6, 16, 26, 36, 46};

        User user = newUserWithGem((byte) 6, (short) 5);
        for (byte id : lv7GemIds) {
            user.getSpecialItemChest().put(id, new SpecialItemChest((short) 5, SpecialItemManager.getSpecialItemById(id)));
        }
        Session session = newSessionFor(user);
        InventoryMessageHandler handler = newHandler(roll);

        for (int i = 0; i < lv7GemIds.length; i++) {
            byte srcId = lv7GemIds[i];
            handler.imbueGem(session, selectGemMessage(srcId, 5));
            handler.imbueGem(session, confirmMessage());
            assertEquals(i + 1, user.getMission()[9],
                    "Upgrading gem " + srcId + " -> " + (srcId + 1) + " must credit mission 9 (Lv 8 gem)");
            assertNotNull(user.getSpecialItemById((byte) (srcId + 1)));
        }
        assertEquals(0, user.getMission()[10]);
        assertEquals(0, user.getMission()[11]);
    }

    @Test
    void upgradingToGemLevel9And10CreditsMission10And11() throws IOException {
        AtomicInteger roll = new AtomicInteger(0); // always succeeds (< 20% / < 10%)
        User user = newUserWithGem((byte) 7, (short) 5);
        user.getSpecialItemChest().put((byte) 37, new SpecialItemChest((short) 5, SpecialItemManager.getSpecialItemById((byte) 37)));
        user.getSpecialItemChest().put((byte) 8, new SpecialItemChest((short) 5, SpecialItemManager.getSpecialItemById((byte) 8)));
        user.getSpecialItemChest().put((byte) 48, new SpecialItemChest((short) 5, SpecialItemManager.getSpecialItemById((byte) 48)));

        Session session = newSessionFor(user);
        InventoryMessageHandler handler = newHandler(roll);

        // Lv 8 -> Lv 9 (7 -> 8, 37 -> 38) -> mission 10
        handler.imbueGem(session, selectGemMessage((byte) 7, 5));
        handler.imbueGem(session, confirmMessage());
        handler.imbueGem(session, selectGemMessage((byte) 37, 5));
        handler.imbueGem(session, confirmMessage());
        assertEquals(2, user.getMission()[10], "Creating 2 Lv 9 gems must credit mission 10 twice");

        // Lv 9 -> Lv 10 (8 -> 9, 48 -> 49) -> mission 11
        handler.imbueGem(session, selectGemMessage((byte) 8, 5));
        handler.imbueGem(session, confirmMessage());
        handler.imbueGem(session, selectGemMessage((byte) 48, 5));
        handler.imbueGem(session, confirmMessage());
        assertEquals(2, user.getMission()[11], "Creating 2 Lv 10 gems must credit mission 11 twice");
        assertEquals(0, user.getMission()[9]);
    }

    @Test
    void upgradingBelowLevel8DoesNotCreditGemMissions() throws IOException {
        AtomicInteger roll = new AtomicInteger(0);
        User user = newUserWithGem((byte) 0, (short) 5);
        for (byte srcId = 0; srcId <= 5; srcId++) {
            user.getSpecialItemChest().put(srcId, new SpecialItemChest((short) 5, SpecialItemManager.getSpecialItemById(srcId)));
        }
        Session session = newSessionFor(user);
        InventoryMessageHandler handler = newHandler(roll);

        // 0->1 (Lv2), 1->2 (Lv3), ..., 5->6 (Lv7): none should credit mission 9/10/11
        for (byte srcId = 0; srcId <= 5; srcId++) {
            handler.imbueGem(session, selectGemMessage(srcId, 5));
            handler.imbueGem(session, confirmMessage());
        }
        assertEquals(0, user.getMission()[9]);
        assertEquals(0, user.getMission()[10]);
        assertEquals(0, user.getMission()[11]);
    }

    @Test
    void failedGemUpgradeDoesNotCreditAnyMission() throws IOException {
        AtomicInteger roll = new AtomicInteger(99); // always fails (>= successRate)
        User user = newUserWithGem((byte) 6, (short) 5);
        user.getSpecialItemChest().put((byte) 7, new SpecialItemChest((short) 5, SpecialItemManager.getSpecialItemById((byte) 7)));
        user.getSpecialItemChest().put((byte) 8, new SpecialItemChest((short) 5, SpecialItemManager.getSpecialItemById((byte) 8)));
        Session session = newSessionFor(user);
        InventoryMessageHandler handler = newHandler(roll);

        for (byte srcId : new byte[]{6, 7, 8}) {
            handler.imbueGem(session, selectGemMessage(srcId, 5));
            handler.imbueGem(session, confirmMessage());
            assertEquals(GameString.COMBINE_FAILURE, lastServerMessage());
            assertEquals(4, user.getSpecialItemById(srcId).getQuantity(),
                    "Failed upgrade must consume 1 gem");
        }
        assertEquals(0, user.getMission()[9]);
        assertEquals(0, user.getMission()[10]);
        assertEquals(0, user.getMission()[11]);
    }

    private void fillChestToMaxSlots(User user) {
        byte fillerId = 50;
        while (user.getSpecialItemChest().size() < GameConstants.MAX_SPECIAL_ITEM_SLOTS) {
            SpecialItem filler = new SpecialItem();
            filler.setId(fillerId);
            filler.setName("Filler_" + fillerId);
            filler.setDetail("");
            SpecialItemManager.SPECIAL_ITEMS.put(fillerId, filler);
            user.getSpecialItemChest().put(fillerId, new SpecialItemChest((short) 1, filler));
            fillerId++;
        }
    }

    @Test
    void upgradeIsRejectedWhenChestFullAndSourceStackNotConsumed() throws IOException {
        User user = newUserWithGem((byte) 6, (short) 6); // 6 viên: còn dư 1 sau khi trừ 5 → không giải phóng ô
        fillChestToMaxSlots(user);
        Session session = newSessionFor(user);
        InventoryMessageHandler handler = newHandler(new AtomicInteger(0));

        handler.imbueGem(session, selectGemMessage((byte) 6, 5));
        assertEquals(GameString.CHEST_NO_SPACE, lastServerMessage());
        handler.imbueGem(session, confirmMessage());

        assertEquals(6, user.getSpecialItemById((byte) 6).getQuantity(), "No gem must be consumed");
        assertNull(user.getSpecialItemById((byte) 7));
        assertTrue(user.getSpecialItemChest().size() <= GameConstants.MAX_SPECIAL_ITEM_SLOTS);
    }

    @Test
    void upgradeIsAllowedWhenChestFullButSourceStackFullyConsumed() throws IOException {
        User user = newUserWithGem((byte) 6, (short) 5); // đúng 5 viên: ô nguồn được giải phóng
        fillChestToMaxSlots(user);
        Session session = newSessionFor(user);
        InventoryMessageHandler handler = newHandler(new AtomicInteger(0));

        handler.imbueGem(session, selectGemMessage((byte) 6, 5));
        handler.imbueGem(session, confirmMessage());

        assertNull(user.getSpecialItemById((byte) 6));
        assertEquals(1, user.getSpecialItemById((byte) 7).getQuantity());
        assertEquals(GameConstants.MAX_SPECIAL_ITEM_SLOTS, user.getSpecialItemChest().size());
    }

    @Test
    void upgradeIsRejectedWhenTargetStackAtMaxQuantity() throws IOException {
        User user = newUserWithGem((byte) 6, (short) 5);
        user.getSpecialItemChest().put((byte) 7, new SpecialItemChest(
                GameConstants.MAX_QUANTITY, SpecialItemManager.getSpecialItemById((byte) 7)));
        Session session = newSessionFor(user);
        InventoryMessageHandler handler = newHandler(new AtomicInteger(0));

        handler.imbueGem(session, selectGemMessage((byte) 6, 5));
        assertEquals(GameString.CHEST_NO_SPACE, lastServerMessage());
        handler.imbueGem(session, confirmMessage());

        assertEquals(5, user.getSpecialItemById((byte) 6).getQuantity(), "No gem must be consumed");
    }

    @Test
    void upgradeIsRejectedAtConfirmIfChestFilledAfterSelection() throws IOException {
        User user = newUserWithGem((byte) 6, (short) 6);
        Session session = newSessionFor(user);
        InventoryMessageHandler handler = newHandler(new AtomicInteger(0));

        handler.imbueGem(session, selectGemMessage((byte) 6, 5));
        fillChestToMaxSlots(user); // rương bị lấp đầy giữa bước chọn và xác nhận
        handler.imbueGem(session, confirmMessage());

        assertEquals(GameString.CHEST_NO_SPACE, lastServerMessage());
        assertEquals(6, user.getSpecialItemById((byte) 6).getQuantity());
        assertNull(user.getSpecialItemById((byte) 7));
    }

    @Test
    void confirmWithoutPendingActionIsSafelyIgnored() throws IOException {
        User user = newUserWithGem((byte) 6, (short) 5);
        Session session = newSessionFor(user);
        InventoryMessageHandler handler = newHandler(new AtomicInteger(0));

        assertDoesNotThrow(() -> handler.imbueGem(session, confirmMessage()));
        assertTrue(sentMessages.isEmpty());
        assertEquals(0, user.getMission()[9]);
    }
}
