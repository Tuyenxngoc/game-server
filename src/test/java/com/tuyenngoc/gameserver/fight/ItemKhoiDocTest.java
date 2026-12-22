package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.entity.FightItem;
import com.tuyenngoc.gameserver.entity.SpecialItem;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.Balloon;
import com.tuyenngoc.gameserver.fight.boss.BigBoom;
import com.tuyenngoc.gameserver.fight.bullet.ItemKhoiDoc;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.FightItemManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ItemKhoiDocTest {

    private List<FightItem> originalFightItems;
    private HashMap<Byte, SpecialItem> originalSpecialItems;

    @BeforeEach
    void setUp() {
        originalFightItems = new ArrayList<>(FightItemManager.FIGHT_ITEMS);
        originalSpecialItems = new HashMap<>(SpecialItemManager.SPECIAL_ITEMS);
        if (FightItemManager.FIGHT_ITEMS.size() < 5) {
            FightItemManager.FIGHT_ITEMS.clear();
            for (byte i = 0; i < 10; i++) {
                FightItem item = new FightItem();
                item.setName("Item" + i);
                FightItemManager.FIGHT_ITEMS.add(item);
            }
        }
        for (byte id = 62; id <= 68; id++) {
            SpecialItemManager.SPECIAL_ITEMS.computeIfAbsent(id, k -> {
                SpecialItem item = new SpecialItem();
                item.setId(k);
                item.setName("Mat" + k);
                item.setDetail("Material");
                return item;
            });
        }
    }

    @AfterEach
    void tearDown() {
        FightItemManager.FIGHT_ITEMS.clear();
        FightItemManager.FIGHT_ITEMS.addAll(originalFightItems);
        SpecialItemManager.SPECIAL_ITEMS.clear();
        SpecialItemManager.SPECIAL_ITEMS.putAll(originalSpecialItems);
    }

    @Test
    void poisonBombInflictsPoisonSendsCmd108AndTicksDamageEveryTurn() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        red.setX((short) 150);
        red.setY((short) 200);

        // Blue bắn Item 29 (Khói độc, bullId=55) trúng Red
        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        blue.setUsedItemId((byte) 29);
        bm.addShoot(blue, (byte) 55, (short) 0, (byte) 10, (byte) 0, (byte) 1);
        bm.resetBullets();
        bm.addBullet(new ItemKhoiDoc(bm, 150, blue, 150, 195, 0, 5));
        bm.updateBullets();

        assertTrue(red.isPoisoned());
        assertSame(blue, red.getPoisonSource());
        assertTrue(red.isUpdatePoison(), "Poison update must be deferred until shot settles");
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.POISON),
                "Cmd.POISON must not be sent before FIRE_ARMY finishes");
        int hpAfterImpact = red.getHp();
        assertTrue(hpAfterImpact < 1000, "Impact damage must be applied");

        // Chuyển sang lượt của Red -> flush impact HP + Cmd.POISON (108), sau đó trừ 150 HP độc đầu lượt và gửi UPDATE_HP mới
        sent.clear();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertSame(red, fm.getPlayerTurn());
        assertFalse(red.isUpdatePoison());
        assertEquals(hpAfterImpact - FightManager.POISON_DAMAGE_PER_TURN, red.getHp());

        // Kiểm tra gói Cmd.POISON (108) khớp client MessageHandler case 108
        List<Message> poisonMsgs = sent.stream()
                .filter(m -> m.getCommand() == Cmd.POISON)
                .toList();
        assertEquals(1, poisonMsgs.size(), "Expected exactly one Cmd.POISON (108)");
        assertEquals(1, readPayload(poisonMsgs.get(0)).readByte());

        // Kiểm tra thứ tự gói UPDATE_HP: lần 1 là sát thương nổ (850), lần 2 là sát thương độc đầu lượt (700)
        List<Message> hpMsgs = sent.stream()
                .filter(m -> m.getCommand() == Cmd.UPDATE_HP)
                .toList();
        assertEquals(2, hpMsgs.size(), "Expected impact UPDATE_HP followed by poison tick UPDATE_HP");
        DataInputStream disImpact = readPayload(hpMsgs.get(0));
        assertEquals(1, disImpact.readByte());
        assertEquals(hpAfterImpact, disImpact.readShort());
        DataInputStream disPoison = readPayload(hpMsgs.get(1));
        assertEquals(1, disPoison.readByte());
        assertEquals(red.getHp(), disPoison.readShort());

        // Bắn thêm Khói độc vào mục tiêu đã trúng độc -> không gửi lặp Cmd.POISON
        sent.clear();
        bm.resetBullets();
        bm.addBullet(new ItemKhoiDoc(bm, 150, blue, 150, 195, 0, 5));
        bm.updateBullets();
        assertFalse(red.isUpdatePoison(), "Already poisoned target must not re-queue Cmd.POISON");

        // Sang lượt Blue -> Blue không bị độc nên không mất máu
        int blueHp = blue.getHp();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        assertSame(blue, fm.getPlayerTurn());
        assertEquals(blueHp, blue.getHp());
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.POISON));

        // Sang lượt Red lần 2 -> tiếp tục mất thêm 150 HP độc
        int redHpBeforeSecondTick = red.getHp();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        assertSame(red, fm.getPlayerTurn());
        assertEquals(redHpBeforeSecondTick - FightManager.POISON_DAMAGE_PER_TURN, red.getHp());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void poisonKillIn1v1CreditsPoisonerAndSettlesMatchImmediately() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        red.setCharacterId((byte) 7); // Tarzan -> mission 6
        red.setHp(100); // Ít hơn 150 -> chết ngay khi vào lượt
        red.setXpExist(12);
        red.setPoisoned(true);
        red.setPoisonSource(blue);
        blue.getUser().setCup(1000);
        red.getUser().setCup(1000);
        blue.getUser().setMission(new int[20]);
        blue.getUser().setMissionLevel(new byte[20]);

        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertTrue(red.isDead(), "Poison tick must kill low-HP player");
        assertEquals(0, red.getHp());
        assertEquals(FightPhase.SETTLING, fm.getPhase(), "Match must settle immediately when last enemy dies to poison");
        assertEquals(12, blue.getAllXpUp(), "Poisoner must receive kill XP");
        assertEquals(30, blue.getAllCupUp(), "Poisoner must receive kill Cup");
        assertEquals(-30, red.getAllCupUp(), "Victim must lose Cup");
        assertEquals(1, blue.getUser().getMission()[6], "Poisoner must receive Tarzan kill mission credit (type 6)");
        assertEquals(100, blue.getUser().getMission()[1], "Poisoner must receive actual poison HP damage credit (type 1)");
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.NEXT_TURN),
                "Must not send NEXT_TURN to a dead player when match settles");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void poisonKillIn2v2SkipsDeadPlayerAndAdvancesToNextAlivePlayer() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, false);
        Player blue = fm.getPlayers()[0];
        Player red1 = fm.getPlayers()[1];

        // Thêm đồng đội Red ở index 3 để trận 2v2 vẫn tiếp tục khi Red 1 chết vì độc
        User red2User = createUser(3);
        Player red2 = new Player(fm, 3, 400, 200, 1000, 1000, (short) 0, (byte) 0, false);
        red2.setUser(red2User);
        red2.setClanItems(new boolean[20]);
        fm.getPlayers()[3] = red2;

        red1.setHp(100);
        red1.setPoisoned(true);
        red1.setPoisonSource(blue);

        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertTrue(red1.isDead(), "Red 1 must die from poison tick");
        assertEquals(FightPhase.PLAYER_ACTION, fm.getPhase(), "Match must continue because Red 2 is still alive");
        assertSame(red2, fm.getPlayerTurn(), "Turn must skip dead Red 1 and move to Red 2");

        Message nextTurnMsg = sent.stream()
                .filter(m -> m.getCommand() == Cmd.NEXT_TURN)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected NEXT_TURN for Red 2"));
        assertEquals(3, readPayload(nextTurnMsg).readByte());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void poisonWorksOnBossesSkipsInvulnerableBalloonAndCreditsBossKill() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, true);
        Player blue = fm.getPlayers()[0];
        fm.getPlayers()[1] = null; // Phòng Boss chỉ có Blue + Boss

        BigBoom boss = new BigBoom(fm, (short) 150, (short) 200, 300);
        boss.setIndex((byte) 8);
        Balloon balloon = new Balloon(fm, (short) 150, (short) 200);
        balloon.setIndex((byte) 9);
        fm.getPlayers()[8] = boss;
        fm.getPlayers()[9] = balloon;
        setField(fm, "totalPlayers", 10);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        bm.addBullet(new ItemKhoiDoc(bm, 150, blue, 150, 195, 0, 5));
        bm.updateBullets();

        assertTrue(boss.isPoisoned(), "Normal boss must be poisoned by ItemKhoiDoc");
        assertFalse(balloon.isPoisoned(), "Invulnerable Balloon (id=17) must not be poisoned");

        // Đặt máu boss <= 150 để lượt boss tự chết vì độc và kết thúc trận Boss thắng
        boss.setHp(100);
        balloon.setDead(true); // Chỉ còn BigBoom tính là boss sống
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertTrue(boss.isDead(), "Poisoned boss must die on its turn");
        assertEquals(FightPhase.SETTLING, fm.getPhase());
        assertTrue(blue.getAllXpUp() > 0, "Player who poisoned boss must receive boss XP on poison kill");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void invisibleTargetIsNotPoisonedAndSelfPoisonDoesNotGrantXpOrCup() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        red.setX((short) 150);
        red.setY((short) 200);
        red.setInvisibleCount((byte) 3);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        bm.addBullet(new ItemKhoiDoc(bm, 150, blue, 150, 195, 0, 5));
        bm.updateBullets();

        assertFalse(red.isPoisoned(), "Invisible player must not be poisoned");

        // Tự dính độc của chính mình và chết -> không cộng XP/Cup
        blue.setHp(100);
        blue.setPoisoned(true);
        blue.setPoisonSource(blue);
        setField(fm, "playerTurn", 1);
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertTrue(blue.isDead());
        assertEquals(0, blue.getAllXpUp());
        assertEquals(0, blue.getAllCupUp());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void poisonWithoutSourceSuchAsVenomousSpiderKillsSafelyWithoutNpe() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, false);
        Player red = fm.getPlayers()[1];
        red.setHp(100);
        red.setPoisoned(true);
        red.setPoisonSource(null); // Giống boss VenomousSpider

        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertTrue(red.isDead());
        assertEquals(0, red.getPixel(), "Dead player must reset pixel = 0");
        assertEquals(FightPhase.SETTLING, fm.getPhase());

        fm.abortGame();
        flushLoop(fm);
    }

    private static FightManager createFight(List<Message> captured, boolean bossRoom) throws Exception {
        MessageSender noopSender = new MessageSender(null) {
            @Override
            public void sendTo(User user, Message ms) {
                captured.add(ms);
            }

            @Override
            public void sendMoneyErrorMessage(User user, String message) {
            }

            @Override
            public void sendServerMessage(User user, String message) {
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

        User blueUser = createUser(1);
        User redUser = createUser(2);

        Player blue = new Player(fm, 0, 100, 200, 1000, 1000, (short) 0, (byte) 0, true);
        blue.setUser(blueUser);
        blue.setClanItems(new boolean[20]);
        blue.setXpExist(10);

        Player red = new Player(fm, 1, 300, 200, 1000, 1000, (short) 0, (byte) 0, false);
        red.setUser(redUser);
        red.setClanItems(new boolean[20]);
        red.setXpExist(10);

        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;
        setField(fm, "totalPlayers", 8);
        setField(fm, "playerTurn", 0);
        setField(fm, "bossTurn", 7);
        setField(fm, "isBossTurn", false);
        setField(fm, "turnCount", 2);
        setField(fm, "startTime", System.currentTimeMillis() - 10_000L);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) (bossRoom ? 5 : 0), (byte) (bossRoom ? 30 : 1), 0, (byte) 2, false,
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
        u.setSpecialItemChest(new HashMap<>());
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
