package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.MatchResult;
import com.tuyenngoc.gameserver.entity.FightItem;
import com.tuyenngoc.gameserver.entity.LevelXpRequired;
import com.tuyenngoc.gameserver.entity.SpecialItem;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.FightItemManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import com.tuyenngoc.gameserver.server.UserXpManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MatchXpCupFlushTest {

    private List<LevelXpRequired> originalXpLevels;
    private List<FightItem> originalFightItems;
    private HashMap<Byte, SpecialItem> originalSpecialItems;
    private final List<ScheduledExecutorService> createdLoops = new ArrayList<>();

    @BeforeEach
    void setUp() {
        originalXpLevels = new ArrayList<>(UserXpManager.LEVEL_XP_REQUIRED_LIST);
        originalFightItems = new ArrayList<>(FightItemManager.FIGHT_ITEMS);
        originalSpecialItems = new HashMap<>(SpecialItemManager.SPECIAL_ITEMS);

        if (UserXpManager.LEVEL_XP_REQUIRED_LIST.isEmpty()) {
            for (short lvl = 1; lvl <= 20; lvl++) {
                UserXpManager.LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired(lvl, (lvl - 1) * 1000));
            }
        }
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
        for (ScheduledExecutorService loop : createdLoops) {
            loop.shutdownNow();
        }
        createdLoops.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.clear();
        UserXpManager.LEVEL_XP_REQUIRED_LIST.addAll(originalXpLevels);
        FightItemManager.FIGHT_ITEMS.clear();
        FightItemManager.FIGHT_ITEMS.addAll(originalFightItems);
        SpecialItemManager.SPECIAL_ITEMS.clear();
        SpecialItemManager.SPECIAL_ITEMS.putAll(originalSpecialItems);
    }

    @Test
    void invalidShortMatchUnder5SecondsDoesNotCreditOrSendXpAndCup() throws Exception {
        RecordingMessageSender sender = new RecordingMessageSender();
        FightManager fm = createFight(false, 2, 1_000L, sender);
        Player blue = addPlayer(fm, 0, true, 100, 200, 12, sender);
        Player red = addPlayer(fm, 1, false, 300, 200, 12, sender);
        blue.getUser().setCup(1000);
        red.getUser().setCup(1000);

        red.die();
        red.onKilledBy(blue);
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertEquals(0, blue.getUser().getXps()[0], "Short <5s match must NOT credit XP to user");
        assertEquals(1000, blue.getUser().getCup(), "Short <5s match must NOT credit Cup to winner");
        assertEquals(1000, red.getUser().getCup(), "Short <5s match must NOT deduct Cup from loser");
        assertEquals(0, blue.getAllXpUp());
        assertEquals(0, blue.getAllCupUp());
        assertEquals(0, red.getAllCupUp());
        assertTrue(sender.messagesFor(blue.getUser().getUserId(), Cmd.UPDATE_EXP).isEmpty(),
                "Short <5s match must NOT send Cmd.UPDATE_EXP");
        assertTrue(sender.messagesFor(blue.getUser().getUserId(), Cmd.CUP).isEmpty(),
                "Short <5s match must NOT send Cmd.CUP to winner");
        assertTrue(sender.messagesFor(red.getUser().getUserId(), Cmd.CUP).isEmpty(),
                "Short <5s match must NOT send Cmd.CUP to loser");
    }

    @Test
    void earlyKillBefore5SecondsIsDeferredAndFlushedOnceMatchCrosses5Seconds() throws Exception {
        RecordingMessageSender sender = new RecordingMessageSender();
        FightManager fm = createFight(false, 3, 1_000L, sender);
        Player blue = addPlayer(fm, 0, true, 100, 200, 12, sender);
        Player red1 = addPlayer(fm, 1, false, 250, 200, 12, sender);
        Player red2 = addPlayer(fm, 3, false, 350, 200, 12, sender);
        blue.getUser().setCup(1000);
        red1.getUser().setCup(1000);
        red2.getUser().setCup(1000);

        // Hạ red1 ở giây thứ 1 (< 5s): tạm hoãn cộng XP/Cúp
        red1.die();
        red1.onKilledBy(blue);
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertEquals(0, blue.getUser().getXps()[0], "XP must stay deferred while match < 5s");
        assertEquals(1000, blue.getUser().getCup(), "Cup must stay deferred while match < 5s");
        assertEquals(1000, red1.getUser().getCup());

        // Sang lượt kế tiếp khi trận đã vượt 5s: XP & Cúp tạm hoãn được cộng đầy đủ đúng 1 lần
        setField(fm, "startTime", System.currentTimeMillis() - 6_000L);
        setField(fm, "hasActionInTurn", true);
        fm.doNextTurn();

        assertEquals(12, blue.getUser().getXps()[0], "Deferred XP must flush once match >= 5s");
        assertEquals(1030, blue.getUser().getCup(), "Deferred Cup must flush once match >= 5s");
        assertEquals(970, red1.getUser().getCup());
        assertEquals(1, sender.messagesFor(blue.getUser().getUserId(), Cmd.UPDATE_EXP).size());
        assertEquals(1, sender.messagesFor(blue.getUser().getUserId(), Cmd.CUP).size());
        assertEquals(1, sender.messagesFor(red1.getUser().getUserId(), Cmd.CUP).size());
    }

    @Test
    void validMatchEndDoesNotDuplicateUpdateXpOrCupPacketsAndSendsBossBonusOnce() throws Exception {
        RecordingMessageSender sender = new RecordingMessageSender();
        FightManager pvpFm = createFight(false, 2, 10_000L, sender);
        Player blue = addPlayer(pvpFm, 0, true, 100, 200, 12, sender);
        Player red = addPlayer(pvpFm, 1, false, 300, 200, 12, sender);
        blue.getUser().setCup(1000);
        red.getUser().setCup(1000);

        red.die();
        red.onKilledBy(blue);
        setField(pvpFm, "hasActionInTurn", true);
        pvpFm.doNextTurn();

        List<Message> blueXpPackets = sender.messagesFor(blue.getUser().getUserId(), Cmd.UPDATE_EXP);
        List<Message> blueCupPackets = sender.messagesFor(blue.getUser().getUserId(), Cmd.CUP);
        List<Message> redXpPackets = sender.messagesFor(red.getUser().getUserId(), Cmd.UPDATE_EXP);
        List<Message> redCupPackets = sender.messagesFor(red.getUser().getUserId(), Cmd.CUP);

        assertEquals(1, blueXpPackets.size(), "Winner must receive Cmd.UPDATE_EXP exactly once (no duplicate at fightComplete)");
        assertEquals(12, readerOf(blueXpPackets.get(0)).readInt());
        assertEquals(1, blueCupPackets.size(), "Winner must receive Cmd.CUP exactly once (no duplicate at fightComplete)");
        assertEquals(30, readerOf(blueCupPackets.get(0)).readByte());

        assertTrue(redXpPackets.isEmpty(), "Loser with 0 XP must NOT receive bogus +0 Cmd.UPDATE_EXP");
        assertEquals(1, redCupPackets.size(), "Loser must receive Cmd.CUP exactly once");
        assertEquals(-30, readerOf(redCupPackets.get(0)).readByte());

        // Boss win: thưởng (20 + level * 2) XP chỉ gửi đúng 1 gói UPDATE_EXP, không gửi gói CUP +0
        sender.clear();
        FightManager bossFm = createFight(true, 1, 10_000L, sender);
        Player bossWinner = addPlayer(bossFm, 0, true, 100, 200, 10, sender);
        int expectedBossBonus = 20 + bossWinner.getUser().getCurrentLevel() * 2;
        invokeFightComplete(bossFm, MatchResult.BLUE_WIN);

        List<Message> bossXpPackets = sender.messagesFor(bossWinner.getUser().getUserId(), Cmd.UPDATE_EXP);
        List<Message> bossCupPackets = sender.messagesFor(bossWinner.getUser().getUserId(), Cmd.CUP);
        assertEquals(1, bossXpPackets.size(), "Boss win bonus must send Cmd.UPDATE_EXP exactly once");
        assertEquals(expectedBossBonus, readerOf(bossXpPackets.get(0)).readInt());
        assertTrue(bossCupPackets.isEmpty(), "Boss win with 0 Cup must NOT send bogus +0 Cmd.CUP");
    }

    @Test
    void sendUpdateCupClampsDeltaByteWithoutOverflowWhilePreservingRealTotalCup() throws Exception {
        RecordingMessageSender sender = new RecordingMessageSender();
        User u = createUser(77, sender);
        u.setCup(1000);

        // +200 vượt Byte.MAX_VALUE (127): gói gửi byte delta = 127 nhưng tổng cup thật = 1200
        u.updateCup(200);
        assertEquals(1200, u.getCup());
        List<Message> cupPackets1 = sender.messagesFor(77, Cmd.CUP);
        assertEquals(1, cupPackets1.size());
        DataInputStream dis1 = readerOf(cupPackets1.get(0));
        assertEquals(Byte.MAX_VALUE, dis1.readByte(), "Positive cup delta > 127 must clamp to 127");
        assertEquals(1200, dis1.readInt(), "Total cup int must reflect exact updated cup");

        // -250 nhỏ hơn Byte.MIN_VALUE (-128): gói gửi byte delta = -128 nhưng tổng cup thật = 950
        sender.clear();
        u.updateCup(-250);
        assertEquals(950, u.getCup());
        List<Message> cupPackets2 = sender.messagesFor(77, Cmd.CUP);
        assertEquals(1, cupPackets2.size());
        DataInputStream dis2 = readerOf(cupPackets2.get(0));
        assertEquals(Byte.MIN_VALUE, dis2.readByte(), "Negative cup delta < -128 must clamp to -128");
        assertEquals(950, dis2.readInt(), "Total cup int must reflect exact updated cup");
    }

    @Test
    void bossWinGrantsEightToTwelveMaterialsOrFightItems() throws Exception {
        byte ufoMaterialId = 68;
        int materialWins = 0;
        int fightItemWins = 0;
        for (int i = 0; i < 80; i++) {
            FightManager fm = createFight(true, 1, 10_000L, new RecordingMessageSender());
            Player winner = addPlayer(fm, 0, true, 100, 200, 10, new RecordingMessageSender());
            invokeFightComplete(fm, MatchResult.BLUE_WIN);

            int materials = winner.getUser().getInventorySpecialItemCount(ufoMaterialId);
            int fightItems = countFightItems(winner.getUser());
            if (materials > 0) {
                assertTrue(materials >= 8 && materials <= 12, "Boss win granted " + materials + " materials");
                assertEquals(0, fightItems, "Material win must not also grant fight items");
                materialWins++;
            } else {
                assertTrue(fightItems == 2 || fightItems == 3, "Boss win granted " + fightItems + " fight items");
                fightItemWins++;
            }
        }
        assertTrue(materialWins > 0, "Boss wins must sometimes grant materials");
        assertTrue(fightItemWins > 0, "Boss wins must sometimes grant fight items");
    }

    private static int countFightItems(User user) {
        int total = 0;
        // Item 0 và 1 là item miễn phí, updateFightItems luôn đặt lại về 99
        for (int i = 2; i < user.getFightItems().length; i++) {
            total += user.getFightItems()[i];
        }
        return total;
    }

    @Test
    void bossLossGrantsNoMaterials() throws Exception {
        RecordingMessageSender sender = new RecordingMessageSender();
        FightManager fm = createFight(true, 1, 10_000L, sender);
        Player loser = addPlayer(fm, 0, true, 100, 200, 10, sender);
        invokeFightComplete(fm, MatchResult.RED_WIN);

        assertTrue(loser.getUser().getSpecialItemChest().isEmpty());
    }

    private FightManager createFight(boolean bossRoom, int numPlayers, long elapsedMs, MessageSender sender) throws Exception {
        ScheduledExecutorService loop = Executors.newSingleThreadScheduledExecutor();
        createdLoops.add(loop);
        FightManager fm = new FightManager(null, null, sender, loop) {
            @Override
            void broadcastToTeam(Message ms) {
            }
        };
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) 500);
        setField(map, "height", (short) 300);
        int[] ground = new int[500 * 40];
        Arrays.fill(ground, 0xFF00FF00);
        map.addNewTiles(new MapTile(1, (short) 0, (short) 200, new ImageData(500, 40, ground), true));

        setField(fm, "totalPlayers", 8);
        setField(fm, "playerTurn", 0);
        setField(fm, "isBossTurn", false);
        setField(fm, "turnCount", 2);
        setField(fm, "startTime", System.currentTimeMillis() - elapsedMs);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) (bossRoom ? 5 : 0), (byte) (bossRoom ? 35 : 1), 0, (byte) numPlayers, false,
                new User[8], new byte[8][8]);
        setField(fm, "currentMatch", snapshot);
        return fm;
    }

    private static Player addPlayer(
            FightManager fm, int slot, boolean isTeamBlue, int x, int y, int xpExist, MessageSender sender) {
        User u = createUser(slot + 1, sender);
        Player p = new Player(fm, slot, x, y, 1000, 1000, (short) 0, (byte) 0, isTeamBlue);
        p.setUser(u);
        p.setClanItems(new boolean[20]);
        p.setXpExist(xpExist);
        fm.getPlayers()[slot] = p;
        return p;
    }

    private static User createUser(int id, MessageSender sender) {
        User u = new User(null, sender);
        u.setUserId(id);
        u.setUsername("User_" + id);
        u.setActiveCharacterId((byte) 0);
        u.setLevels(new int[10]);
        u.setXps(new int[10]);
        u.setPoints(new int[10]);
        u.setAddedPoints(new short[10][5]);
        u.setFightItems(new byte[36]);
        u.setSpecialItemChest(new HashMap<>());
        u.setMission(new int[18]);
        byte[] levels = new byte[18];
        Arrays.fill(levels, (byte) 1);
        u.setMissionLevel(levels);
        return u;
    }

    private static void invokeFightComplete(FightManager fm, MatchResult result) throws Exception {
        Method m = FightManager.class.getDeclaredMethod("fightComplete", MatchResult.class);
        m.setAccessible(true);
        m.invoke(fm, result);
    }

    private static DataInputStream readerOf(Message ms) {
        return new DataInputStream(new ByteArrayInputStream(ms.getData()));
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

    private static final class RecordingMessageSender extends MessageSender {
        private final List<Sent> sent = new ArrayList<>();

        RecordingMessageSender() {
            super(null);
        }

        private record Sent(int userId, Message message) {
        }

        @Override
        public void sendTo(User user, Message message) {
            if (user != null) {
                sent.add(new Sent(user.getUserId(), message));
            }
        }

        List<Message> messagesFor(int userId, byte command) {
            List<Message> result = new ArrayList<>();
            for (Sent s : sent) {
                if (s.userId == userId && s.message.getCommand() == command) {
                    result.add(s.message);
                }
            }
            return result;
        }

        void clear() {
            sent.clear();
        }
    }
}
