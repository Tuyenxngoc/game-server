package com.teamobi.mobiarmy2.fight;

import com.teamobi.mobiarmy2.app.ApplicationContext;
import com.teamobi.mobiarmy2.constant.GameConstants;
import com.teamobi.mobiarmy2.entity.ArmyMap;
import com.teamobi.mobiarmy2.entity.Room;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.fight.boss.BigBoom;
import com.teamobi.mobiarmy2.fight.boss.Ghost;
import com.teamobi.mobiarmy2.fight.boss.Robot;
import com.teamobi.mobiarmy2.fight.boss.RobotSpider;
import com.teamobi.mobiarmy2.fight.boss.TRex;
import com.teamobi.mobiarmy2.fight.boss.UFO;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.server.MapManager;
import com.teamobi.mobiarmy2.server.RoomManager;
import com.teamobi.mobiarmy2.service.ClanService;
import com.teamobi.mobiarmy2.util.Utils;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class IceFortressMapTest {

    @Test
    void mapBinaryLoadsCleanlyAndAllSpawnPointsHaveSolidGround() {
        byte[] data = Utils.getFile(GameConstants.MAP_PATH + "/51_Boss_PhaoDaiBang.map");
        assertNotNull(data, "51_Boss_PhaoDaiBang.map must exist");

        ArmyMap armyMap = new ArmyMap();
        armyMap.setId(FightManager.ICE_FORTRESS_MAP_ID);
        armyMap.setName("Pháo đài băng");
        armyMap.setFileName("51_Boss_PhaoDaiBang.map");
        armyMap.setData(data);
        MapManager.addMap(armyMap);

        FightMapManager mapManager = new FightMapManager();
        mapManager.loadMapId(FightManager.ICE_FORTRESS_MAP_ID);

        assertEquals(1000, mapManager.getWidth());
        assertEquals(500, mapManager.getHeight());
        assertEquals(86, mapManager.getMapTiles().size());
        assertTrue(mapManager.getMapTiles().size() <= 127, "Tile count must fit signed byte for client");

        List<short[]> positions = mapManager.getRandomPlayerPositions(8);
        assertEquals(8, positions.size());
        for (short[] pos : positions) {
            boolean foundGround = false;
            for (int dy = 0; dy <= 25; dy++) {
                if (mapManager.isCollision(pos[0], (short) (pos[1] + dy))) {
                    foundGround = true;
                    break;
                }
            }
            assertTrue(foundGround, "Spawn point (" + pos[0] + "," + pos[1] + ") must have solid ice beneath it");
        }

        // Verify all ground boss spawn points have solid ground directly beneath them
        short[][] groundBossSpawns = {
                {640, 410}, {810, 410}, {780, 285}, {880, 285}, {500, 250}, {720, 410}, {660, 410}
        };
        for (short[] pos : groundBossSpawns) {
            boolean foundGround = false;
            for (int dy = 0; dy <= 25; dy++) {
                if (mapManager.isCollision(pos[0], (short) (pos[1] + dy))) {
                    foundGround = true;
                    break;
                }
            }
            assertTrue(foundGround, "Boss spawn (" + pos[0] + "," + pos[1] + ") must have solid ice beneath it");
        }
    }

    @Test
    void roomManagerRegistersIceFortressAndContinuousRoom() {
        assertEquals(RoomManager.BOSS_ROOM_MAP_ID.length, RoomManager.BOSS_ROOM_BOSS_ID.length);
        assertEquals(RoomManager.BOSS_ROOM_NAME.length, RoomManager.BOSS_ROOM_MAP_LIMIT.length);
        assertEquals(40, RoomManager.BOSS_ROOM_MAP_ID[10]);

        ApplicationContext ctx = ApplicationContext.getInstance();
        ctx.registerBean(MessageSender.class, new MessageSender(null));
        ctx.registerBean(ClanService.class, new ClanService(null, null, null));
        try {
            RoomManager rm = new RoomManager();
            rm.init();

            int iceRoomIndex = rm.getStartMapBoss() + 8;
            Room iceRoom = rm.getRooms()[iceRoomIndex];
            assertEquals(40, iceRoom.getMapId());
            assertFalse(iceRoom.isContinuous());

            int continuousRoomIndex = rm.getStartMapBoss() + RoomManager.BOSS_ROOM_NAME.length - 1;
            assertTrue(rm.getRooms()[continuousRoomIndex].isContinuous());
        } finally {
            ctx.clearDependencies();
        }
    }

    @Test
    void iceFortressProgressesThroughAllThreeWavesThenWins() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 5, FightManager.ICE_FORTRESS_MAP_ID, 0, (byte) 2, false, new User[8], new byte[8][]
        );
        setField(fm, "currentMatch", snapshot);
        setField(fm, "startTime", System.currentTimeMillis());

        Player player = new Player(fm, (byte) 0, (short) 100, (short) 410, (short) 24, (short) 24, 1000, 0);
        player.setIndex((byte) 0);
        player.setFlying(true);
        player.setTeamBlue(true);
        fm.getPlayers()[0] = player;

        setField(fm, "totalPlayers", 8);
        setField(fm, "playerTurn", 0);
        setField(fm, "isBossTurn", false);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);
        setField(fm, "hasActionInTurn", true);

        // Wave 1: BigBoom + RobotSpider
        invokeNoArg(fm, "initMapBosses");
        assertEquals(1, fm.getBossWave());
        List<Boss> wave1 = aliveBosses(fm);
        assertTrue(wave1.stream().anyMatch(b -> b instanceof BigBoom));
        assertTrue(wave1.stream().anyMatch(b -> b instanceof RobotSpider));

        // Kill Wave 1 -> Wave 2 (Robot + UFO)
        wave1.forEach(b -> b.setDead(true));
        fm.doNextTurn();
        assertTrue(fm.getPhase().isInMatch());
        assertEquals(2, fm.getBossWave());
        List<Boss> wave2 = aliveBosses(fm);
        assertTrue(wave2.stream().anyMatch(b -> b instanceof Robot));
        assertTrue(wave2.stream().anyMatch(b -> b instanceof UFO));

        // Kill Wave 2 -> Wave 3 (TRex + Ghost)
        wave2.forEach(b -> b.setDead(true));
        fm.doNextTurn();
        assertTrue(fm.getPhase().isInMatch());
        assertEquals(3, fm.getBossWave());
        List<Boss> wave3 = aliveBosses(fm);
        assertTrue(wave3.stream().anyMatch(b -> b instanceof TRex));
        assertTrue(wave3.stream().anyMatch(b -> b instanceof Ghost));

        // Kill Wave 3 -> Match ends with BLUE_WIN
        wave3.forEach(b -> b.setDead(true));
        Method getMatchResult = FightManager.class.getDeclaredMethod("getMatchResult");
        getMatchResult.setAccessible(true);
        Object result = getMatchResult.invoke(fm);
        assertNotNull(result);
        assertEquals("BLUE_WIN", result.toString());
    }

    private static List<Boss> aliveBosses(FightManager fm) {
        List<Boss> list = new ArrayList<>();
        for (int i = 8; i < fm.getTotalPlayers(); i++) {
            if (fm.getPlayers()[i] instanceof Boss boss && !boss.isDead()) {
                list.add(boss);
            }
        }
        return list;
    }

    private static void invokeNoArg(Object target, String methodName) throws Exception {
        Method m = target.getClass().getDeclaredMethod(methodName);
        m.setAccessible(true);
        m.invoke(target);
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }
}
