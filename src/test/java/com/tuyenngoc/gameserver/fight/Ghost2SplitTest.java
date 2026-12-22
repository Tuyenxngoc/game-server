package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.Ghost2;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Ghost2SplitTest {

    @Test
    void killingGhost2OnMap39QueuesTwoNewGhost2Bosses() throws Exception {
        FightManager fm = createFightManagerForMap((byte) 39, (short) 800, (short) 400);
        Player killer = createPlayer(fm, 1);

        Ghost2 ghost = new Ghost2(fm, (short) 300, (short) 80, 1400);
        ghost.setDead(true);
        ghost.onKilledBy(killer);

        List<Boss> pending = getPendingBosses(fm);
        assertEquals(2, pending.size());
        for (Boss spawned : pending) {
            assertInstanceOf(Ghost2.class, spawned);
            assertEquals(1400, spawned.getMaxHp());
            assertTrue(spawned.getX() >= 100 && spawned.getX() <= 700);
            assertTrue(spawned.getY() >= 0 && spawned.getY() < 150);
        }

        // Gọi lại onKilledBy trên cùng con boss đã chết không được sinh thêm
        ghost.onKilledBy(killer);
        assertEquals(2, pending.size());
    }

    @Test
    void killingGhost2OnOtherMapDoesNotSpawn() throws Exception {
        FightManager fm = createFightManagerForMap((byte) 38, (short) 800, (short) 400);
        Player killer = createPlayer(fm, 1);

        Ghost2 ghost = new Ghost2(fm, (short) 300, (short) 80, 1400);
        ghost.setDead(true);
        ghost.onKilledBy(killer);

        assertTrue(getPendingBosses(fm).isEmpty());
    }

    @Test
    void killingLastGhost2OnMap39SpawnsTwoBeforeWinCheck() throws Exception {
        FightManager fm = createFightManagerForMap((byte) 39, (short) 800, (short) 400);
        Player player = createPlayer(fm, 1);
        player.setIndex((byte) 0);
        player.setFlying(true);
        fm.getPlayers()[0] = player;

        Ghost2 lastGhost = new Ghost2(fm, (short) 300, (short) 80, 1400);
        lastGhost.setIndex((byte) 8);
        fm.getPlayers()[8] = lastGhost;

        setField(fm, "totalPlayers", 9);
        setField(fm, "playerTurn", 0);
        setField(fm, "isBossTurn", false);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        setField(fm, "hasActionInTurn", true);

        lastGhost.setDead(true);
        lastGhost.onKilledBy(player);

        fm.doNextTurn();

        // 2 con Ghost2 mới phải được spawn trước khi kiểm tra kết thúc trận -> trận vẫn tiếp tục
        assertTrue(fm.getPhase().isInMatch());
        assertEquals(11, fm.getTotalPlayers());
        assertInstanceOf(Ghost2.class, fm.getPlayers()[9]);
        assertInstanceOf(Ghost2.class, fm.getPlayers()[10]);
        assertTrue(getPendingBosses(fm).isEmpty());
    }

    private static FightManager createFightManagerForMap(byte mapId, short width, short height) throws Exception {
        FightManager fm = new FightManager(null, null, null);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 5, mapId, 0, (byte) 1, false, new User[8], new byte[8][]
        );
        setField(fm, "currentMatch", snapshot);
        setField(fm, "startTime", System.currentTimeMillis());
        setField(fm.getFightMapManager(), "width", width);
        setField(fm.getFightMapManager(), "height", height);
        return fm;
    }

    private static Player createPlayer(FightManager fm, int userId) {
        User user = new User(null, null);
        user.setUserId(userId);
        Player player = new Player(fm, (byte) 0, (short) 100, (short) 100, (short) 24, (short) 24, 1000, 0);
        player.setUser(user);
        player.setTeamBlue(true);
        return player;
    }

    @SuppressWarnings("unchecked")
    private static List<Boss> getPendingBosses(FightManager fm) throws Exception {
        Field f = FightManager.class.getDeclaredField("pendingBosses");
        f.setAccessible(true);
        return (List<Boss>) f.get(fm);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }
}
