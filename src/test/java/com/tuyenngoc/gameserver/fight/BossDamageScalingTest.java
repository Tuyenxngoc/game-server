package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.entity.Equipment;
import com.tuyenngoc.gameserver.entity.EquipmentChest;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.FightManager;
import com.tuyenngoc.gameserver.fight.MatchStartSnapshot;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.boss.TRex;
import com.tuyenngoc.gameserver.fight.boss.UFOPet;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BossDamageScalingTest {

    // 200 điểm HP + 200 điểm phòng thủ -> 3000 HP, defense 2000 -> máu hiệu dụng 3600 -> x2.82
    private static final short[] STRONG = {200, 0, 200, 0, 0};
    // Điểm mặc định sau khi reset: 10 điểm phòng thủ -> defense 100 -> máu hiệu dụng 1010 -> x1.007
    private static final short[] FRESH = {0, 0, 10, 10, 10};

    @Test
    void multiplierFollowsEffectiveHpAndIsClamped() {
        assertEquals(1.0, FightManager.calculateBossDamageMultiplier(0), 1e-6);
        assertEquals(1.0, FightManager.calculateBossDamageMultiplier(800), 1e-6);
        assertEquals(1.0, FightManager.calculateBossDamageMultiplier(1000), 1e-6);
        assertEquals(1.7, FightManager.calculateBossDamageMultiplier(2000), 1e-6);
        assertEquals(2.82, FightManager.calculateBossDamageMultiplier(3600), 1e-6);
        assertEquals(FightManager.BOSS_DAMAGE_MAX_MULTIPLIER, FightManager.calculateBossDamageMultiplier(9000), 1e-6);
    }

    @Test
    void effectiveHpComesFromHpAndDefensePoints() throws Exception {
        FightManager fm = createBossMatch((byte) 34, STRONG, new short[]{0, 0, 0, 0, 0});
        assertEquals(2300.0, fm.calculateRoomAverageEffectiveHp(), 1e-6);
    }

    @Test
    void initMapBossesGivesEveryBossTheSameRaisedDamage() throws Exception {
        FightManager fm = createBossMatch((byte) 34, STRONG, STRONG);

        invokeNoArg(fm, "initMapBosses");

        assertEquals(2.82, fm.getBossDamageMultiplier(), 1e-6);
        List<Boss> bosses = spawnedBosses(fm);
        assertTrue(bosses.stream().anyMatch(TRex.class::isInstance));
        for (Boss boss : bosses) {
            assertEquals(282, boss.getDamagePercent(), boss.getClass().getSimpleName());
        }
    }

    @Test
    void freshPlayersKeepNearlyBaseBossDamage() throws Exception {
        FightManager fm = createBossMatch((byte) 34, FRESH);

        invokeNoArg(fm, "initMapBosses");

        for (Boss boss : spawnedBosses(fm)) {
            assertEquals(101, boss.getDamagePercent());
        }
    }

    @Test
    void equipmentDoesNotRaiseBossDamage() throws Exception {
        FightManager fm = createBossMatch((byte) 34, FRESH);
        EquipmentChest diamond = new EquipmentChest();
        Equipment template = new Equipment();
        template.setExpirationDays((byte) 30);
        diamond.setEquipment(template);
        diamond.setPurchaseDate(LocalDateTime.now());
        diamond.setAddPoints(new byte[]{50, 50, 50, 50, 50});
        diamond.setAddPercents(new byte[]{50, 50, 50, 50, 50});
        EquipmentChest[][] equips = new EquipmentChest[10][5];
        equips[0][0] = diamond;
        fm.getPlayers()[0].getUser().setCharacterEquips(equips);

        invokeNoArg(fm, "initMapBosses");

        assertEquals(1010.0, fm.calculateRoomAverageEffectiveHp(), 1e-6);
        for (Boss boss : spawnedBosses(fm)) {
            assertEquals(101, boss.getDamagePercent());
        }
    }

    @Test
    void ufoPetSummonedByPlayerIsNotScaled() throws Exception {
        FightManager fm = createBossMatch((byte) 34, STRONG);
        invokeNoArg(fm, "initMapBosses");

        UFOPet pet = new UFOPet(fm, fm.getPlayers()[0], (short) 140, (short) 0);
        Method spawn = FightManager.class.getDeclaredMethod("spawnBosses", List.class);
        spawn.setAccessible(true);
        spawn.invoke(fm, List.of(pet));

        assertEquals(100, pet.getDamagePercent());
    }

    @Test
    void scaleDamageUsesBossDamagePercent() {
        Boss boss = new TRex(null, (short) 0, (short) 0, 8000);
        boss.setDamagePercent(250);
        assertEquals(1000, boss.scaleDamage(400));
    }

    private FightManager createBossMatch(byte mapId, short[]... addedPointsPerPlayer) throws Exception {
        FightManager fm = new FightManager(null, null, null);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 5, mapId, 0, (byte) addedPointsPerPlayer.length, false, new User[8], new byte[8][]
        );
        setField(fm, "currentMatch", snapshot);
        setField(fm, "totalPlayers", 8);

        for (int i = 0; i < addedPointsPerPlayer.length; i++) {
            User user = new User(null, null);
            short[][] allCharPoints = new short[10][5];
            allCharPoints[0] = addedPointsPerPlayer[i].clone();
            user.setAddedPoints(allCharPoints);
            user.setActiveCharacterId((byte) 0);
            Player player = new Player(fm, (byte) 0, (short) (100 + i * 30), (short) 400, (short) 24, (short) 24, 1000, 0);
            player.setUser(user);
            player.setIndex((byte) i);
            player.setTeamBlue(true);
            fm.getPlayers()[i] = player;
        }
        return fm;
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
