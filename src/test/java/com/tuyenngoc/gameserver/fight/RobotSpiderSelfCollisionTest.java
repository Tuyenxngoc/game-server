package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.boss.RobotSpider;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RobotSpiderSelfCollisionTest {

    @Test
    void robotSpiderShotsClearOwnHitboxWithoutSelfDamage() throws Exception {
        FightManager fm = createOpenArenaFightManager();
        Player target = new Player(fm, (byte) 0, (short) 200, (short) 300, (short) 24, (short) 24, 1000, 0);
        target.setIndex((byte) 0);
        target.setTeamBlue(true);
        fm.getPlayers()[0] = target;

        RobotSpider spider = new RobotSpider(fm, (short) 700, (short) 300, 1400);
        spider.setIndex((byte) 8);
        fm.getPlayers()[8] = spider;
        setField(fm, "totalPlayers", 9);

        BulletManager bm = (BulletManager) getField(fm, "bulletManager");

        // Test Rocket (33), Laser (14), and SpiderWeb (8) across upward/horizontal angles (including low force)
        byte[] bulletIds = {33, 14, 8};
        short[] angles = {135, 150, 175, 45, 10};
        byte[] forces = {10, 20};

        for (byte bullId : bulletIds) {
            for (short angle : angles) {
                for (byte force : forces) {
                    bm.resetBullets();
                    bm.addShoot(spider, bullId, angle, force, (byte) 0, (byte) 1);
                    bm.updateBullets();

                    assertEquals(1400, spider.getHp(),
                            "RobotSpider must not self-damage on bullId=" + bullId + " angle=" + angle + " force=" + force);
                    Bullet fired = bm.getBullets().getFirst();
                    assertTrue(fired.isHasExitedShooter(),
                            "Bullet must exit RobotSpider hitbox on bullId=" + bullId + " angle=" + angle + " force=" + force);
                    assertTrue(fired.getTrajectory().size() > 2,
                            "Bullet must travel past spawn point instead of exploding immediately on bullId=" + bullId);
                }
            }
        }
    }

    @Test
    void shotReturningUnderGravityStillHitsShooterAfterExiting() throws Exception {
        FightManager fm = createOpenArenaFightManager();
        Player shooter = new Player(fm, (byte) 0, (short) 500, (short) 300, (short) 24, (short) 24, 1000, 0);
        shooter.setIndex((byte) 0);
        shooter.setTeamBlue(true);
        shooter.setDamagePercent(100);
        fm.getPlayers()[0] = shooter;
        setField(fm, "totalPlayers", 1);

        BulletManager bm = (BulletManager) getField(fm, "bulletManager");
        bm.resetBullets();
        // Shoot straight up (angle=90, wind=0) -> exits shooter, peaks, falls straight back onto shooter
        bm.addShoot(shooter, (byte) 0, (short) 90, (byte) 15, (byte) 0, (byte) 1);
        bm.updateBullets();

        Bullet fired = bm.getBullets().getFirst();
        assertTrue(fired.isHasExitedShooter());
        assertTrue(shooter.getHp() < 1000, "Bullet falling straight back onto shooter must still deal damage");
    }

    private static FightManager createOpenArenaFightManager() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        MatchStartSnapshot snapshot = new MatchStartSnapshot(
                1L, (byte) 5, (byte) 32, 0, (byte) 1, false, new User[8], new byte[8][]
        );
        setField(fm, "currentMatch", snapshot);
        setField(fm, "windX", (byte) 0);
        setField(fm, "windY", (byte) 0);
        setField(fm.getFightMapManager(), "width", (short) 1050);
        setField(fm.getFightMapManager(), "height", (short) 520);
        return fm;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        f.set(target, value);
    }

    private static Object getField(Object target, String name) throws Exception {
        Field f = target.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(target);
    }
}
