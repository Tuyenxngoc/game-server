package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.aim.TerrainCollider;
import com.tuyenngoc.gameserver.fight.bullet.*;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BattleItemBugFixesTest {

    @Test
    void itemTenLuaProducesFiveTrajectoriesMatchingClientAndScalesDamageOnce() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];
        blue.setDamagePercent(200);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        ItemTenLua parent = new ItemTenLua(bm, 200, blue, 50, 100, 10, -5, (byte) 3);
        bm.addBullet(parent);
        bm.updateBullets();

        // Client BM.java case 26/27 đọc nBull = 5: 1 viên mẹ [0] + 4 viên con [1..4]
        assertEquals(5, bm.getBullets().size(), "ItemTenLua must emit 5 trajectories matching client nBull=5");
        assertEquals(26, bm.getBullets().get(0).getBullId());
        for (int i = 1; i < 5; i++) {
            Bullet child = bm.getBullets().get(i);
            assertEquals(27, child.getBullId());
            assertEquals(400, child.getDamage(), "Child rocket damage must scale by damagePercent exactly once");
        }

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void itemSaoBangAndItemMuaDanDoNotDoubleScaleDamagePercent() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];
        blue.setDamagePercent(200);

        // Item 21 — Sao băng: 1 viên mẹ (23) + 7 viên con (24), sát thương nhân 1 lần (200 * 200% = 400)
        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        bm.addBullet(new ItemSaoBang(bm, 200, blue, 250, 195, 0, 5));
        bm.updateBullets();
        assertEquals(8, bm.getBullets().size());
        for (int i = 1; i < 8; i++) {
            assertEquals(24, bm.getBullets().get(i).getBullId());
            assertEquals(400, bm.getBullets().get(i).getDamage(),
                    "ItemSaoBang child damage must not be scaled by damagePercent twice");
        }

        // Item 22 — Mưa đạn: 1 viên mẹ (28) + 13 viên con (29), sát thương nhân 1 lần (200 * 200% = 400)
        bm.resetBullets();
        bm.addBullet(new ItemMuaDan(bm, 200, blue, 250, 190, 0, -4));
        bm.updateBullets();
        assertEquals(14, bm.getBullets().size());
        for (int i = 1; i < 14; i++) {
            assertEquals(29, bm.getBullets().get(i).getBullId());
            assertEquals(400, bm.getBullets().get(i).getDamage(),
                    "ItemMuaDan child damage must not be scaled by damagePercent twice");
        }

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void smokeBlindedPlayerStillBlocksBulletsWhileInvisiblePlayerDoesNot() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        red.setX((short) 200);
        red.setY((short) 160); // Đứng trên không để kiểm tra đạn có chạm người hay xuyên xuống đất y=200

        // 1. Dính Bom mù (Item 25): chỉ mù mắt, VẪN va chạm đạn và nhận sát thương bình thường
        red.setEyeSmokeCount((byte) 5);
        red.setInvisibleCount((byte) 0);
        assertTrue(red.isCollision((short) 200, (short) 148),
                "Smoke-blinded player must still collide with bullets");

        TerrainCollider bossCollider = fm.buildBossObstacleCollider(
                blue.getX(), blue.getY(), (short) 400, (short) 160, (short) 20, (short) 20);
        assertTrue(bossCollider.isBlocked(200, 148),
                "Boss obstacle collider must treat smoke-blinded player as solid");

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        Bullet b1 = new Bullet(bm, (byte) 0, 200, blue, 170, 148, 5, 0, 0, 0);
        bm.addBullet(b1);
        bm.updateBullets();
        assertTrue(red.getHp() < 1000, "Smoke-blinded player must take damage from direct bullet hit");

        // 2. Bật Vô hình (Item 34): đạn xuyên qua người, không va chạm và không cản đường ngắm
        red.setHp(1000);
        red.setEyeSmokeCount((byte) 0);
        red.setInvisibleCount((byte) 5);
        assertFalse(red.isCollision((short) 200, (short) 148),
                "Invisible player must not collide with bullets");

        TerrainCollider bossColliderInv = fm.buildBossObstacleCollider(
                blue.getX(), blue.getY(), (short) 400, (short) 160, (short) 20, (short) 20);
        assertFalse(bossColliderInv.isBlocked(200, 148),
                "Boss obstacle collider must ignore invisible player");

        bm.resetBullets();
        Bullet b2 = new Bullet(bm, (byte) 0, 200, blue, 200, 120, 0, 5, 0, 0);
        bm.addBullet(b2);
        bm.updateBullets();
        assertEquals(200, b2.getY(), "Bullet must pass through invisible player and hit ground at y=200");
        assertEquals(1000, red.getHp(), "Invisible player must take 0 damage");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void eyeSmokeAndFreezePacketsAreDeferredUntilTurnFlush() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        red.setX((short) 150);
        red.setY((short) 200);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        bm.addBullet(new ItemBomMu(bm, blue, 150, 195, 0, 5));
        bm.addBullet(new ItemDongBang(bm, blue, 150, 195, 0, 5));
        bm.updateBullets();

        assertEquals(5, red.getEyeSmokeCount());
        assertEquals(5, red.getFreezeCount());
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.EYE_SMOKE || m.getCommand() == Cmd.FREEZE),
                "EYE_SMOKE and FREEZE must not be sent before FIRE_ARMY finishes");

        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        Message eyeSmokeMsg = sent.stream()
                .filter(m -> m.getCommand() == Cmd.EYE_SMOKE)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected Cmd.EYE_SMOKE after turn flush"));
        DataInputStream disSmoke = readPayload(eyeSmokeMsg);
        assertEquals(0, disSmoke.readByte());
        assertEquals(1, disSmoke.readByte());

        Message freezeMsg = sent.stream()
                .filter(m -> m.getCommand() == Cmd.FREEZE)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected Cmd.FREEZE after turn flush"));
        DataInputStream disFreeze = readPayload(freezeMsg);
        assertEquals(0, disFreeze.readByte());
        assertEquals(1, disFreeze.readByte());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void doubleShootEnforcesExactlyTwoVolleysRegardlessOfClientNumShoot() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];
        blue.setDamagePercent(100);

        // Trường hợp 1: bật Bắn x2 (Item 2) nhưng client gian lận gửi numShoot = 127 -> phải ép về 2
        blue.setDoubleShoot(true);
        fm.createShoot(blue, (byte) 0, (short) 45, (byte) 10, (byte) 0, (byte) 127, false);
        assertFalse(blue.isDoubleShoot(), "isDoubleShoot must be consumed after shooting");

        Message fireMsg1 = sent.stream()
                .filter(m -> m.getCommand() == Cmd.FIRE_ARMY)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected FIRE_ARMY packet"));
        DataInputStream dis1 = readPayload(fireMsg1);
        dis1.readByte();  // typeShoot
        dis1.readByte();  // usePow
        dis1.readByte();  // player index
        dis1.readByte();  // bullId
        dis1.readShort(); // xS
        dis1.readShort(); // yS
        dis1.readShort(); // angle
        assertEquals(2, dis1.readByte(), "numShoot must be forced to 2 when doubleShoot is active");
        assertEquals(2, dis1.readByte(), "Gunner doubleShoot must emit exactly 2 bullets, not 127");

        // Trường hợp 2: bật Bắn x2 nhưng client gửi numShoot <= 0 -> vẫn phải ép về 2
        sent.clear();
        blue.setDoubleShoot(true);
        fm.createShoot(blue, (byte) 0, (short) 45, (byte) 10, (byte) 0, (byte) -5, false);

        Message fireMsg2 = sent.stream()
                .filter(m -> m.getCommand() == Cmd.FIRE_ARMY)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected FIRE_ARMY packet"));
        DataInputStream dis2 = readPayload(fireMsg2);
        dis2.readByte();  // typeShoot
        dis2.readByte();  // usePow
        dis2.readByte();  // player index
        dis2.readByte();  // bullId
        dis2.readShort(); // xS
        dis2.readShort(); // yS
        dis2.readShort(); // angle
        assertEquals(2, dis2.readByte(), "Negative numShoot with doubleShoot must be forced to 2");
        assertEquals(2, dis2.readByte(), "Gunner doubleShoot must emit exactly 2 bullets");

        // Trường hợp 3: không bật Bắn x2 nhưng client gửi numShoot = 127 -> phải ép về 1
        sent.clear();
        fm.createShoot(blue, (byte) 0, (short) 45, (byte) 10, (byte) 0, (byte) 127, false);

        Message fireMsg3 = sent.stream()
                .filter(m -> m.getCommand() == Cmd.FIRE_ARMY)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected FIRE_ARMY packet"));
        DataInputStream dis3 = readPayload(fireMsg3);
        dis3.readByte();  // typeShoot
        dis3.readByte();  // usePow
        dis3.readByte();  // player index
        dis3.readByte();  // bullId
        dis3.readShort(); // xS
        dis3.readShort(); // yS
        dis3.readShort(); // angle
        assertEquals(1, dis3.readByte(), "numShoot must be forced to 1 when doubleShoot is inactive");
        assertEquals(1, dis3.readByte(), "Normal Gunner shot must emit 1 bullet");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void doubleShootResetsOnNewTurnWhileDoubleSpeedPersists() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];

        blue.setDoubleShoot(true);
        blue.setDoubleSpeed(true);
        blue.resetValueInNewTurn();

        assertFalse(blue.isDoubleShoot(), "Bắn x2 (Item 2) must reset if unused before next turn");
        assertTrue(blue.isDoubleSpeed(), "Di chuyển x2 (Item 3) lasts until death and must persist across turns");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void flagBulletsDoNotSpawnChildrenWhenOutOfBounds() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];
        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());

        // Map rộng 500, cao 300 -> x = -150 hoặc y = 450 là ngoài biên (isOutOfBounds == true)
        bm.addBullet(new ItemBomB52(bm, 600, blue, -150, 100, -10, 0));
        bm.updateBullets();
        assertEquals(1, bm.getBullets().size(), "Out-of-bounds ItemBomB52 must not spawn B52Bullet");

        bm.resetBullets();
        bm.addBullet(new ItemLaser(bm, 500, blue, 650, 100, 10, 0));
        bm.updateBullets();
        assertEquals(1, bm.getBullets().size(), "Out-of-bounds ItemLaser must not spawn ItemLaserDelay");

        bm.resetBullets();
        bm.addBullet(new ItemSaoBang(bm, 200, blue, 250, 450, 0, 10));
        bm.updateBullets();
        assertEquals(1, bm.getBullets().size(), "Out-of-bounds ItemSaoBang must not spawn meteors");

        bm.resetBullets();
        bm.addBullet(new ItemTraiPha(bm, 200, blue, -150, 100, -10, 0));
        bm.updateBullets();
        assertEquals(1, bm.getBullets().size(), "Out-of-bounds ItemTraiPha must not spawn mortar children");

        bm.resetBullets();
        bm.addBullet(new ItemMuaDan(bm, 200, blue, -150, 100, 0, -5));
        bm.updateBullets();
        assertEquals(1, bm.getBullets().size(), "Out-of-bounds ItemMuaDan must not spawn rain children");

        // Kiểm tra lại trong biên map vẫn sinh đủ đạn con bình thường
        bm.resetBullets();
        bm.addBullet(new ItemBomB52(bm, 600, blue, 250, 195, 0, 5));
        bm.updateBullets();
        assertEquals(2, bm.getBullets().size(), "In-bounds ItemBomB52 must spawn B52Bullet");

        bm.resetBullets();
        bm.addBullet(new ItemLaser(bm, 500, blue, 250, 195, 0, 5));
        bm.updateBullets();
        assertEquals(2, bm.getBullets().size(), "In-bounds ItemLaser must spawn ItemLaserDelay");

        bm.resetBullets();
        bm.addBullet(new ItemTraiPha(bm, 200, blue, 250, 195, 0, 5));
        bm.updateBullets();
        assertEquals(7, bm.getBullets().size(), "In-bounds ItemTraiPha must spawn 6 mortar children");

        // B52Bullet nhắm vào điểm trống trên không (không còn đất/người) vẫn phải nổ và thoát, không lặp vô hạn
        bm.resetBullets();
        B52Bullet midAirB52 =
                new B52Bullet(bm, 600, blue, 110, -222, new Point(250, 100));
        bm.addBullet(midAirB52);
        bm.updateBullets();
        assertTrue(midAirB52.isCollected(), "B52Bullet targeting empty air must explode and terminate cleanly");
        assertEquals(250, midAirB52.getX());
        assertEquals(100, midAirB52.getY());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void invalidBulletIdIsRejectedWithoutEmptyFireArmyPacket() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];
        blue.setDoubleShoot(true);

        // Gunner (characterId=0) gửi sai bullId=49 (Magenta) -> phải bị chặn sớm, không đổi pha, không gửi FIRE_ARMY rỗng
        fm.handlePlayerShoot(blue.getUser().getUserId(), (byte) 49, blue.getX(), blue.getY(),
                (short) 45, (byte) 15, (byte) 0, (byte) 1);
        flushLoop(fm);

        assertEquals(FightPhase.PLAYER_ACTION, fm.getPhase(), "Invalid bullId must not transition phase to SHOT_IN_FLIGHT");
        assertTrue(blue.isDoubleShoot(), "Invalid bullId must not consume doubleShoot");
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.FIRE_ARMY),
                "Invalid bullId must not broadcast empty FIRE_ARMY");

        // Đang bật item B52 (usedItemId=8) nhưng gửi bullId=0 (đạn thường) -> bị từ chối
        blue.setUsedItemId((byte) 8);
        fm.handlePlayerShoot(blue.getUser().getUserId(), (byte) 0, blue.getX(), blue.getY(),
                (short) 45, (byte) 15, (byte) 0, (byte) 1);
        flushLoop(fm);
        assertEquals(FightPhase.PLAYER_ACTION, fm.getPhase());
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.FIRE_ARMY));

        // Gửi đúng bullId=4 của B52 -> chấp nhận và bắn bình thường
        blue.setDoubleShoot(false);
        fm.handlePlayerShoot(blue.getUser().getUserId(), (byte) 4, blue.getX(), blue.getY(),
                (short) 45, (byte) 15, (byte) 0, (byte) 1);
        flushLoop(fm);
        assertEquals(FightPhase.SHOT_IN_FLIGHT, fm.getPhase());
        assertTrue(sent.stream().anyMatch(m -> m.getCommand() == Cmd.FIRE_ARMY),
                "Valid item bullId=4 must broadcast FIRE_ARMY");

        // Gọi trực tiếp createShoot với bullId không hợp lệ -> không broadcast FIRE_ARMY rỗng
        sent.clear();
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        fm.createShoot(blue, (byte) 99, (short) 45, (byte) 15, (byte) 0, (byte) 1, false);
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.FIRE_ARMY),
                "createShoot with 0 bullets must never broadcast empty FIRE_ARMY");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void nonTurnPlayerLeavingDoesNotBroadcastRedundantNextTurn() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);

        // Tạo trận 2v2: blue0 (đang giữ lượt), red1, blue2, red3
        Player blue2 = new Player(fm, 2, 140, 200, 1000, 1000, (short) 0, (byte) 0, true);
        blue2.setUser(createUser(3));
        blue2.setClanItems(new boolean[20]);

        Player red3 = new Player(fm, 3, 340, 200, 1000, 1000, (short) 0, (byte) 0, false);
        red3.setUser(createUser(4));
        red3.setClanItems(new boolean[20]);

        fm.getPlayers()[2] = blue2;
        fm.getPlayers()[3] = red3;

        // blue2 không phải người đang giữ lượt (đang là lượt của blue0) thoát giữa trận
        fm.leaveGame(blue2.getUser().getUserId());
        flushLoop(fm);

        assertTrue(blue2.isDead(), "Leaving player must be marked dead");
        assertTrue(sent.stream().anyMatch(m -> m.getCommand() == Cmd.CHAT_TO_BOARD),
                "Leaving player should still broadcast escaped-game chat");
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.NEXT_TURN),
                "Non-turn player leaving must not send redundant NEXT_TURN that resets active player's timer");
        assertEquals(FightPhase.PLAYER_ACTION, fm.getPhase());
        assertEquals(0, fm.getPlayerTurn().getIndex());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void extraBagSlotContainingItemZeroHpDeductsBagItem() {
        User u = createUser(1);
        byte[] fightItems = u.getFightItems();
        fightItems[12] = 3; // Túi 1 (slot 4)
        fightItems[13] = 3; // Túi 2 (slot 5)
        fightItems[14] = 3; // Túi 3 (slot 6)
        fightItems[15] = 3; // Túi 4 (slot 7)

        // Slot 4 chứa Item 0 (HP), slot 5 trống (-1), slot 6 chứa Item 29, slot 7 trống (-1)
        byte[] matchSlots = new byte[]{0, 1, 2, 3, 0, -1, 29, -1};
        FightManager.deductUsedBagItems(u, matchSlots);

        assertEquals(2, u.getFightItems()[12], "Bag 1 (id 12) must be deducted when slot 4 holds Item 0 (HP)");
        assertEquals(3, u.getFightItems()[13], "Bag 2 (id 13) must not be deducted when slot 5 is empty");
        assertEquals(2, u.getFightItems()[14], "Bag 3 (id 14) must be deducted when slot 6 holds an item");
        assertEquals(3, u.getFightItems()[15], "Bag 4 (id 15) must not be deducted when slot 7 is empty");
    }

    private static FightManager createFight(List<Message> captured) throws Exception {
        MessageSender noopSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
                captured.add(ms);
            }
        };
        FightManager fm = new FightManager(null, null, noopSender) {
            @Override
            void broadcastToTeam(Message ms) {
                captured.add(ms);
            }
        };

        FightMapManager map = fm.getFightMapManager();
        map.getMapTiles().clear();
        map.getHoles().clear();
        setField(map, "width", (short) 500);
        setField(map, "height", (short) 300);
        int[] pixels = new int[500 * 50];
        Arrays.fill(pixels, 0xff808080);
        map.addNewTiles(new MapTile(1, (short) 0, (short) 200, new ImageData(500, 50, pixels), true));

        Player blue = new Player(fm, 0, 100, 200, 1000, 1000, (short) 0, (byte) 0, true);
        blue.setUser(createUser(1));
        blue.setClanItems(new boolean[20]);

        Player red = new Player(fm, 1, 300, 200, 1000, 1000, (short) 0, (byte) 0, false);
        red.setUser(createUser(2));
        red.setClanItems(new boolean[20]);

        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;
        setField(fm, "totalPlayers", 8);
        setField(fm, "playerTurn", 0);
        setField(fm, "bossTurn", 7);
        setField(fm, "isBossTurn", false);
        setField(fm, "turnCount", 2);
        setField(fm, "startTime", System.currentTimeMillis());
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 0, (byte) 1, 0, (byte) 2, false,
                new User[8], new byte[8][8]);
        setField(fm, "currentMatch", snapshot);
        return fm;
    }

    private static User createUser(int id) {
        MessageSender noop = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
            }
        };
        User u = new User(null, noop);
        u.setUserId(id);
        u.setUsername("user" + id);
        u.setActiveCharacterId((byte) 0);
        u.setLevels(new int[10]);
        u.setXps(new int[10]);
        u.setPoints(new int[10]);
        u.setAddedPoints(new short[10][5]);
        u.setFightItems(new byte[36]);
        u.setMission(new int[20]);
        return u;
    }

    private static DataInputStream readPayload(Message msg) {
        return new DataInputStream(new ByteArrayInputStream(msg.getData()));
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

    private static void flushLoop(FightManager fm) throws Exception {
        Field f = FightManager.class.getDeclaredField("fightLoop");
        f.setAccessible(true);
        ScheduledExecutorService loop = (ScheduledExecutorService) f.get(fm);
        CountDownLatch latch = new CountDownLatch(1);
        loop.submit(latch::countDown);
        assertTrue(latch.await(5, TimeUnit.SECONDS), "fightLoop did not finish in time");
    }
}
