package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.entity.Equipment;
import com.tuyenngoc.gameserver.entity.SpecialItem;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.GiftBox;
import com.tuyenngoc.gameserver.fight.boss.GiftBoxFalling;
import com.tuyenngoc.gameserver.fight.bot.BotBrain;
import com.tuyenngoc.gameserver.fight.bot.BotFactory;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.EquipmentManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class GiftBoxInMatchTest {

    @Test
    void giftBoxesSpawnOnlyInPvpRespectingTurnCooldownActiveAndMaxLimits() throws Exception {
        List<Message> sent = new ArrayList<>();
        AtomicBoolean forceFalling = new AtomicBoolean(true);

        FightManager pvp = createDeterministicFightManager(sent, forceFalling, false);
        setupMap(pvp, 600, 400, 0, 260, 600, 80);
        setupTwoPlayers(pvp, false);

        // Trước lượt 3: không spawn
        setField(pvp, "turnCount", 2);
        pvp.maybeSpawnGiftBox();
        assertEquals(8, pvp.getTotalPlayers());
        assertEquals(0, getPendingBossCount(pvp));

        // Lượt 3: spawn GiftBoxFalling (ID 23) trên mặt đất
        setField(pvp, "turnCount", 3);
        pvp.maybeSpawnGiftBox();
        assertEquals(1, getPendingBossCount(pvp));
        flushPendingViaAdvance(pvp, 3);
        assertEquals(9, pvp.getTotalPlayers());
        assertInstanceOf(GiftBoxFalling.class, pvp.getPlayers()[8]);
        GiftBoxFalling falling = (GiftBoxFalling) pvp.getPlayers()[8];
        assertTrue(pvp.getFightMapManager().isCollision(falling.getX(), falling.getY()),
                "GiftBoxFalling must spawn on solid ground");
        assertFalse(falling.isDead());

        // Đang có 1 hộp sống trên map -> dù qua cooldown cũng không spawn thêm
        setField(pvp, "turnCount", 8);
        pvp.maybeSpawnGiftBox();
        assertEquals(0, getPendingBossCount(pvp));

        // Bắn vỡ hộp 1 ở lượt 4 -> cooldown chưa đủ (4 - 3 < 3) nên lượt 5 chưa được spawn
        falling.die();
        setField(pvp, "turnCount", 5);
        pvp.maybeSpawnGiftBox();
        assertEquals(0, getPendingBossCount(pvp));

        // Đủ cooldown ở lượt 6 -> spawn hộp 2 là GiftBox (ID 24) bay trên không
        forceFalling.set(false);
        setField(pvp, "turnCount", 6);
        pvp.maybeSpawnGiftBox();
        assertEquals(1, getPendingBossCount(pvp));
        flushPendingViaAdvance(pvp, 6);
        assertEquals(10, pvp.getTotalPlayers());
        assertInstanceOf(GiftBox.class, pvp.getPlayers()[9]);
        GiftBox flying = (GiftBox) pvp.getPlayers()[9];
        assertTrue(flying.isFlying());

        // Đã đạt MAX_GIFT_BOXES_PER_MATCH (2) -> dù phá vỡ hộp 2 và qua cooldown cũng không spawn nữa
        flying.die();
        setField(pvp, "turnCount", 12);
        pvp.maybeSpawnGiftBox();
        assertEquals(0, getPendingBossCount(pvp));

        // Phòng Boss: không bao giờ spawn
        FightManager bossRoom = createDeterministicFightManager(new ArrayList<>(), forceFalling, true);
        setupMap(bossRoom, 600, 400, 0, 260, 600, 80);
        setupTwoPlayers(bossRoom, false);
        setField(bossRoom, "turnCount", 5);
        bossRoom.maybeSpawnGiftBox();
        assertEquals(0, getPendingBossCount(bossRoom));
    }

    @Test
    void giftBoxesSpawnInPvpWithBotAndBotIgnoresThem() throws Exception {
        List<Message> sent = new ArrayList<>();
        AtomicBoolean forceFalling = new AtomicBoolean(false);

        FightManager pvpWithBot = createDeterministicFightManager(sent, forceFalling, false);
        setupMap(pvpWithBot, 600, 400, 0, 260, 600, 80);
        setupTwoPlayers(pvpWithBot, true);

        setField(pvpWithBot, "turnCount", 3);
        pvpWithBot.maybeSpawnGiftBox();
        assertEquals(1, getPendingBossCount(pvpWithBot), "PvP with Bot must allow spawning GiftBox");

        // Đặt cả GiftBox và GiftBoxFalling lên map -> bot không được nhắm vào chúng
        GiftBox flying = new GiftBox(pvpWithBot, (short) 250, (short) 150);
        GiftBoxFalling falling = new GiftBoxFalling(pvpWithBot, (short) 280, (short) 260);
        pvpWithBot.getPlayers()[8] = flying;
        pvpWithBot.getPlayers()[9] = falling;
        setField(pvpWithBot, "totalPlayers", 10);

        Player humanBlue = pvpWithBot.getPlayers()[0];
        Player botRed = pvpWithBot.getPlayers()[1];

        // Bot phe Xanh cũng phải bỏ qua GiftBox (dù GiftBox có isTeamBlue = false)
        User blueBotUser = BotFactory.createBot(10, 0);
        Player blueBot = new Player(pvpWithBot, 2, 120, 260, 1000, 1000, (short) 0, (byte) 0, true);
        blueBot.setUser(blueBotUser);
        pvpWithBot.getPlayers()[2] = blueBot;

        // Xác nhận bot không nhắm vào hộp quà bằng cách cho bắn hoặc kiểm tra trực tiếp
        flying.die();
        flying.onKilledBy(botRed);
        assertTrue(botRed.getRewards() == null || botRed.getRewards().isEmpty(),
                "Bot must never receive GiftBox rewards");

        falling.die();
        falling.onKilledBy(blueBot);
        assertTrue(blueBot.getRewards() == null || blueBot.getRewards().isEmpty(),
                "Bot must never receive GiftBoxFalling rewards");

        // Khi tất cả đối thủ thật/bot phe địch đã chết, bot không có mục tiêu hợp lệ nên sẽ bỏ lượt (không bắn hộp quà sống)
        GiftBox aliveBox = new GiftBox(pvpWithBot, (short) 260, (short) 160);
        pvpWithBot.getPlayers()[10] = aliveBox;
        setField(pvpWithBot, "totalPlayers", 11);
        humanBlue.die();
        blueBot.die();
        setField(pvpWithBot, "playerTurn", 1);
        setField(pvpWithBot, "isBossTurn", false);
        AtomicBoolean skipped = new AtomicBoolean(false);
        IFightManager stub = new FightManager(null, null, null) {
            @Override
            public Player[] getPlayers() {
                return pvpWithBot.getPlayers();
            }

            @Override
            public int getTotalPlayers() {
                return pvpWithBot.getTotalPlayers();
            }

            @Override
            public Player getPlayerTurn() {
                return botRed;
            }

            @Override
            public FightMapManager getFightMapManager() {
                return pvpWithBot.getFightMapManager();
            }

            @Override
            public void doNextTurn() {
                skipped.set(true);
            }

            @Override
            public void createShoot(Player player, byte bullId, short angle, byte force, byte force2, byte numShoot) {
                fail("Bot must not shoot GiftBox when no real enemy is alive");
            }
        };
        BotBrain.takeTurn(stub, botRed, false);
        assertTrue(skipped.get(), "Bot should skip turn instead of shooting GiftBox");
    }

    @Test
    void deadGiftBoxesStopBlockingBullets() throws Exception {
        FightManager fm = createDeterministicFightManager(new ArrayList<>(), new AtomicBoolean(false), false);
        setupMap(fm, 600, 400, 0, 350, 600, 50);
        setupTwoPlayers(fm, false);

        GiftBox flying = new GiftBox(fm, (short) 250, (short) 150);
        GiftBoxFalling falling = new GiftBoxFalling(fm, (short) 320, (short) 350);
        fm.getPlayers()[8] = flying;
        fm.getPlayers()[9] = falling;
        setField(fm, "totalPlayers", 10);

        assertTrue(flying.shouldCollide());
        assertTrue(falling.shouldCollide());

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        Bullet bullet = new Bullet(bm, (byte) 0, 100, fm.getPlayers()[0], 200, 140, 10, 0, 0, 0);

        // Khi còn sống -> đạn va chạm với hộp quà
        short[] hitAlive = bm.getCollisionPoint(bullet, (short) 200, (short) 140, (short) 280, (short) 140, false, false);
        assertNotNull(hitAlive);
        assertEquals(1, hitAlive[2]);

        // Khi đã vỡ -> shouldCollide() = false, đạn bay xuyên qua không bị chặn
        flying.die();
        falling.die();
        assertFalse(flying.shouldCollide());
        assertFalse(falling.shouldCollide());
        short[] hitDead = bm.getCollisionPoint(bullet, (short) 200, (short) 140, (short) 280, (short) 140, false, false);
        assertNull(hitDead, "Dead GiftBox must not block subsequent shots");
    }

    @Test
    void bothGiftBoxesGenerateSafeRewardsWithValidXpByteRange() {
        FightManager fm = new FightManager(null, null, null);
        GiftBox flying = new GiftBox(fm, (short) 200, (short) 120);
        GiftBoxFalling falling = new GiftBoxFalling(fm, (short) 240, (short) 260);

        for (int i = 0; i < 300; i++) {
            Reward r1 = flying.getRandomReward();
            Reward r2 = falling.getRandomReward();
            assertNotNull(r1);
            assertNotNull(r2);
            for (Reward r : List.of(r1, r2)) {
                assertTrue(r.getType() >= 0 && r.getType() <= 4);
                if (r.getType() == 0) {
                    assertTrue(r.getXu() >= 500 && r.getXu() <= 5000);
                } else if (r.getType() == 1) {
                    assertTrue(r.getItemIndex() >= 2, "Must not grant free items 0 or 1");
                    assertTrue(r.getQuantity() >= 1 && r.getQuantity() <= 3);
                } else if (r.getType() == 3) {
                    assertTrue(r.getXp() > 0 && r.getXp() <= Byte.MAX_VALUE,
                            "XP must fit in signed byte (<=127) for client readByte()");
                }
            }
        }
    }

    @Test
    void processPlayerRewardsGrantsAllTypesAndMatchesClientProtocolOnce() throws Exception {
        List<Message> broadcasts = new ArrayList<>();
        FightManager fm = new FightManager(null, null, null) {
            @Override
            void broadcastToTeam(Message ms) {
                broadcasts.add(ms);
            }
        };
        setupTwoPlayers(fm, false);
        Player blue = fm.getPlayers()[0];
        User user = blue.getUser();
        user.setUsername("tester");
        user.setXu(1000);
        user.setXps(new int[10]);
        user.setLevels(new int[10]);
        user.setPoints(new int[10]);
        user.setActiveCharacterId((byte) 0);
        user.setEquipmentChest(new HashMap<>());
        user.setSpecialItemChest(new HashMap<>());

        // Chuẩn bị dữ liệu SpecialItem & Equipment tạm trong manager
        SpecialItem testGem = new SpecialItem();
        testGem.setId((byte) 10);
        testGem.setName("Ngoc test");
        testGem.setDetail("Mo ta");
        SpecialItemManager.addSpecialItem(testGem);

        Equipment testEquip = new Equipment();
        testEquip.setEquipmentId((short) 999);
        testEquip.setCharacterId((byte) 0);
        testEquip.setEquipType((byte) 0);
        testEquip.setEquipIndex((short) 5);
        testEquip.setName("Mu test");
        testEquip.setPriceXu(10_000);
        testEquip.setOnSale(true);
        testEquip.setDisguise(false);
        testEquip.setAddPoints(new byte[]{1, 0, 0, 0, 0});
        testEquip.setAddPercents(new byte[]{0, 0, 0, 0, 0});
        testEquip.setExpirationDays((byte) 30);
        EquipmentManager.addEquipment(testEquip);

        try {
            Reward xuReward = new Reward();
            xuReward.coins((short) 2000);

            Reward itemReward = new Reward();
            itemReward.items((byte) 4, (byte) 2);

            Reward equipReward = new Reward();
            assertTrue(equipReward.equip());

            Reward xpReward = new Reward();
            xpReward.xp((short) 120);

            Reward specialReward = new Reward();
            assertTrue(specialReward.specialItems((byte) 10, (byte) 2));

            blue.setRewards(new ArrayList<>(List.of(xuReward, itemReward, equipReward, xpReward, specialReward)));

            int fightItemBefore = user.getFightItems()[4];
            fm.processPlayerRewards();

            // Kiểm tra đã cộng thật vào User
            assertEquals(3000, user.getXu());
            assertEquals(fightItemBefore + 2, user.getFightItems()[4]);
            assertEquals(1, user.getEquipmentChest().size());
            assertEquals(120, user.getCurrentXp());
            assertNotNull(user.getSpecialItemById((byte) 10));
            assertEquals(2, user.getSpecialItemById((byte) 10).getQuantity());

            // Kiểm tra gói Cmd.GIFT gửi ra khớp từng byte với MessageHandler case 119 của client
            List<Message> giftMessages = broadcasts.stream()
                    .filter(m -> m.getCommand() == Cmd.GIFT)
                    .toList();
            assertEquals(5, giftMessages.size());

            // 0: xu
            DataInputStream d0 = readPayload(giftMessages.get(0));
            assertEquals(0, d0.readByte());
            assertEquals(0, d0.readByte());
            assertEquals(0, d0.readByte());
            assertEquals(2000, d0.readUnsignedShort());

            // 1: item fight
            DataInputStream d1 = readPayload(giftMessages.get(1));
            assertEquals(0, d1.readByte());
            assertEquals(0, d1.readByte());
            assertEquals(1, d1.readByte());
            assertEquals(4, d1.readByte());
            assertEquals(2, d1.readByte());

            // 2: equip
            DataInputStream d2 = readPayload(giftMessages.get(2));
            assertEquals(0, d2.readByte());
            assertEquals(0, d2.readByte());
            assertEquals(2, d2.readByte());
            assertEquals(testEquip.getCharacterId(), d2.readByte());
            assertEquals(testEquip.getEquipType(), d2.readByte());
            assertEquals(testEquip.getEquipIndex(), d2.readShort());
            assertEquals(testEquip.getName(), d2.readUTF());

            // 3: xp (signed byte dương!)
            DataInputStream d3 = readPayload(giftMessages.get(3));
            assertEquals(0, d3.readByte());
            assertEquals(0, d3.readByte());
            assertEquals(3, d3.readByte());
            assertEquals((byte) 120, d3.readByte());

            // 4: special item notification
            DataInputStream d4 = readPayload(giftMessages.get(4));
            assertEquals(0, d4.readByte());
            assertEquals(0, d4.readByte());
            assertEquals(4, d4.readByte());
            assertEquals("2x Ngoc test (tester)", d4.readUTF());

            // Gọi lại lần 2 không được phát trùng
            broadcasts.clear();
            fm.processPlayerRewards();
            assertTrue(broadcasts.isEmpty());
        } finally {
            SpecialItemManager.SPECIAL_ITEMS.remove((byte) 10);
            EquipmentManager.EQUIPMENTS.remove((short) 999);
            EquipmentManager.SALE_INDEX_TO_ID.remove(Short.valueOf((short) 999));
        }
    }

    @Test
    void killingGiftBoxAndLastEnemyInSameTurnStillFlushesRewardBeforeMatchEnds() throws Exception {
        List<Message> broadcasts = new ArrayList<>();
        MessageSender noopSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message message) {
            }

            @Override
            public void sendMoneyErrorMessage(User user, String message) {
            }
        };
        FightManager fm = new FightManager(null, null, noopSender) {
            @Override
            void broadcastToTeam(Message ms) {
                broadcasts.add(ms);
            }

            @Override
            boolean rollGiftBoxSpawnChance() {
                return false;
            }
        };
        setupMap(fm, 500, 300, 0, 200, 500, 50);
        setupTwoPlayers(fm, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        blue.getUser().setUsername("winner");
        blue.getUser().setXu(500);
        blue.getUser().setEquipmentChest(new HashMap<>());
        blue.getUser().setSpecialItemChest(new HashMap<>());

        GiftBoxFalling box = new GiftBoxFalling(fm, (short) 220, (short) 200);
        fm.getPlayers()[8] = box;
        setField(fm, "totalPlayers", 9);

        // Phát bắn cuối cùng vừa vỡ hộp quà vừa hạ gục Red
        box.die();
        box.onKilledBy(blue);
        assertEquals(1, blue.getRewards().size());
        red.die();

        // advanceTurn() qua doNextTurn(): phải flush reward trước khi fightComplete() kết thúc trận
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertEquals(FightPhase.SETTLING, fm.getPhase());
        assertTrue(blue.getRewards().isEmpty(), "Pending rewards must be drained before match completes");
        long giftPackets = broadcasts.stream().filter(m -> m.getCommand() == Cmd.GIFT).count();
        assertEquals(1, giftPackets, "Cmd.GIFT must be broadcast even on the winning turn");
    }

    // --- Helpers ---

    private static FightManager createDeterministicFightManager(
            List<Message> sent, AtomicBoolean forceFalling, boolean bossRoom) throws Exception {
        FightManager fm = new FightManager(null, null, null) {
            @Override
            void broadcastToTeam(Message ms) {
                sent.add(ms);
            }

            @Override
            boolean rollGiftBoxSpawnChance() {
                return true;
            }

            @Override
            boolean pickFallingGiftBoxType() {
                return forceFalling.get();
            }
        };
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) (bossRoom ? 5 : 0), (byte) (bossRoom ? 30 : 1), 0, (byte) 2, false,
                new User[8], new byte[8][8]);
        setField(fm, "currentMatch", snapshot);
        return fm;
    }

    private static void setupTwoPlayers(FightManager fm, boolean redIsBot) throws Exception {
        User blueUser = new User(null, null);
        blueUser.setUserId(1);
        blueUser.setUsername("blue");
        blueUser.setFightItems(new byte[36]);
        blueUser.setXps(new int[10]);
        blueUser.setLevels(new int[10]);
        blueUser.setPoints(new int[10]);

        User redUser = redIsBot ? BotFactory.createBot(10, 0) : new User(null, null);
        if (!redIsBot) {
            redUser.setUserId(2);
            redUser.setUsername("red");
            redUser.setFightItems(new byte[36]);
            redUser.setXps(new int[10]);
            redUser.setLevels(new int[10]);
            redUser.setPoints(new int[10]);
        }

        Player blue = new Player(fm, 0, 100, 200, 1000, 1000, (short) 0, (byte) 0, true);
        blue.setUser(blueUser);
        blue.setClanItems(new boolean[20]);

        Player red = new Player(fm, 1, 400, 200, 1000, 1000, (short) 0, (byte) 0, false);
        red.setUser(redUser);
        red.setClanItems(new boolean[20]);

        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;
        setField(fm, "totalPlayers", 8);
        setField(fm, "playerTurn", 0);
        setField(fm, "isBossTurn", false);
        setField(fm, "turnCount", 2);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
    }

    private static void flushPendingViaAdvance(FightManager fm, int expectedTurn) throws Exception {
        @SuppressWarnings("unchecked")
        List<Boss> pending = (List<Boss>) getField(fm, "pendingBosses");
        java.lang.reflect.Method spawnMethod = FightManager.class.getDeclaredMethod("spawnBosses", List.class);
        spawnMethod.setAccessible(true);
        spawnMethod.invoke(fm, pending);
        pending.clear();
        assertEquals(expectedTurn, getField(fm, "lastGiftBoxSpawnTurn"));
    }

    private static int getPendingBossCount(FightManager fm) throws Exception {
        @SuppressWarnings("unchecked")
        List<Boss> pending = (List<Boss>) getField(fm, "pendingBosses");
        return pending.size();
    }

    private static void setupMap(FightManager fm, int width, int height,
                                 int tileX, int tileY, int tileW, int tileH) throws Exception {
        FightMapManager map = fm.getFightMapManager();
        map.getMapTiles().clear();
        map.getHoles().clear();
        setField(map, "width", (short) width);
        setField(map, "height", (short) height);

        int[] pixels = new int[tileW * tileH];
        Arrays.fill(pixels, 0xff808080);
        ImageData imageData = new ImageData(tileW, tileH, pixels);
        map.addNewTiles(new MapTile(1, (short) tileX, (short) tileY, imageData, true));
    }

    private static DataInputStream readPayload(Message msg) {
        return new DataInputStream(new ByteArrayInputStream(msg.getData()));
    }

    private static Object getField(Object target, String fieldName) throws Exception {
        Field f = FightManager.class.getDeclaredField(fieldName);
        f.setAccessible(true);
        return f.get(target);
    }

    private static void setField(Object target, String fieldName, Object value) throws Exception {
        Class<?> cls = target.getClass();
        while (cls != null) {
            try {
                Field f = cls.getDeclaredField(fieldName);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException e) {
                cls = cls.getSuperclass();
            }
        }
        throw new NoSuchFieldException(fieldName);
    }
}
