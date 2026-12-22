package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.constant.MatchResult;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.FightManager;
import com.tuyenngoc.gameserver.fight.FightPhase;
import com.tuyenngoc.gameserver.fight.MatchStartSnapshot;
import com.tuyenngoc.gameserver.fight.Player;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FightDrawAndAfkTest {

    @Test
    void oneVsOneAfkFromStartTriggersDraw() throws Exception {
        FightManager fm = createPvpFightManager(2);
        Player blue = createPlayer(fm, 0, true);
        Player red = createPlayer(fm, 1, false);
        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;

        // Lượt 1 của Blue: đứng im hết giờ (chưa từng hành động từ đầu trận)
        simulateTimeoutTurn(fm, 0, 1);
        assertEquals(1, blue.getInactiveTurns());
        assertFalse(blue.isDead());
        assertNull(invokeGetMatchResult(fm));

        // Lượt 2 của Blue: tiếp tục đứng im hết giờ -> Hòa vì 1v1 AFK từ đầu trận
        simulateTimeoutTurn(fm, 0, 3);
        assertEquals(2, blue.getInactiveTurns());
        assertFalse(blue.isDead());
        assertEquals(MatchResult.DRAW, invokeGetMatchResult(fm));
    }

    @Test
    void oneVsOneAfkAfterActingKillsPlayerAndOpponentWins() throws Exception {
        FightManager fm = createPvpFightManager(2);
        Player blue = createPlayer(fm, 0, true);
        Player red = createPlayer(fm, 1, false);
        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;

        // Blue đã từng hành động trong trận (bắn / di chuyển / dùng item / bỏ lượt)
        blue.setActedInMatch(true);

        // Sau đó cố tình đứng im 2 lượt liên tiếp để né thua
        simulateTimeoutTurn(fm, 0, 5);
        assertEquals(1, blue.getInactiveTurns());
        assertFalse(blue.isDead());
        assertNull(invokeGetMatchResult(fm));

        simulateTimeoutTurn(fm, 0, 7);
        assertEquals(2, blue.getInactiveTurns());
        assertTrue(blue.isDead(), "1v1 player who already acted must die on 2 consecutive AFK turns");
        assertEquals(MatchResult.RED_WIN, invokeGetMatchResult(fm));
    }

    @Test
    void actionResetsInactiveCounter() throws Exception {
        FightManager fm = createPvpFightManager(2);
        Player blue = createPlayer(fm, 0, true);
        Player red = createPlayer(fm, 1, false);
        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;

        simulateTimeoutTurn(fm, 0, 1);
        assertEquals(1, blue.getInactiveTurns());

        // Lượt tiếp theo có hành động -> reset inactiveTurns về 0
        setField(fm, "playerTurn", 0);
        setField(fm, "hasActionInTurn", true);
        fm.processTurnInactivity();
        assertEquals(0, blue.getInactiveTurns());
        assertFalse(blue.isDead());
    }

    @Test
    void teamPvpAfkKillsOnlyInactivePlayerAndMatchContinues() throws Exception {
        FightManager fm = createPvpFightManager(4);
        Player blue1 = createPlayer(fm, 0, true);
        Player red1 = createPlayer(fm, 1, false);
        Player blue2 = createPlayer(fm, 2, true);
        Player red2 = createPlayer(fm, 3, false);
        fm.getPlayers()[0] = blue1;
        fm.getPlayers()[1] = red1;
        fm.getPlayers()[2] = blue2;
        fm.getPlayers()[3] = red2;

        // Trong 2v2, dù chưa từng hành động, AFK 2 lượt liên tiếp vẫn chỉ làm chết cá nhân đó
        simulateTimeoutTurn(fm, 0, 1);
        simulateTimeoutTurn(fm, 0, 5);

        assertTrue(blue1.isDead());
        assertFalse(blue2.isDead());
        assertNull(invokeGetMatchResult(fm), "Match must continue because teammate blue2 is still alive");
    }

    @Test
    void maxPvpTurnsTriggersDrawOnlyWhenBothTeamsStillAlive() throws Exception {
        FightManager fm = createPvpFightManager(2);
        Player blue = createPlayer(fm, 0, true);
        Player red = createPlayer(fm, 1, false);
        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;

        setField(fm, "turnCount", FightManager.MAX_PVP_TURNS - 1);
        assertNull(invokeGetMatchResult(fm));

        setField(fm, "turnCount", FightManager.MAX_PVP_TURNS);
        assertEquals(MatchResult.DRAW, invokeGetMatchResult(fm));

        // Kiểm tra sống/chết luôn ưu tiên trước điều kiện hòa do quá lượt
        red.setDead(true);
        assertEquals(MatchResult.BLUE_WIN, invokeGetMatchResult(fm));
    }

    @Test
    void bothTeamsDeadInSameTurnTriggersDraw() throws Exception {
        FightManager fm = createPvpFightManager(2);
        Player blue = createPlayer(fm, 0, true);
        Player red = createPlayer(fm, 1, false);
        blue.setDead(true);
        red.setDead(true);
        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;

        assertEquals(MatchResult.DRAW, invokeGetMatchResult(fm));
    }

    @Test
    void aliveCheckTakesPrecedenceOverInitialAfkDraw() throws Exception {
        FightManager fm = createPvpFightManager(2);
        Player blue = createPlayer(fm, 0, true);
        Player red = createPlayer(fm, 1, false);
        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;

        setField(fm, "initialAfkDraw", true);
        blue.setDead(true);

        assertEquals(MatchResult.RED_WIN, invokeGetMatchResult(fm));
    }

    @Test
    void giftBoxRequiresNonDrawDurationAndShotsFromBothTeams() throws Exception {
        FightManager fm = createPvpFightManager(2);
        setField(fm, "turnCount", 10);
        setField(fm, "blueShotCount", FightManager.MIN_GIFT_BOX_SHOTS_PER_TEAM);
        setField(fm, "redShotCount", FightManager.MIN_GIFT_BOX_SHOTS_PER_TEAM);
        long validDuration = FightManager.MIN_GIFT_BOX_DURATION_MS;

        // Đủ mọi điều kiện -> thắng mở quà, hòa không mở quà
        assertFalse(fm.shouldOpenGiftBox(MatchResult.DRAW, validDuration));
        assertTrue(fm.shouldOpenGiftBox(MatchResult.BLUE_WIN, validDuration));
        assertTrue(fm.shouldOpenGiftBox(MatchResult.RED_WIN, validDuration));

        // Chưa đủ 60 giây -> không mở quà
        assertFalse(fm.shouldOpenGiftBox(MatchResult.BLUE_WIN, validDuration - 1));

        // Một bên bắn chưa đủ 2 lượt -> không mở quà
        setField(fm, "redShotCount", FightManager.MIN_GIFT_BOX_SHOTS_PER_TEAM - 1);
        assertFalse(fm.shouldOpenGiftBox(MatchResult.BLUE_WIN, validDuration));

        setField(fm, "redShotCount", FightManager.MIN_GIFT_BOX_SHOTS_PER_TEAM);
        setField(fm, "blueShotCount", FightManager.MIN_GIFT_BOX_SHOTS_PER_TEAM - 1);
        assertFalse(fm.shouldOpenGiftBox(MatchResult.RED_WIN, validDuration));
    }

    @Test
    void freeGiftBoxCountIsTwoForOneVsOneAndThreeForTeamMatches() throws Exception {
        assertEquals(2, createPvpFightManager(2).getFreeGiftBoxCount());
        assertEquals(3, createPvpFightManager(4).getFreeGiftBoxCount());
        assertEquals(3, createPvpFightManager(6).getFreeGiftBoxCount());
        assertEquals(3, createPvpFightManager(8).getFreeGiftBoxCount());
    }

    @Test
    void skipTurnDoesNotResetInactiveTurnsToPreventAlternatingStall() throws Exception {
        FightManager fm = createPvpFightManager(2);
        Player blue = createPlayer(fm, 0, true);
        Player red = createPlayer(fm, 1, false);
        blue.setActedInMatch(true);
        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;

        // Lượt 1: hết giờ -> inactiveTurns = 1
        simulateTimeoutTurn(fm, 0, 1);
        assertEquals(1, blue.getInactiveTurns());

        // Lượt 2: bấm skip -> không tăng nhưng cũng KHÔNG reset inactiveTurns
        setField(fm, "playerTurn", 0);
        setField(fm, "turnCount", 3);
        setField(fm, "hasActionInTurn", false);
        setField(fm, "turnSkipped", true);
        fm.processTurnInactivity();
        assertEquals(1, blue.getInactiveTurns());
        assertFalse(blue.isDead());

        // Lượt 3: lại hết giờ -> inactiveTurns = 2 -> chết ngay, không thể lách luật xen kẽ
        simulateTimeoutTurn(fm, 0, 5);
        assertEquals(2, blue.getInactiveTurns());
        assertTrue(blue.isDead());
    }

    @Test
    void consecutiveNoDamageTurnsTriggersDrawAndDamageResetsCounter() throws Exception {
        FightManager fm = createPvpFightManager(2);
        Player blue = createPlayer(fm, 0, true);
        Player red = createPlayer(fm, 1, false);
        fm.getPlayers()[0] = blue;
        fm.getPlayers()[1] = red;

        // Snapshot đầu trận (turnCount = 0)
        setField(fm, "turnCount", 0);
        fm.updateNoDamageTurns();

        // 5 lượt không gây sát thương
        for (int t = 1; t <= 5; t++) {
            setField(fm, "turnCount", t);
            fm.updateNoDamageTurns();
        }
        assertNull(invokeGetMatchResult(fm));

        // Lượt 6 có sát thương vào Red -> reset bộ đếm không sát thương về 0
        red.setHp(red.getHp() - 100);
        setField(fm, "turnCount", 6);
        fm.updateNoDamageTurns();
        assertNull(invokeGetMatchResult(fm));

        // Chạy đủ MAX_NO_DAMAGE_TURNS lượt liên tiếp không ai mất máu -> Hòa
        for (int t = 7; t < 7 + FightManager.MAX_NO_DAMAGE_TURNS - 1; t++) {
            setField(fm, "turnCount", t);
            fm.updateNoDamageTurns();
            assertNull(invokeGetMatchResult(fm));
        }
        setField(fm, "turnCount", 7 + FightManager.MAX_NO_DAMAGE_TURNS - 1);
        fm.updateNoDamageTurns();
        assertEquals(MatchResult.DRAW, invokeGetMatchResult(fm));
    }

    private static FightManager createPvpFightManager(int numPlayers) throws Exception {
        FightManager fm = new FightManager(null, null, null);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 0, (byte) 1, 100, (byte) numPlayers, false, new User[8], new byte[8][8]);
        setField(fm, "currentMatch", snapshot);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        setField(fm, "totalPlayers", 8);
        setField(fm, "isBossTurn", false);
        return fm;
    }

    private static Player createPlayer(FightManager fm, int index, boolean isTeamBlue) {
        Player player = new Player(fm, (byte) 0, (short) (100 + index * 50), (short) 100, (short) 24, (short) 24, 1000, 0);
        player.setIndex((byte) index);
        player.setTeamBlue(isTeamBlue);
        return player;
    }

    private static void simulateTimeoutTurn(FightManager fm, int playerIndex, int turnCount) throws Exception {
        setField(fm, "playerTurn", playerIndex);
        setField(fm, "turnCount", turnCount);
        setField(fm, "hasActionInTurn", false);
        fm.processTurnInactivity();
    }

    private static MatchResult invokeGetMatchResult(FightManager fm) throws Exception {
        Method method = FightManager.class.getDeclaredMethod("getMatchResult");
        method.setAccessible(true);
        return (MatchResult) method.invoke(fm);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
