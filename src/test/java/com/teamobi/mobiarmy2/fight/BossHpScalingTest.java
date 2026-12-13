package com.teamobi.mobiarmy2.fight;

import com.teamobi.mobiarmy2.entity.Equipment;
import com.teamobi.mobiarmy2.entity.EquipmentChest;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.fight.boss.Balloon;
import com.teamobi.mobiarmy2.fight.boss.BalloonFanBack;
import com.teamobi.mobiarmy2.fight.boss.BalloonGun;
import com.teamobi.mobiarmy2.fight.boss.BalloonGunBig;
import com.teamobi.mobiarmy2.fight.boss.BigBoom;
import com.teamobi.mobiarmy2.fight.boss.Robot;
import com.teamobi.mobiarmy2.fight.boss.TRex;
import com.teamobi.mobiarmy2.fight.boss.UFO;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BossHpScalingTest {

    @Test
    void calculateBossHpMultiplierFollowsFormulaAndCapsAtMax() {
        assertEquals(1.0, FightManager.calculateBossHpMultiplier(-10.0), 1e-6);
        assertEquals(1.0, FightManager.calculateBossHpMultiplier(0.0), 1e-6);
        assertEquals(1.5, FightManager.calculateBossHpMultiplier(50.0), 1e-6);
        assertEquals(2.0, FightManager.calculateBossHpMultiplier(100.0), 1e-6);
        assertEquals(2.5, FightManager.calculateBossHpMultiplier(150.0), 1e-6);
        assertEquals(4.0, FightManager.calculateBossHpMultiplier(300.0), 1e-6);
        assertEquals(7.0, FightManager.calculateBossHpMultiplier(600.0), 1e-6);
        assertEquals(FightManager.BOSS_HP_MAX_MULTIPLIER, FightManager.calculateBossHpMultiplier(1100.0), 1e-6);
        assertEquals(FightManager.BOSS_HP_MAX_MULTIPLIER, FightManager.calculateBossHpMultiplier(5000.0), 1e-6);
    }

    @Test
    void initMapBossesScalesTRexAndBigBoomByRoomAverageUpgradePoints() throws Exception {
        FightManager fm = createBossMatch((byte) 34, (byte) 2, new short[][]{
                {100, 100, 0, 0, 0},   // 200 điểm
                {50, 50, 0, 0, 0}      // 100 điểm -> trung bình 150 điểm -> x2.5
        });

        invokeNoArg(fm, "initMapBosses");

        assertEquals(150.0, fm.calculateRoomAverageUpgradePoints(), 1e-6);
        assertEquals(2.5, fm.getBossHpMultiplier(), 1e-6);

        List<Boss> bosses = spawnedBosses(fm);
        TRex tRex = bosses.stream()
                .filter(TRex.class::isInstance)
                .map(TRex.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(20000, tRex.getMaxHp());
        assertEquals(20000, tRex.getHp());

        List<BigBoom> booms = bosses.stream()
                .filter(BigBoom.class::isInstance)
                .map(BigBoom.class::cast)
                .toList();
        assertTrue(booms.size() > 0);
        for (BigBoom boom : booms) {
            assertEquals(1500, boom.getMaxHp());
        }
    }

    @Test
    void initMapBossesHandlesHighMultiplierWithoutShortOverflow() throws Exception {
        // Trung bình 2000 điểm -> chạm trần x12.0 -> T-Rex 8000 * 12 = 96000 (> Short.MAX_VALUE 32767)
        FightManager fm = createBossMatch((byte) 34, (byte) 1, new short[][]{
                {500, 500, 400, 300, 300}
        });

        invokeNoArg(fm, "initMapBosses");

        assertEquals(FightManager.BOSS_HP_MAX_MULTIPLIER, fm.getBossHpMultiplier(), 1e-6);
        TRex tRex = spawnedBosses(fm).stream()
                .filter(TRex.class::isInstance)
                .map(TRex.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(96000, tRex.getMaxHp());
        assertEquals(96000, tRex.getHp());
    }

    @Test
    void equippedItemsDoNotIncreaseBossHp() throws Exception {
        // Nhân vật Lv 0 (0 điểm nâng cấp), dù mặc trang bị kim cương mạnh thì máu boss vẫn giữ x1.0
        FightManager fm = createBossMatch((byte) 34, (byte) 1, new short[][]{
                {0, 0, 0, 0, 0}
        });
        User user = fm.getPlayers()[0].getUser();
        Equipment activeTemplate = new Equipment();
        activeTemplate.setExpirationDays((byte) 30);

        EquipmentChest activeDiamond = new EquipmentChest();
        activeDiamond.setEquipment(activeTemplate);
        activeDiamond.setPurchaseDate(LocalDateTime.now());
        activeDiamond.setAddPoints(new byte[]{50, 50, 50, 50, 50});
        activeDiamond.setAddPercents(new byte[]{50, 50, 50, 50, 50});

        EquipmentChest[][] equips = new EquipmentChest[10][5];
        equips[0][0] = activeDiamond;
        user.setCharacterEquips(equips);

        invokeNoArg(fm, "initMapBosses");

        assertEquals(0.0, fm.calculateRoomAverageUpgradePoints(), 1e-6);
        assertEquals(1.0, fm.getBossHpMultiplier(), 1e-6);
        TRex tRex = spawnedBosses(fm).stream()
                .filter(TRex.class::isInstance)
                .map(TRex.class::cast)
                .findFirst()
                .orElseThrow();
        assertEquals(8000, tRex.getMaxHp());
    }

    @Test
    void balloonBodyStaysOneHpWhilePartsScaleCorrectly() throws Exception {
        // 50 điểm -> x1.5
        FightManager fm = createBossMatch((byte) 36, (byte) 1, new short[][]{
                {0, 50, 0, 0, 0}
        });

        invokeNoArg(fm, "initMapBosses");

        List<Boss> bosses = spawnedBosses(fm);
        Balloon balloon = bosses.stream().filter(Balloon.class::isInstance).map(Balloon.class::cast).findFirst().orElseThrow();
        BalloonGun gun = bosses.stream().filter(BalloonGun.class::isInstance).map(BalloonGun.class::cast).findFirst().orElseThrow();
        BalloonGunBig gunBig = bosses.stream().filter(BalloonGunBig.class::isInstance).map(BalloonGunBig.class::cast).findFirst().orElseThrow();
        BalloonFanBack fan = bosses.stream().filter(BalloonFanBack.class::isInstance).map(BalloonFanBack.class::cast).findFirst().orElseThrow();

        assertEquals(1, balloon.getMaxHp());
        assertEquals(4350, gun.getMaxHp());
        assertEquals(5550, gunBig.getMaxHp());
        assertEquals(2475, fan.getMaxHp());
    }

    @Test
    void laterWavesInIceFortressUseSameMatchBossHpMultiplier() throws Exception {
        // 100 điểm -> x2.0
        FightManager fm = createBossMatch(FightManager.ICE_FORTRESS_MAP_ID, (byte) 2, new short[][]{
                {50, 50, 0, 0, 0},
                {100, 0, 0, 0, 0}
        });

        invokeNoArg(fm, "initMapBosses");
        for (Boss boss : spawnedBosses(fm)) {
            boss.setDead(true);
        }

        invokeNoArg(fm, "maybeSpawnNextBossWave");
        List<Boss> aliveWave2 = spawnedBosses(fm).stream().filter(b -> !b.isDead()).toList();
        Robot robot = aliveWave2.stream().filter(Robot.class::isInstance).map(Robot.class::cast).findFirst().orElseThrow();
        UFO ufo = aliveWave2.stream().filter(UFO.class::isInstance).map(UFO.class::cast).findFirst().orElseThrow();

        assertEquals(4800, robot.getMaxHp());
        assertEquals(3200, ufo.getMaxHp());
    }

    private FightManager createBossMatch(byte mapId, byte playerCount, short[][] addedPointsPerPlayer) throws Exception {
        FightManager fm = new FightManager(null, null, null);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 5, mapId, 0, playerCount, false, new User[8], new byte[8][]
        );
        setField(fm, "currentMatch", snapshot);
        setField(fm, "totalPlayers", 8);

        for (int i = 0; i < addedPointsPerPlayer.length; i++) {
            User user = createUserWithAddedPoints(addedPointsPerPlayer[i]);
            Player player = new Player(fm, (byte) 0, (short) (100 + i * 30), (short) 400, (short) 24, (short) 24, 1000, 0);
            player.setUser(user);
            player.setIndex((byte) i);
            player.setTeamBlue(true);
            fm.getPlayers()[i] = player;
        }
        return fm;
    }

    private User createUserWithAddedPoints(short[] addedPoints) {
        User user = new User(null, null);
        short[][] allCharPoints = new short[10][5];
        System.arraycopy(addedPoints, 0, allCharPoints[0], 0, Math.min(addedPoints.length, 5));
        user.setAddedPoints(allCharPoints);
        user.setActiveCharacterId((byte) 0);
        return user;
    }

    private static List<Boss> spawnedBosses(FightManager fm) {
        List<Boss> result = new ArrayList<>();
        Player[] players = fm.getPlayers();
        for (int i = 8; i < fm.getTotalPlayers(); i++) {
            if (players[i] instanceof Boss boss) {
                result.add(boss);
            }
        }
        return result;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }

    private static void invokeNoArg(Object target, String name) throws Exception {
        Method method = target.getClass().getDeclaredMethod(name);
        method.setAccessible(true);
        method.invoke(target);
    }
}
