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

class AngrySystemTest {

    @Test
    void playerInitializesFullPixelAndGainsAngryOnFirstHit() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];

        // Đầu trận đầy máu -> pixel phải là 25
        assertEquals(25, blue.getPixel(), "Full-HP player must start with pixel=25");
        assertEquals(0, blue.getAngry());

        // Mất 200/1000 HP (20%) -> pixel giảm từ 25 xuống 20 -> +20 angry (không bị trừ về 0 do oldPixel=0)
        blue.updateHP(-200);
        assertEquals(20, blue.getPixel());
        assertEquals(20, blue.getAngry(), "First hit losing 20% HP must grant +20 angry");
        assertTrue(blue.isUpdateAngry());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void angryDoesNotOverflowByteWhenExceeding127() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];

        // angry = 70, ăn sát thương mất 20 pixel (+80 angry -> 70 + 80 = 150 > 127) -> phải chốt 100, không tràn byte về 0
        blue.setAngry((byte) 70);
        blue.setUpdateAngry(false);
        blue.updateHP(-800); // 1000 -> 200, pixel 25 -> 5 => (25 - 5) * 4 = 80
        assertEquals(100, blue.getAngry(), "Angry 70 + 80 must clamp to 100 instead of overflowing byte to 0");
        assertTrue(blue.isUpdateAngry());

        // Đã đủ 100 thì cộng thêm không bật cờ gửi gói thừa
        blue.setUpdateAngry(false);
        blue.updateAngry(10);
        assertEquals(100, blue.getAngry());
        assertFalse(blue.isUpdateAngry(), "No redundant ANGRY flag when angry is already capped at 100");

        // Trừ quá 0 -> clamp về 0
        blue.updateAngry(-150);
        assertEquals(0, blue.getAngry());
        assertTrue(blue.isUpdateAngry());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void healLethalTinyDamageAndBossHandleAngryProperly() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];

        // Sát thương quá nhỏ không làm tụt pixel -> không bật updateAngry
        blue.updateHP(-1); // 999 * 25 / 1000 = 24 -> tụt 1 pixel (+4); thử 1000 -> 999 với maxHp lớn hoặc thử khi 960 -> 959
        blue.setAngry((byte) 0);
        blue.setUpdateAngry(false);
        blue.updateHP(-1); // 998 * 25 / 1000 = 24 (không đổi từ 24)
        assertEquals(0, blue.getAngry());
        assertFalse(blue.isUpdateAngry(), "Damage not reducing HP pixel must not trigger angry update");

        // Hồi máu tăng pixel lên 25, giữ nguyên angry hiện tại
        blue.setAngry((byte) 30);
        blue.setUpdateAngry(false);
        blue.updateHP(100);
        assertEquals(25, blue.getPixel());
        assertEquals(30, blue.getAngry(), "Healing must preserve existing angry");
        assertFalse(blue.isUpdateAngry());

        // Mất máu sau khi hồi lại tiếp tục tích nộ từ pixel 25
        blue.updateHP(-400); // 1000 -> 600, pixel 25 -> 15 (+40)
        assertEquals(70, blue.getAngry());

        // Đòn kết liễu làm chết người chơi -> không cộng thêm nộ
        blue.setUpdateAngry(false);
        blue.updateHP(-1000);
        assertTrue(blue.isDead());
        assertEquals(0, blue.getPixel());
        assertEquals(70, blue.getAngry());
        assertFalse(blue.isUpdateAngry(), "Lethal damage must not add angry to dead player");

        // Boss không tích nộ khi nhận sát thương
        Boss boss = new BigBoom(fm, (short) 200, (short) 200, 1000);
        assertEquals(25, boss.getPixel());
        boss.updateHP(-400);
        assertEquals(0, boss.getAngry(), "Boss must not accumulate angry");
        assertFalse(boss.isUpdateAngry(), "Boss must not trigger ANGRY packets");

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void turnStartAngryIsSentImmediatelyBeforeNextTurnAndAllowsPowSameTurn() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];

        // Đang là lượt của blue (index 0); red (index 1) có sẵn 90 angry
        red.setAngry((byte) 90);
        red.setUpdateAngry(false);

        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        // Sang lượt red: red phải lên 100 angry và Cmd.ANGRY(1, 100) phải được gửi NGAY trước Cmd.NEXT_TURN(1)
        assertEquals(100, red.getAngry());
        assertFalse(red.isUpdateAngry(), "isUpdateAngry must be flushed immediately at turn start");

        int angryIdx = -1;
        int nextTurnIdx = -1;
        byte angryVal = -1;
        byte angryPlayerIdx = -1;
        for (int i = 0; i < sent.size(); i++) {
            Message m = sent.get(i);
            if (m.getCommand() == Cmd.ANGRY) {
                DataInputStream dis = readPayload(m);
                byte pIdx = dis.readByte();
                byte val = dis.readByte();
                if (pIdx == 1) {
                    angryIdx = i;
                    angryPlayerIdx = pIdx;
                    angryVal = val;
                }
            } else if (m.getCommand() == Cmd.NEXT_TURN) {
                nextTurnIdx = i;
            }
        }
        assertEquals(1, angryPlayerIdx);
        assertEquals(100, angryVal, "Client must receive ANGRY=100 immediately when turn starts");
        assertTrue(angryIdx >= 0 && nextTurnIdx > angryIdx,
                "ANGRY packet must be sent before NEXT_TURN so client enables Pow button immediately");

        // Red bấm Pow (item 100) ngay trong lượt này -> phải thành công và broadcast USE_ITEM(1,100) + ANGRY(1,0)
        sent.clear();
        fm.useItem(red.getUser().getUserId(), (byte) 100);
        flushLoop(fm);

        assertTrue(red.isUsePow());
        assertEquals(0, red.getAngry());
        assertFalse(red.isUpdateAngry(), "ANGRY=0 after Pow must be flushed immediately");

        Message useItemMsg = sent.stream()
                .filter(m -> m.getCommand() == Cmd.USE_ITEM)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected Cmd.USE_ITEM for Pow"));
        DataInputStream disItem = readPayload(useItemMsg);
        assertEquals(1, disItem.readByte());
        assertEquals(100, disItem.readByte());

        Message angryResetMsg = sent.stream()
                .filter(m -> m.getCommand() == Cmd.ANGRY)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Expected Cmd.ANGRY(0) immediately after using Pow"));
        DataInputStream disAngry = readPayload(angryResetMsg);
        assertEquals(1, disAngry.readByte());
        assertEquals(0, disAngry.readByte(), "Pow activation must broadcast ANGRY=0 so clients clear isAngry aura");

        // Không đủ 100 angry -> bấm Pow bị từ chối
        sent.clear();
        red.setUsePow(false);
        red.setAngry((byte) 99);
        fm.useItem(red.getUser().getUserId(), (byte) 100);
        flushLoop(fm);
        assertFalse(red.isUsePow());
        assertTrue(sent.isEmpty());

        fm.abortGame();
        flushLoop(fm);
    }

    @Test
    void poisonTickCombinesWithTurnStartAngryAndBroadcasts100() throws Exception {
        List<Message> sent = new ArrayList<>();
        FightManager fm = createFight(sent);
        Player blue = fm.getPlayers()[0];
        Player red = fm.getPlayers()[1];

        red.setPoisoned(true);
        red.setPoisonSource(blue);
        red.setAngry((byte) 80); // Poison -150/1000 (pixel 25->21 => +16 => 96), rồi đầu lượt +10 => 100

        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertEquals(850, red.getHp());
        assertEquals(100, red.getAngry());
        assertFalse(red.isUpdateAngry());

        List<Byte> redAngryPackets = new ArrayList<>();
        for (Message m : sent) {
            if (m.getCommand() == Cmd.ANGRY) {
                DataInputStream dis = readPayload(m);
                if (dis.readByte() == 1) {
                    redAngryPackets.add(dis.readByte());
                }
            }
        }
        assertFalse(redAngryPackets.isEmpty());
        assertEquals((byte) 100, redAngryPackets.getLast(), "Final ANGRY sent for poisoned player must be 100");

        fm.abortGame();
        flushLoop(fm);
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
