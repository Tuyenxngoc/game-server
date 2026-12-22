package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.BigBoom;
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

class ItemVampireTest {

    @Test
    void vampireHealsHalfActualDamageCapsAtMaxHpAndDoesNotDrainAngry() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        blue.setHp(400);
        blue.setPixel((byte) (400 * 25 / 1000));
        blue.setAngry((byte) 60);
        blue.setUpdateHP(false);
        blue.setVampireCount((byte) 2);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        Bullet bullet = new Bullet(bm, (byte) 0, 400, blue, red.getX(), red.getY() - 12, 0, 0, 0, 0);
        red.collision(red.getX(), (short) (red.getY() - 12), bullet);

        assertEquals(600, red.getHp(), "Target must take full bullet damage");
        assertEquals(600, blue.getHp(), "Shooter must heal 50% of actual damage dealt");
        assertEquals(60, blue.getAngry(), "Healing must not drain shooter's angry");
        assertTrue(blue.isUpdateHP(), "Healed shooter must queue UPDATE_HP");

        // Kết thúc lượt -> gửi UPDATE_HP cho cả shooter lẫn victim
        sent.clear();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        boolean sawBlueHealPacket = false;
        boolean sawRedDamagePacket = false;
        for (Message msg : sent) {
            if (msg.getCommand() == Cmd.UPDATE_HP) {
                DataInputStream dis = readPayload(msg);
                byte idx = dis.readByte();
                short hp = dis.readShort();
                if (idx == 0 && hp == 600) {
                    sawBlueHealPacket = true;
                }
                if (idx == 1 && hp == 600) {
                    sawRedDamagePacket = true;
                }
            }
        }
        assertTrue(sawBlueHealPacket, "Expected UPDATE_HP packet for healed shooter");
        assertTrue(sawRedDamagePacket, "Expected UPDATE_HP packet for damaged victim");

        // Khi máu gần đầy -> chỉ hồi tối đa tới maxHp
        blue.setHp(900);
        blue.setUpdateHP(false);
        red.setHp(1000);
        red.collision(red.getX(), (short) (red.getY() - 12), bullet);
        assertEquals(1000, blue.getHp(), "Lifesteal must cap at maxHp");
        assertTrue(blue.isUpdateHP());

        // Khi đã đầy máu -> không gửi gói UPDATE_HP thừa (+0)
        blue.setUpdateHP(false);
        red.collision(red.getX(), (short) (red.getY() - 12), bullet);
        assertEquals(1000, blue.getHp());
        assertFalse(blue.isUpdateHP(), "Full-HP shooter must not emit redundant +0 UPDATE_HP");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void vampireKillingBlowHealsHalfOfActualRemainingHpNotOverkill() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        blue.setHp(300);
        blue.setVampireCount((byte) 2);
        red.setHp(120);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        Bullet overkill = new Bullet(bm, (byte) 0, 500, blue, red.getX(), red.getY() - 12, 0, 0, 0, 0);
        red.collision(red.getX(), (short) (red.getY() - 12), overkill);

        assertTrue(red.isDead());
        assertEquals(360, blue.getHp(), "Killing blow must heal 50% of actual HP lost (120/2=60), not overkill");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void vampireLastsTwoTurnsAndSendsCmd59WhenExpired() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        blue.getItems()[0] = 35;
        blue.getUser().getFightItems()[35] = 1;

        // Lượt 1 (Blue): kích hoạt Item 35 -> vampireCount = 2, bắn hút máu lần 1
        fm.useItem(blue.getUser().getUserId(), (byte) 35);
        flushLoop(fm);
        assertEquals(2, blue.getVampireCount());

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        Bullet bullet = new Bullet(bm, (byte) 0, 200, blue, red.getX(), red.getY() - 12, 0, 0, 0, 0);
        blue.setHp(500);
        red.collision(red.getX(), (short) (red.getY() - 12), bullet);
        assertEquals(600, blue.getHp(), "Turn 1 shot must heal with Vampire");

        // Chuyển sang lượt Red -> vampireCount của Blue giữ nguyên (2), chưa gửi Cmd.VAMPIRE
        sent.clear();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        assertEquals(2, blue.getVampireCount());
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.VAMPIRE));

        // Chuyển về lượt Blue lần 2 -> vampireCount giảm 2 -> 1 (vẫn còn hiệu lực, chưa gửi Cmd.VAMPIRE)
        sent.clear();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        assertEquals(1, blue.getVampireCount());
        assertTrue(sent.stream().noneMatch(m -> m.getCommand() == Cmd.VAMPIRE));

        red.setHp(1000);
        blue.setHp(500);
        red.collision(red.getX(), (short) (red.getY() - 12), bullet);
        assertEquals(600, blue.getHp(), "Turn 2 shot must still heal with Vampire");

        // Chuyển sang lượt Red -> vampireCount giữ nguyên (1)
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        assertEquals(1, blue.getVampireCount());

        // Chuyển về lượt Blue lần 3 -> vampireCount giảm 1 -> 0 và gửi Cmd.VAMPIRE (59) để tắt hiệu ứng ở client
        sent.clear();
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();
        assertEquals(0, blue.getVampireCount());

        Message endVampireMsg = sent.stream()
                .filter(m -> m.getCommand() == Cmd.VAMPIRE)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected Cmd.VAMPIRE (59) when Vampire expires"));
        assertEquals(0, readPayload(endVampireMsg).readByte());

        // Bắn sau khi hết hiệu lực -> không còn hút máu
        blue.setHp(500);
        red.collision(red.getX(), (short) (red.getY() - 12), bullet);
        assertEquals(500, blue.getHp(), "Expired Vampire must no longer heal");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void vampireDoesNotHealFromSelfOrTeammateOrWhenDead() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, false);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];
        blue.setVampireCount((byte) 2);

        // Tự bắn mình -> không tự hút máu
        blue.setHp(600);
        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        Bullet selfBullet = new Bullet(bm, (byte) 0, 200, blue, blue.getX(), blue.getY() - 12, 0, 0, 0, 0);
        blue.collision(blue.getX(), (short) (blue.getY() - 12), selfBullet);
        assertEquals(400, blue.getHp(), "Self-damage must not trigger Vampire lifesteal");

        // Bắn đồng đội cùng phe -> không hút máu
        Player teammate = new Player(fm, 2, 200, 200, 1000, 1000, (short) 0, (byte) 0, true);
        teammate.setClanItems(new boolean[20]);
        fm.getPlayers()[2] = teammate;
        Bullet friendlyBullet = new Bullet(bm, (byte) 0, 200, blue, teammate.getX(), teammate.getY() - 12, 0, 0, 0, 0);
        teammate.collision(teammate.getX(), (short) (teammate.getY() - 12), friendlyBullet);
        assertEquals(800, teammate.getHp());
        assertEquals(400, blue.getHp(), "Friendly-fire must not trigger Vampire lifesteal");

        // Người bắn đã chết -> không hồi sinh bằng hút máu
        blue.die();
        Bullet enemyBullet = new Bullet(bm, (byte) 0, 200, blue, red.getX(), red.getY() - 12, 0, 0, 0, 0);
        red.collision(red.getX(), (short) (red.getY() - 12), enemyBullet);
        assertTrue(blue.isDead(), "Dead shooter must not be revived by Vampire");
        assertEquals(0, blue.getHp());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void vampireWorksAgainstBossesInBossRoom() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent, true);
        Player blue = fm.getPlayers()[0];
        fm.getPlayers()[1] = null;
        blue.setHp(500);
        blue.setVampireCount((byte) 2);

        BigBoom boss = new BigBoom(fm, (short) 250, (short) 200, 2000);
        boss.setIndex((byte) 8);
        fm.getPlayers()[8] = boss;
        setField(fm, "totalPlayers", 9);

        BulletManager bm = new BulletManager(fm, fm.getFightMapManager());
        Bullet bullet = new Bullet(bm, (byte) 0, 400, blue, boss.getX(), boss.getY() - 12, 0, 0, 0, 0);
        boss.collision(boss.getX(), (short) (boss.getY() - 12), bullet);

        assertEquals(1600, boss.getHp());
        assertEquals(700, blue.getHp(), "Vampire must heal 50% of damage dealt to bosses");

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
        blue.setItems(new byte[]{-1, -1, -1, -1, -1, -1, -1, -1});

        Player red = new Player(fm, 1, 300, 200, 1000, 1000, (short) 0, (byte) 0, false);
        red.setUser(redUser);
        red.setClanItems(new boolean[20]);
        red.setItems(new byte[]{-1, -1, -1, -1, -1, -1, -1, -1});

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
