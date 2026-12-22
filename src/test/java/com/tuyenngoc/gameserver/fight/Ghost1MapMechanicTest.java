package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.concurrent.ScheduledExecutorService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class Ghost1MapMechanicTest {

    @Test
    void greenZoneOnMap38DoublesAngryGain() throws Exception {
        FightManager fm = createFightManagerForMap((byte) 38);
        addSolidTile(fm.getFightMapManager(), 97, (short) 100, (short) 345, 35, 55);
        addSolidTile(fm.getFightMapManager(), 103, (short) 614, (short) 345, 35, 55);

        // Đứng trên vùng đất xanh (brickId = 103) -> tốc độ tức giận x2
        Player inGreenZone = new Player(fm, (byte) 0, (short) 620, (short) 345, (short) 24, (short) 24, 1000, 0);
        inGreenZone.updateAngry(10);
        assertEquals(20, inGreenZone.getAngry());

        // Mất máu cũng được nhân đôi tức giận
        inGreenZone.updateHP(-200); // 200/1000 = 5 pixel -> bình thường +20, vùng xanh +40
        assertEquals(60, inGreenZone.getAngry());

        // Trừ tức giận (dùng Pow) không bị nhân đôi
        inGreenZone.updateAngry(-20);
        assertEquals(40, inGreenZone.getAngry());

        // Đứng trên vùng đất thường (brickId = 97) -> bình thường
        Player onNormalGround = new Player(fm, (byte) 0, (short) 110, (short) 345, (short) 24, (short) 24, 1000, 0);
        onNormalGround.updateAngry(10);
        assertEquals(10, onNormalGround.getAngry());
    }

    @Test
    void greenBrickOnOtherMapDoesNotDoubleAngryGain() throws Exception {
        FightManager fm = createFightManagerForMap((byte) 39);
        addSolidTile(fm.getFightMapManager(), 103, (short) 614, (short) 345, 35, 55);

        Player player = new Player(fm, (byte) 0, (short) 620, (short) 345, (short) 24, (short) 24, 1000, 0);
        player.updateAngry(10);
        assertEquals(10, player.getAngry());
    }

    @Test
    void teleportItemIsBlockedOnMap38() throws Exception {
        FightManager fm = createFightManagerForMap((byte) 38);
        User user = new User(null, null);
        user.setUserId(42);
        Player player = new Player(fm, (byte) 0, (short) 200, (short) 345, (short) 24, (short) 24, 1000, 0);
        player.setUser(user);
        player.setIndex((byte) 0);
        player.resetValueInNewTurn();
        player.setItems(new byte[]{1, 0, 0, 0, 0, 0, 0, 0});

        fm.getPlayers()[0] = player;
        setField(fm, "totalPlayers", 1);
        setField(fm, "playerTurn", 0);
        setField(fm, "isBossTurn", false);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);

        fm.useItem(42, (byte) 1);
        flushLoop(fm);

        assertFalse(player.isItemUsed());
        assertEquals(-1, player.getUsedItemId());
        assertEquals(1, player.getItems()[0]);
    }

    private static FightManager createFightManagerForMap(byte mapId) throws Exception {
        FightManager fm = new FightManager(null, null, null);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 5, mapId, 0, (byte) 1, false, new User[8], new byte[8][]
        );
        setField(fm, "currentMatch", snapshot);
        return fm;
    }

    private static void addSolidTile(FightMapManager map, int brickId, short x, short y, int w, int h) {
        int[] pixels = new int[w * h];
        Arrays.fill(pixels, 0xFF00FF00);
        map.getMapTiles().add(new MapTile(brickId, x, y, new ImageData(w, h, pixels), false));
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static void flushLoop(FightManager fm) throws Exception {
        Field f = FightManager.class.getDeclaredField("fightLoop");
        f.setAccessible(true);
        ScheduledExecutorService loop = (ScheduledExecutorService) f.get(fm);
        loop.submit(() -> {}).get();
    }
}
