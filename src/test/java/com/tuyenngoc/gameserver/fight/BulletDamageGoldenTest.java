package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.UFOPet;
import com.tuyenngoc.gameserver.fight.bullet.ChickyBullet;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.lang.reflect.Field;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * Pins the base damage every bullet currently receives from {@link BulletFactory}, so that moving the
 * numbers into a table cannot silently change balance.
 */
class BulletDamageGoldenTest {

    private FightManager fm;
    private BulletManager bm;

    @BeforeEach
    void setUp() throws Exception {
        fm = new FightManager(null, null, null);
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) 500);
        setField(map, "height", (short) 300);
        int[] pixels = new int[500 * 50];
        Arrays.fill(pixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(1, (short) 0, (short) 200, new ImageData(500, 50, pixels), true));
        bm = new BulletManager(fm, map);

        // BigRocKet (bullet 37) chọn mục tiêu ngẫu nhiên ngay trong constructor nên trận phải có ít nhất một user
        User user = new User(null, null);
        user.setUserId(7);
        Player target = new Player(fm, (byte) 0, (short) 300, (short) 180, (short) 24, (short) 24, 1000, 0);
        target.setUser(user);
        fm.getPlayers()[0] = target;
    }

    @ParameterizedTest(name = "character {0} bullet {1}")
    @CsvSource({
            "0,0,280,210,800",
            "14,0,280,210,800",
            "1,1,145,109,135",
            "2,2,100,75,120",
            "14,2,100,75,120",
            "3,9,105,79,210",
            "4,10,107,80,270",
            "14,10,107,80,270",
            "5,11,62,47,170",
            "8,17,108,81,230",
            "6,19,150,113,300",
            "7,21,340,255,800",
            "9,49,410,308,860",
    })
    void characterWeaponDamage(int characterId, int bullId, int normal, int doubleShot, int pow) {
        assertAllDamage(normal, fire(newPlayer(characterId), bullId, false, 1));
        assertAllDamage(doubleShot, fire(newPlayer(characterId), bullId, false, 2));
        assertAllDamage(pow, fire(newPlayer(characterId), bullId, true, 1));
    }

    @Test
    void chickyEggDamage() throws Exception {
        assertEquals(240, eggDamage(fire(newPlayer(6), 19, false, 1)));
        assertEquals(180, eggDamage(fire(newPlayer(6), 19, false, 2)));
        assertEquals(480, eggDamage(fire(newPlayer(6), 19, true, 1)));
    }

    @Test
    void powOverridesDoubleShot() {
        assertAllDamage(800, fire(newPlayer(0), 0, true, 2));
    }

    @ParameterizedTest(name = "item {0} bullet {1}")
    @CsvSource({
            "8,4,600",
            "6,6,200",
            "7,7,500",
            "9,8,300",
            "16,14,500",
            "11,16,200",
            "18,22,500",
            "21,23,200",
            "20,25,500",
            "19,26,200",
            "22,28,200",
            "24,50,1500",
            "26,52,500",
            "29,55,150",
            "30,56,300",
            "31,57,600",
    })
    void itemDamage(int usedItemId, int bullId, int damage) {
        Player player = newPlayer(0);
        player.setUsedItemId((byte) usedItemId);
        assertAllDamage(damage, fire(player, bullId, false, 1));
    }

    @ParameterizedTest(name = "boss {0} bullet {1}")
    @CsvSource({
            "22,8,400",
            "13,8,300",
            "13,14,500",
            "14,35,1500",
            "12,31,1400",
            "11,32,220",
            "13,33,200",
            "15,35,1500",
            "15,37,750",
            "15,40,320",
            "15,41,300",
            "16,42,1400",
            "17,43,420",
            "17,44,150",
            "17,45,700",
            "22,47,520",
    })
    void bossDamage(int characterId, int bullId, int damage) {
        assertAllDamage(damage, fire(newPlayer(characterId), bullId, false, 1));
    }

    @ParameterizedTest(name = "boss {0} item {1} bullet {2}")
    @CsvSource({
            "14,6,6,200",
            "14,7,7,500",
    })
    void bossItemShotDamage(int characterId, int usedItemId, int bullId, int damage) {
        Player boss = newPlayer(characterId);
        boss.setUsedItemId((byte) usedItemId);
        assertAllDamage(damage, fire(boss, bullId, false, 1));
    }

    @Test
    void ufoPetLaserDamage() {
        UFOPet ufoPet = new UFOPet(fm, newPlayer(0), (short) 100, (short) 60);
        assertEquals(600, BulletDamage.BOSS_UFO_PET_LASER.damage());
        assertAllDamage(600, fire(ufoPet, 42, false, 1));
    }

    private Player newPlayer(int characterId) {
        Player player = new Player(fm, (byte) characterId, (short) 100, (short) 180, (short) 24, (short) 24, 1000, 0);
        // Constructor test để damagePercent = 0; đặt 100 để damage bullet đúng bằng damage gốc trong factory
        player.setDamagePercent(100);
        return player;
    }

    private List<Bullet> fire(Player player, int bullId, boolean usePow, int numShoot) {
        player.setUsePow(usePow);
        return BulletFactory.createBullets(bm, player, (byte) bullId, (short) 45, (byte) 20, (byte) 0, (byte) numShoot);
    }

    private static void assertAllDamage(int expected, List<Bullet> bullets) {
        assertFalse(bullets.isEmpty(), "factory returned no bullet");
        for (Bullet bullet : bullets) {
            assertEquals(expected, bullet.getDamage(), "bullId=" + bullet.getBullId());
        }
    }

    private static int eggDamage(List<Bullet> bullets) throws Exception {
        Field field = ChickyBullet.class.getDeclaredField("eggBaseDamage");
        field.setAccessible(true);
        return (int) field.get(bullets.getFirst());
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
