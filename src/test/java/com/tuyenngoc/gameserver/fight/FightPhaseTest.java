package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.MatchResult;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.BigBoom;
import com.tuyenngoc.gameserver.fight.boss.GiftBox;
import com.tuyenngoc.gameserver.fight.bot.BotFactory;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FightPhaseTest {

    @Test
    void isInMatchMatchesLifecycleContract() {
        assertFalse(FightPhase.NOT_STARTED.isInMatch());
        assertFalse(FightPhase.SETTLING.isInMatch());
        assertTrue(FightPhase.PLAYER_ACTION.isInMatch());
        assertTrue(FightPhase.BOSS_ACTION.isInMatch());
        assertTrue(FightPhase.SHOT_IN_FLIGHT.isInMatch());
    }

    @Test
    void initialStateIsNotStartedAndRejectsCommandsSafely() throws Exception {
        FightManager fm = new FightManager(null, null, null);

        assertEquals(FightPhase.NOT_STARTED, fm.getPhase());
        assertNull(fm.getPlayerTurn(), "getPlayerTurn() must not throw when playerTurn is -1");

        // Mọi lệnh client gửi lúc chưa vào trận phải bị bỏ qua an toàn, không ném exception
        assertDoesNotThrow(fm::doNextTurn);
        assertDoesNotThrow(() -> fm.handlePlayerMove(1, (short) 100, (short) 100));
        assertDoesNotThrow(() -> fm.handlePlayerShoot(1, (byte) 0, (short) 100, (short) 100, (short) 45, (byte) 15, (byte) 0, (byte) 1));
        assertDoesNotThrow(() -> fm.skipTurn(1));
        assertDoesNotThrow(() -> fm.useItem(1, (byte) 0));
        assertDoesNotThrow(() -> fm.updatePlayerCoordinates(1, (short) 100, (short) 100));
        assertDoesNotThrow(() -> fm.leaveGame(1));
        flushLoop(fm);

        assertEquals(FightPhase.NOT_STARTED, fm.getPhase());
    }

    @Test
    void acceptTurnCommandValidatesPhaseOwnerAliveAndNonBot() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        User user1 = new User(null, null);
        user1.setUserId(42);
        Player player = new Player(fm, (byte) 0, (short) 100, (short) 100, (short) 24, (short) 24, 1000, 0);
        player.setUser(user1);
        player.setIndex((byte) 0);

        fm.getPlayers()[0] = player;
        setField(fm, "totalPlayers", 1);
        setField(fm, "playerTurn", 0);
        setField(fm, "isBossTurn", false);

        // Chỉ chấp nhận khi đúng pha PLAYER_ACTION và đúng chủ lượt
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        assertSame(player, fm.acceptTurnCommand(42, FightPhase.PLAYER_ACTION));
        assertNull(fm.acceptTurnCommand(99, FightPhase.PLAYER_ACTION), "Wrong userId must be rejected");

        // Từ chối ở các pha khác
        for (FightPhase rejected : new FightPhase[]{
                FightPhase.NOT_STARTED, FightPhase.SHOT_IN_FLIGHT, FightPhase.BOSS_ACTION, FightPhase.SETTLING
        }) {
            setField(fm, "phase", rejected);
            assertNull(fm.acceptTurnCommand(42, FightPhase.PLAYER_ACTION), "Must reject phase " + rejected);
        }

        // Từ chối nếu người chơi đã chết
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        player.setDead(true);
        assertNull(fm.acceptTurnCommand(42, FightPhase.PLAYER_ACTION), "Dead player must be rejected");

        // Từ chối lệnh client gửi giả danh bot
        player.setDead(false);
        User botUser = BotFactory.createBot(10, 0);
        player.setUser(botUser);
        assertNull(fm.acceptTurnCommand(botUser.getUserId(), FightPhase.PLAYER_ACTION), "Bot turn must reject client commands");
    }

    @Test
    void settlingPhaseBlocksDoNextTurnAndCreateShoot() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        User user1 = new User(null, null);
        user1.setUserId(7);
        Player player = new Player(fm, (byte) 0, (short) 100, (short) 100, (short) 24, (short) 24, 1000, 0);
        player.setUser(user1);
        player.setIndex((byte) 0);

        fm.getPlayers()[0] = player;
        setField(fm, "totalPlayers", 1);
        setField(fm, "playerTurn", 0);
        setField(fm, "phase", FightPhase.SETTLING);

        assertNotNull(fm.getPlayerTurn());

        // Trong pha SETTLING (8 giây cuối trận), doNextTurn và createShoot không được phép chạy lại
        assertDoesNotThrow(fm::doNextTurn);
        assertDoesNotThrow(() -> fm.createShoot(player, (byte) 0, (short) 45, (byte) 15, (byte) 0, (byte) 1));
        assertDoesNotThrow(() -> fm.leaveGame(7));
        flushLoop(fm);

        assertEquals(FightPhase.SETTLING, fm.getPhase());
        assertFalse(player.isDead(), "leaveGame during SETTLING must not kill or penalize player");
    }

    @Test
    void abortGameResetsPhaseCancelsSettlingTimerAndClearsSnapshot() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(5L, (byte) 0, (byte) 1, 100, (byte) 2, false, new User[8], new byte[8][8]);
        setField(fm, "phase", FightPhase.SETTLING);
        setField(fm, "currentMatch", snapshot);

        // Giả lập có hẹn giờ đang chờ (như hẹn giờ 8 giây cuối trận)
        Field timerField = FightManager.class.getDeclaredField("turnTimer");
        timerField.setAccessible(true);
        TurnTimer turnTimer = (TurnTimer) timerField.get(fm);
        java.util.concurrent.atomic.AtomicBoolean staleTimerFired = new java.util.concurrent.atomic.AtomicBoolean(false);

        Field loopField = FightManager.class.getDeclaredField("fightLoop");
        loopField.setAccessible(true);
        java.util.concurrent.ScheduledExecutorService loop =
                (java.util.concurrent.ScheduledExecutorService) loopField.get(fm);

        loop.submit(() -> turnTimer.schedule(50, () -> staleTimerFired.set(true))).get();

        // Hủy trận khi cả phòng đã thoát
        fm.abortGame();
        flushLoop(fm);

        assertEquals(FightPhase.NOT_STARTED, fm.getPhase());

        Field matchField = FightManager.class.getDeclaredField("currentMatch");
        matchField.setAccessible(true);
        assertNull(matchField.get(fm));

        // Đợi quá thời hạn 50ms để chắc chắn hẹn giờ cũ đã bị hủy hoàn toàn
        java.util.concurrent.TimeUnit.MILLISECONDS.sleep(100);
        flushLoop(fm);
        assertFalse(staleTimerFired.get(), "abortGame() must cancel pending TurnTimer tasks");
    }

    @Test
    void matchStartSnapshotDefensivelyCopiesUsersAndItems() {
        User u0 = new User(null, null);
        u0.setUserId(10);
        User[] sourceUsers = new User[]{u0, null};
        byte[][] sourceItems = new byte[][]{{1, 2, 3}, null};

        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                9L, (byte) 5, (byte) 30, 500, (byte) 1, true, sourceUsers, sourceItems);

        // Sửa mảng gốc sau khi chụp ảnh không được ảnh hưởng tới snapshot
        sourceUsers[0] = null;
        sourceItems[0][0] = 99;

        assertSame(u0, snapshot.userAt(0));
        assertEquals(1, snapshot.itemsAt(0)[0]);
        assertTrue(snapshot.isBossRoom());

        // Sửa mảng trả về từ itemsAt() cũng không được làm biến đổi snapshot
        byte[] retrieved = snapshot.itemsAt(0);
        retrieved[0] = 77;
        assertEquals(1, snapshot.itemsAt(0)[0]);
    }

    @Test
    void initFirstTurnReturnsFalseSafelyWhenNoValidCandidatesExist() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        setField(fm, "totalPlayers", 8);

        // Không có player nào trong mảng: phải trả về false ngay, không lặp vô hạn
        assertFalse(fm.initFirstTurn());

        // Chỉ có boss thuộc danh sách không có lượt (characterId = 18)
        MatchStartSnapshot bossSnapshot = new MatchStartSnapshot(
                1L, (byte) 5, (byte) 36, 0, (byte) 1, false, new User[8], new byte[8][8]);
        setField(fm, "currentMatch", bossSnapshot);
        Player invalidBoss = new Player(fm, (byte) 18, (short) 100, (short) 100, (short) 24, (short) 24, 1000, 0);
        fm.getPlayers()[8] = invalidBoss;
        setField(fm, "totalPlayers", 9);

        assertFalse(fm.initFirstTurn());
    }

    @Test
    void getNextValidTurnTerminatesWithoutInfiniteLoopAndWrapsRoundRobin() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        // Không có slot hợp lệ nào khi currentTurn == min (0): trước đây bị lặp vô hạn
        assertEquals(0, fm.getNextValidTurn(0, 0, 8));
        assertEquals(8, fm.getNextValidTurn(8, 8, 10));

        Player p1 = new Player(fm, (byte) 0, (short) 100, (short) 100, (short) 24, (short) 24, 1000, 0);
        Player p3 = new Player(fm, (byte) 0, (short) 200, (short) 100, (short) 24, (short) 24, 1000, 0);
        fm.getPlayers()[1] = p1;
        fm.getPlayers()[3] = p3;

        assertEquals(1, fm.getNextValidTurn(0, 0, 8));
        assertEquals(3, fm.getNextValidTurn(1, 0, 8));
        assertEquals(1, fm.getNextValidTurn(3, 0, 8));
    }

    @Test
    void bossRoomMatchResultIgnoresGiftBoxesAndNonTurnBossParts() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        MatchStartSnapshot bossSnapshot = new MatchStartSnapshot(
                1L, (byte) 5, (byte) 30, 0, (byte) 1, false, new User[8], new byte[8][8]);
        setField(fm, "currentMatch", bossSnapshot);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);

        Player alivePlayer = new Player(fm, (byte) 0, (short) 100, (short) 100, (short) 24, (short) 24, 1000, 0);
        Boss deadBoss = new BigBoom(fm, (short) 300, (short) 100, 1000);
        deadBoss.setDead(true);
        Boss aliveGiftBox = new GiftBox(fm, (short) 200, (short) 100);

        fm.getPlayers()[0] = alivePlayer;
        fm.getPlayers()[8] = deadBoss;
        fm.getPlayers()[9] = aliveGiftBox;
        setField(fm, "totalPlayers", 10);

        java.lang.reflect.Method getMatchResult = FightManager.class.getDeclaredMethod("getMatchResult");
        getMatchResult.setAccessible(true);
        assertEquals(MatchResult.BLUE_WIN, getMatchResult.invoke(fm));
    }

    private static void flushLoop(FightManager fm) throws Exception {
        Field loopField = FightManager.class.getDeclaredField("fightLoop");
        loopField.setAccessible(true);
        java.util.concurrent.ScheduledExecutorService loop =
                (java.util.concurrent.ScheduledExecutorService) loopField.get(fm);
        loop.submit(() -> { }).get();
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
