package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.aim.*;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AimSolverTest {

    private static final int MAP_W = 1200;
    private static final int MAP_H = 600;
    private static final TerrainCollider NO_TERRAIN = (x, y) -> false;

    private static AimRequest baseRequest(
            int shooterX, int shooterY,
            int targetX, int targetY,
            int halfW, int halfH,
            int windX, int windY,
            TerrainCollider collider,
            boolean pierceTerrain) {
        return AimRequest.builder()
                .shooter(shooterX, shooterY)
                .target(targetX, targetY, halfW, halfH)
                .wind(windX, windY)
                .terrain(collider, pierceTerrain)
                .mapSize(MAP_W, MAP_H)
                .build();
    }

    private static void assertSolutionHits(AimRequest req, BulletProfile profile, ShotSolution sol) {
        assertNotNull(sol, "Expected a valid shot solution");
        assertTrue(sol.force() >= req.minForce() && sol.force() <= req.maxForce(),
                "Force out of bounds: " + sol.force());

        SimResult verify = profile.simulator().simulate(req, profile, sol.angle(), sol.force(), sol.force2());
        assertTrue(verify.hit(), "Verified simulation must hit target");
        assertFalse(verify.blockedByTerrain(), "Verified simulation must not be blocked");
        assertTrue(Math.abs(verify.hitX() - req.targetX()) <= req.targetHalfW(), "Hit X must be inside target box");
        assertTrue(Math.abs(verify.hitY() - req.targetY()) <= req.targetHalfH(), "Hit Y must be inside target box");
    }

    @Test
    void testFlatGroundNoWindRightAndLeft() {
        BulletProfile gun0 = BulletProfile.forCharacter(0, false);

        AimRequest rightReq = baseRequest(200, 400, 650, 400, 12, 12, 0, 0, NO_TERRAIN, false);
        ShotSolution rightSol = AimSolver.solveExact(rightReq, gun0);
        assertSolutionHits(rightReq, gun0, rightSol);
        assertTrue(rightSol.angle() < 90 || rightSol.angle() > 270, "Shooting right should use right-facing angle");

        AimRequest leftReq = baseRequest(850, 400, 320, 400, 12, 12, 0, 0, NO_TERRAIN, false);
        ShotSolution leftSol = AimSolver.solveExact(leftReq, gun0);
        assertSolutionHits(leftReq, gun0, leftSol);
        assertTrue(leftSol.angle() > 90 && leftSol.angle() < 270, "Shooting left should use left-facing angle");
    }

    @Test
    void testElevatedAndLowerTargets() {
        BulletProfile gun4 = BulletProfile.forCharacter(4, false);

        AimRequest highReq = baseRequest(200, 450, 520, 200, 12, 12, 0, 0, NO_TERRAIN, false);
        assertSolutionHits(highReq, gun4, AimSolver.solveExact(highReq, gun4));

        AimRequest lowReq = baseRequest(200, 150, 480, 500, 12, 12, 0, 0, NO_TERRAIN, false);
        assertSolutionHits(lowReq, gun4, AimSolver.solveExact(lowReq, gun4));
    }

    @Test
    void testStrongHeadwindTailwindAndVerticalWind() {
        BulletProfile gun0 = BulletProfile.forCharacter(0, false);

        AimRequest headwindReq = baseRequest(200, 400, 500, 400, 12, 12, -40, 0, NO_TERRAIN, false);
        assertSolutionHits(headwindReq, gun0, AimSolver.solveExact(headwindReq, gun0));

        AimRequest tailwindUpReq = baseRequest(200, 400, 750, 380, 12, 12, 35, -20, NO_TERRAIN, false);
        assertSolutionHits(tailwindUpReq, gun0, AimSolver.solveExact(tailwindUpReq, gun0));
    }

    @Test
    void testObstacleAvoidanceHighWall() {
        BulletProfile gun0 = BulletProfile.forCharacter(0, false);
        TerrainCollider wall = (x, y) -> x >= 380 && x <= 410 && y >= 220;

        AimRequest req = baseRequest(220, 420, 560, 420, 12, 12, 0, 0, wall, false);
        ShotSolution sol = AimSolver.solveExact(req, gun0);
        assertSolutionHits(req, gun0, sol);
        assertTrue(sol.angle() >= 45 && sol.angle() <= 89, "Must shoot high arc over the wall");
    }

    @Test
    void testPierceTerrainIgnoresWall() {
        BulletProfile gun0 = BulletProfile.forCharacter(0, false);
        TerrainCollider fullWall = (x, y) -> x >= 380 && x <= 410;

        AimRequest blockedReq = baseRequest(220, 420, 560, 420, 12, 12, 0, 0, fullWall, false);
        assertNull(AimSolver.solveExact(blockedReq, gun0), "Non-piercing shot must not pass through full vertical wall");

        AimRequest piercingReq = baseRequest(220, 420, 560, 420, 12, 12, 0, 0, fullWall, true);
        assertSolutionHits(piercingReq, gun0, AimSolver.solveExact(piercingReq, gun0));
    }

    @Test
    void testUnreachableOutOfRangeReturnsNull() {
        BulletProfile heavyGun = BulletProfile.parabolic(0, 150);
        AimRequest req = AimRequest.builder()
                .shooter(100, 400)
                .target(3500, 400, 12, 12)
                .terrain(NO_TERRAIN, false)
                .mapSize(4000, MAP_H)
                .build();
        assertNull(AimSolver.solveExact(req, heavyGun), "Target far beyond max force range must return null");
    }

    @Test
    void testAllCharactersProduceExactHits() {
        AimRequest req = baseRequest(200, 400, 540, 370, 12, 12, 12, -5, NO_TERRAIN, false);
        for (int characterId = 0; characterId <= 9; characterId++) {
            BulletProfile profile = BulletProfile.forCharacter(characterId, false);
            assertSolutionHits(req, profile, AimSolver.solveExact(req, profile));
        }

        BulletProfile gun9Training = BulletProfile.forCharacter(9, true);
        assertSolutionHits(req, gun9Training, AimSolver.solveExact(req, gun9Training));
    }

    @Test
    void testMatchesRealServerBulletFactoryWithWindAndWall() {
        short shooterX = 220;
        short shooterY = 420;
        short targetX = 560;
        short targetY = 420;
        byte windX = -18;
        byte windY = 12;

        FightMapManager map = new FightMapManager() {
            @Override
            public short getWidth() {
                return MAP_W;
            }

            @Override
            public short getHeight() {
                return MAP_H;
            }
        };
        int wallW = 30;
        int wallH = 380;
        int[] wallPixels = new int[wallW * wallH];
        Arrays.fill(wallPixels, 0xff000000);
        map.addNewTiles(new MapTile(-1, (short) 380, (short) 220, new ImageData(wallW, wallH, wallPixels), false));

        Player[] players = new Player[2];
        IFightBase fight = createStubFight(map, players, windX, windY);

        Player shooter = new Player(fight, (byte) 0, shooterX, shooterY, (short) 24, (short) 24, 1000, 0);
        Player target = new Player(fight, (byte) 0, targetX, targetY, (short) 24, (short) 24, 1000, 0);
        players[0] = shooter;
        players[1] = target;

        BulletProfile gun0 = BulletProfile.forBulletId(0, false);
        AimRequest req = AimRequest.builder()
                .shooter(shooterX, shooterY)
                .target(targetX, targetY - 12, 11, 11)
                .wind(windX, windY)
                .terrain((px, py) -> map.isCollision((short) px, (short) py), false)
                .mapSize(MAP_W, MAP_H)
                .build();

        ShotSolution sol = AimSolver.solveExact(req, gun0);
        assertNotNull(sol, "Solver must find an arc over the wall under wind");

        BulletManager manager = new BulletManager(fight, map);
        List<Bullet> bullets = BulletFactory.createBullets(
                manager, shooter, (byte) 0, (short) sol.angle(), (byte) sol.force(), (byte) 0, (byte) 1);
        assertEquals(1, bullets.size());
        Bullet bullet = bullets.getFirst();
        bullet.setCanCollide(false);
        manager.addBullet(bullet);
        manager.updateBullets();

        assertTrue(target.isCollision(bullet.getX(), bullet.getY()),
                "Real server Bullet must collide with target hitbox at (" + bullet.getX() + "," + bullet.getY() + ")");
        assertTrue(Math.abs(sol.hitX() - bullet.getX()) <= 1, "Hit X must match AimSolver within 1px hitbox margin");
        assertTrue(Math.abs(sol.hitY() - bullet.getY()) <= 1, "Hit Y must match AimSolver within 1px hitbox margin");
    }

    @Test
    void testTRexBulletProfileMatchesBulletFactoryOffset() {
        short trexX = 886;
        short trexY = 428;
        short targetX = 320;
        short targetY = 428;
        byte windX = 15;
        byte windY = -10;

        FightMapManager map = new FightMapManager() {
            @Override
            public short getWidth() {
                return MAP_W;
            }

            @Override
            public short getHeight() {
                return MAP_H;
            }
        };

        Player[] players = new Player[2];
        IFightBase fight = createStubFight(map, players, windX, windY);

        Player trex = new Player(fight, (byte) 15, trexX, trexY, (short) 45, (short) 50, 15000, 0);
        Player target = new Player(fight, (byte) 0, targetX, targetY, (short) 24, (short) 24, 1000, 0);
        players[0] = trex;
        players[1] = target;

        BulletProfile trexLaser = BulletProfile.forBulletId(40, false);
        AimRequest req = AimRequest.builder()
                .shooter(trexX, trexY)
                .target(targetX, targetY - 12, 12, 12)
                .wind(windX, windY)
                .terrain(NO_TERRAIN, false)
                .mapSize(MAP_W, MAP_H)
                .forceRange(5, AimRequest.DEFAULT_MAX_FORCE)
                .build();

        ShotSolution sol = AimSolver.solveExact(req, trexLaser);
        assertNotNull(sol, "T-Rex laser must find a valid shot");

        BulletManager manager = new BulletManager(fight, map);
        List<Bullet> bullets = BulletFactory.createBullets(
                manager, trex, (byte) 40, (short) sol.angle(), (byte) sol.force(), (byte) 0, (byte) 1);
        assertEquals(1, bullets.size());
        Bullet bullet = bullets.getFirst();
        bullet.setCanCollide(false);
        manager.addBullet(bullet);
        manager.updateBullets();

        assertTrue(target.isCollision(bullet.getX(), bullet.getY()),
                "T-Rex bullet from BulletFactory must hit target hitbox");
        assertTrue(Math.abs(sol.hitX() - bullet.getX()) <= 1,
                "T-Rex Hit X must match AimSolver within half-open hitbox boundary");
        assertTrue(Math.abs(sol.hitY() - bullet.getY()) <= 1,
                "T-Rex Hit Y must match AimSolver within half-open hitbox boundary");
    }

    @Test
    void testTazranMatchesRealBulletFactory() {
        assertCharacterHitsWithRealBulletFactory(7, 21, 200, 400, 480, 390, 12, -5, true);
        // Trường hợp bắn vòng boomerang ở cự ly gần bên trái
        assertCharacterHitsWithRealBulletFactory(7, 21, 600, 400, 520, 400, 0, 0, true);
    }

    @Test
    void testMagentaMatchesRealBulletFactory() {
        // Stub IFightBase không phải FightManager nên BulletFactory dùng trainingMode = true
        assertCharacterHitsWithRealBulletFactory(9, 49, 200, 420, 580, 410, -15, 8, true);
        assertCharacterHitsWithRealBulletFactory(9, 49, 800, 420, 420, 380, 10, -5, true);
    }

    @Test
    void testChickyMatchesRealBulletFactory() {
        ShotSolution sol = assertCharacterHitsWithRealBulletFactory(6, 19, 200, 420, 560, 420, 10, 0, true);
        assertTrue(sol.force2() >= TwoStageSimulator.MIN_FORCE2 && sol.force2() <= TwoStageSimulator.MAX_FORCE2,
                "Chicky solution must produce valid force2 in [1..30], got " + sol.force2());
    }

    @Test
    void testApacheMatchesRealBulletFactory() {
        ShotSolution sol = assertCharacterHitsWithRealBulletFactory(8, 17, 200, 420, 560, 410, -10, 5, true);
        assertTrue(sol.force2() >= TwoStageSimulator.MIN_FORCE2 && sol.force2() <= TwoStageSimulator.MAX_FORCE2,
                "Apache solution must produce valid force2 in [1..30], got " + sol.force2());
    }

    @Test
    void testSegmentTracerChecksTerrainBeforeTarget() {
        // Pixel (300, 300) vừa là đất vừa nằm trong hitbox mục tiêu -> phải bị đất chặn giống BulletManager
        TerrainCollider groundAtTarget = (px, py) -> px >= 295 && px <= 305 && py >= 295 && py <= 305;
        AimRequest req = AimRequest.builder()
                .shooter(100, 300)
                .target(300, 300, 12, 12)
                .terrain(groundAtTarget, false)
                .mapSize(MAP_W, MAP_H)
                .build();

        SegmentTracer.TraceState state = new SegmentTracer.TraceState();
        SegmentTracer.trace(295, 300, 305, 300, req, state);

        assertEquals(-1, state.status, "Terrain must block before target hitbox to match BulletManager");
    }

    @Test
    void testSolveExactClearsNearWall() {
        // Vách tường ngay trước mặt bot (x=225..245, cao lên tới y=310); bot đứng ở (200, 420), mục tiêu ở (500, 420)
        TerrainCollider nearWall = (px, py) -> px >= 225 && px <= 245 && py >= 310 && py <= 450;
        AimRequest req = AimRequest.builder()
                .shooter(200, 420)
                .target(500, 408, 11, 11)
                .terrain(nearWall, false)
                .mapSize(MAP_W, MAP_H)
                .build();
        BulletProfile gunner = BulletProfile.forBulletId(0, false);

        ShotSolution sol = AimSolver.solveExact(req, gunner);
        assertNotNull(sol, "Must find an arc that clears the near wall");
        SimResult sim = gunner.simulator().simulate(req, gunner, sol.angle(), sol.force(), sol.force2());
        assertTrue(sim.hit(), "Exact solution must hit target without hitting near wall");
        assertFalse(sim.blockedByTerrain());
    }

    @Test
    void testBossGetForceArgXYArcsOverWallEvenWhenIsXuyenMapTrue() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = fm.getFightMapManager();
        java.lang.reflect.Field wField = FightMapManager.class.getDeclaredField("width");
        wField.setAccessible(true);
        wField.set(map, (short) MAP_W);
        java.lang.reflect.Field hField = FightMapManager.class.getDeclaredField("height");
        hField.setAccessible(true);
        hField.set(map, (short) MAP_H);

        // Tường cao giữa boss (200, 420) và người chơi (500, 408)
        int[] wallPixels = new int[30 * 140];
        java.util.Arrays.fill(wallPixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(
                1, (short) 330, (short) 300, new ImageData(30, 140, wallPixels), true));

        // Ngay cả khi isXuyenMap=true, boss vẫn phải chọn đường đạn vòng qua tường nếu tồn tại
        short[] res = fm.getForceArgXY(14, true, (short) 200, (short) 420, (short) 500, (short) 408,
                (short) 12, (short) 12, 50, 5, 80, 100);
        assertNotNull(res, "Boss must find an unobstructed arc over the wall");

        AimRequest verifyReq = AimRequest.builder()
                .shooter(200, 420)
                .target(500, 408, 12, 12)
                .terrain((px, py) -> map.isCollision((short) px, (short) py), false)
                .mapSize(MAP_W, MAP_H)
                .build();
        SimResult sim = ParabolicSimulator.INSTANCE.simulate(verifyReq, BulletProfile.parabolic(80, 100), res[0], res[1]);
        assertTrue(sim.hit(), "Boss shot with isXuyenMap=true must clear the wall instead of hitting terrain");
    }

    @Test
    void testApacheSolvesQuicklyAndRespectsTimeBudgetWhenBlocked() {
        BulletProfile apache = BulletProfile.forBulletId(17, false);

        // 1. Mục tiêu mở ở tầm trung: tìm nghiệm nhanh (< 150ms) và bắn trúng
        AimRequest openReq = baseRequest(200, 420, 620, 408, 11, 11, -12, 4, NO_TERRAIN, false);
        long t0 = System.nanoTime();
        ShotSolution hit = AimSolver.solveExact(openReq, apache);
        long openMs = (System.nanoTime() - t0) / 1_000_000L;
        assertNotNull(hit, "Apache must find a solution for reachable target");
        assertSolutionHits(openReq, apache, hit);
        assertTrue(openMs < 250, "Apache reachable solve took too long: " + openMs + "ms");

        // 2. Worst-case: mục tiêu bị bịt kín mọi phía + có gió ngang -> phải dừng đúng time budget, không treo nhiều giây
        TerrainCollider sealedBox = (px, py) ->
                px >= 560 && px <= 680 && py >= 350 && py <= 460
                        && !(px >= 590 && px <= 650 && py >= 380 && py <= 430);
        AimRequest blockedReq = baseRequest(200, 420, 620, 405, 11, 11, 20, 0, sealedBox, false);
        long t1 = System.nanoTime();
        ShotSolution noHit = AimSolver.solveExact(blockedReq, apache);
        long blockedMs = (System.nanoTime() - t1) / 1_000_000L;
        assertNull(noHit, "Sealed target must return null");
        assertTrue(blockedMs < 400, "Apache worst-case must respect time budget, took " + blockedMs + "ms");
    }

    @Test
    void testGunnerAkaRocketGranosPreferSuperHighArcWhenOpenAndFallBackUnderCeiling() {
        int[] highArcBullets = {0, 1, 10, 11}; // Gunner, Aka, Rocket, Granos
        AimRequest openReq = baseRequest(200, 420, 500, 420, 11, 11, 0, 0, NO_TERRAIN, false);

        for (int bullId : highArcBullets) {
            BulletProfile profile = BulletProfile.forBulletId(bullId, false);
            assertTrue(profile.preferHighArc(), "bullId=" + bullId + " should prefer high arc");

            ShotSolution sol = AimSolver.solveExact(openReq, profile);
            assertNotNull(sol, "Must find solution for bullId=" + bullId);
            assertSolutionHits(openReq, profile, sol);
            assertTrue(sol.superTier() >= 1 && sol.dropHeight() > 350,
                    "Expected super-high shot for bullId=" + bullId + ", got angle=" + sol.angle()
                            + " force=" + sol.force() + " dropHeight=" + sol.dropHeight());
        }

        // Khi có trần thấp ở y=300 chặn góc siêu cao -> vẫn fallback sang góc thấp bắn trúng bình thường
        TerrainCollider lowCeiling = (px, py) -> py <= 300;
        AimRequest ceilingReq = baseRequest(200, 420, 460, 420, 11, 11, 0, 0, lowCeiling, false);
        BulletProfile gunner = BulletProfile.forBulletId(0, false);
        ShotSolution lowSol = AimSolver.solveExact(ceilingReq, gunner);
        assertNotNull(lowSol, "Must still find low-arc shot under ceiling");
        assertSolutionHits(ceilingReq, gunner, lowSol);
    }

    @Test
    void testMinAngleRestrictsFiringAnglesForKingKongAndGranos() {
        // Kiểm tra hàm isAngleAllowed với minAngle = 30 (King Kong / Granos)
        AimRequest req30 = AimRequest.builder().minAngle(30).build();
        assertTrue(req30.isAngleAllowed(30));
        assertTrue(req30.isAngleAllowed(85));
        assertTrue(req30.isAngleAllowed(150)); // bắn trái 30°
        assertFalse(req30.isAngleAllowed(29));
        assertFalse(req30.isAngleAllowed(151));
        assertFalse(req30.isAngleAllowed(350)); // bắn âm -10°

        // Mục tiêu nằm thấp hơn người bắn: Granos (minAngle=30) không được bắn góc < 30° hay góc âm
        BulletProfile granos = BulletProfile.forBulletId(11, false);
        AimRequest downReq = AimRequest.builder()
                .shooter(200, 200)
                .target(420, 460, 11, 11)
                .terrain(NO_TERRAIN, false)
                .mapSize(MAP_W, MAP_H)
                .minAngle(30)
                .build();
        ShotSolution sol = AimSolver.solveExact(downReq, granos);
        assertNotNull(sol);
        assertTrue(downReq.isAngleAllowed(sol.angle()),
                "Granos must respect minAngle=30, got angle=" + sol.angle());
        assertSolutionHits(downReq, granos, sol);
    }

    private static ShotSolution assertCharacterHitsWithRealBulletFactory(
            int characterId, int bullId,
            int shooterX, int shooterY,
            int targetX, int targetY,
            int windX, int windY,
            boolean trainingMode) {
        FightMapManager map = new FightMapManager() {
            @Override
            public short getWidth() {
                return MAP_W;
            }

            @Override
            public short getHeight() {
                return MAP_H;
            }
        };

        Player[] players = new Player[2];
        IFightBase fight = createStubFight(map, players, (byte) windX, (byte) windY);

        Player shooter = new Player(fight, (byte) characterId, (short) shooterX, (short) shooterY,
                (short) 24, (short) 24, 1000, 0);
        Player target = new Player(fight, (byte) 0, (short) targetX, (short) targetY,
                (short) 24, (short) 24, 1000, 0);
        players[0] = shooter;
        players[1] = target;

        BulletProfile profile = BulletProfile.forCharacter(characterId, trainingMode);
        AimRequest req = AimRequest.builder()
                .shooter(shooterX, shooterY)
                .target(targetX, targetY - 12, 11, 11)
                .wind(windX, windY)
                .terrain(NO_TERRAIN, false)
                .mapSize(MAP_W, MAP_H)
                .build();

        ShotSolution sol = AimSolver.solveExact(req, profile);
        assertNotNull(sol, "AimSolver must find solution for characterId=" + characterId);

        BulletManager manager = new BulletManager(fight, map);
        List<Bullet> created = BulletFactory.createBullets(
                manager, shooter, (byte) bullId,
                (short) sol.angle(), (byte) sol.force(), (byte) sol.force2(), (byte) 1);
        assertFalse(created.isEmpty(), "BulletFactory must create bullet for bullId=" + bullId);
        for (Bullet b : created) {
            manager.addBullet(b);
        }
        manager.updateBullets();

        boolean anyHit = false;
        for (Bullet b : manager.getBullets()) {
            if (target.isCollision(b.getX(), b.getY())) {
                anyHit = true;
                break;
            }
            if (!b.getTrajectory().isEmpty()) {
                var last = b.getTrajectory().getLast();
                if (target.isCollision((short) last.getX(), (short) last.getY())) {
                    anyHit = true;
                    break;
                }
            }
        }
        assertTrue(anyHit,
                "Real server bullets for characterId=" + characterId + " (angle=" + sol.angle()
                        + ", force=" + sol.force() + ", force2=" + sol.force2() + ") must hit target");
        return sol;
    }

    @Test
    void testThreeRayMaximizesHitCountWithRealBulletFactory() {
        // Cự ly gần-trung bình: 3 tia (0, +5, -5) có thể trúng cả 3/3 tia
        ShotSolution sol = assertMultiRayHitsWithRealBulletFactory(2, 2, 200, 420, 320, 420, 0, 0, 3);
        assertEquals(3, sol.hitCount(), "3 tia must find a 3/3 hit solution at close-mid range");
    }

    @Test
    void testKingKongMaximizesHitCountWithRealBulletFactory() {
        // King Kong (-6, -2, +2, +6) ở cự ly gần có thể trúng tối thiểu 3/4 tia (thậm chí 4/4)
        ShotSolution sol = assertMultiRayHitsWithRealBulletFactory(3, 9, 200, 420, 310, 420, 0, 0, 3);
        assertTrue(sol.hitCount() >= 3, "King Kong must optimize for >= 3 rays hitting, got " + sol.hitCount());
    }

    @Test
    void testApacheMaximizesMultiChildHitsWithRealBulletFactory() {
        // Apache tách 3 viên (±15°): tìm lực/force2 cho nhiều viên con trúng nhất
        ShotSolution sol = assertMultiRayHitsWithRealBulletFactory(8, 17, 200, 420, 340, 420, 0, 0, 2);
        assertTrue(sol.hitCount() >= 2, "Apache must optimize for >= 2 child bullets hitting, got " + sol.hitCount());
    }

    private static ShotSolution assertMultiRayHitsWithRealBulletFactory(
            int characterId, int bullId,
            int shooterX, int shooterY,
            int targetX, int targetY,
            int windX, int windY,
            int minExpectedRealHits) {
        FightMapManager map = new FightMapManager() {
            @Override
            public short getWidth() {
                return MAP_W;
            }

            @Override
            public short getHeight() {
                return MAP_H;
            }
        };

        Player[] players = new Player[2];
        IFightBase fight = createStubFight(map, players, (byte) windX, (byte) windY);

        Player shooter = new Player(fight, (byte) characterId, (short) shooterX, (short) shooterY,
                (short) 24, (short) 24, 1000, 0);
        Player target = new Player(fight, (byte) 0, (short) targetX, (short) targetY,
                (short) 24, (short) 24, 1000, 0);
        players[0] = shooter;
        players[1] = target;

        BulletProfile profile = BulletProfile.forCharacter(characterId, true);
        AimRequest req = AimRequest.builder()
                .shooter(shooterX, shooterY)
                .target(targetX, targetY - 12, 11, 11)
                .wind(windX, windY)
                .terrain(NO_TERRAIN, false)
                .mapSize(MAP_W, MAP_H)
                .build();

        ShotSolution sol = AimSolver.solveExact(req, profile);
        assertNotNull(sol, "AimSolver must find multi-ray solution for characterId=" + characterId);

        BulletManager manager = new BulletManager(fight, map);
        List<Bullet> created = BulletFactory.createBullets(
                manager, shooter, (byte) bullId,
                (short) sol.angle(), (byte) sol.force(), (byte) sol.force2(), (byte) 1);
        for (Bullet b : created) {
            manager.addBullet(b);
        }
        manager.updateBullets();

        int realHits = 0;
        for (Bullet b : manager.getBullets()) {
            if (target.isCollision(b.getX(), b.getY())) {
                realHits++;
            }
        }
        assertTrue(realHits >= minExpectedRealHits,
                "Expected at least " + minExpectedRealHits + " real bullets hitting target for characterId="
                        + characterId + " (angle=" + sol.angle() + ", force=" + sol.force()
                        + ", force2=" + sol.force2() + "), got " + realHits);
        return sol;
    }

    @Test
    void testPerformanceFastEnoughForRealtime() {
        BulletProfile gun0 = BulletProfile.forCharacter(0, false);
        TerrainCollider wall = (x, y) -> x >= 390 && x <= 410 && y >= 260;

        long startNs = System.nanoTime();
        int iterations = 50;
        for (int i = 0; i < iterations; i++) {
            int targetX = 520 + (i % 10) * 20;
            int windX = (i % 21) - 10;
            AimRequest req = baseRequest(200, 420, targetX, 410, 12, 12, windX, 0, wall, false);
            assertNotNull(AimSolver.solveExact(req, gun0));
        }
        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        assertTrue(elapsedMs < 2000, "50 solves with wall avoidance took too long: " + elapsedMs + "ms");
    }

    private static IFightBase createStubFight(FightMapManager map, Player[] players, byte windX, byte windY) {
        return new IFightBase() {
            public void startGame() {}
            public void handlePlayerShoot(int u, byte b, short x, short y, short a, byte f, byte f2, byte n) {}
            public void sendMessageUpdateXY(int index) {}
            public FightMapManager getFightMapManager() { return map; }
            public Player[] getPlayers() { return players; }
            public int getTotalPlayers() { return players.length; }
            public byte getWindX() { return windX; }
            public byte getWindY() { return windY; }
            public void doNextTurn() {}
            public Player getPlayerTurn() { return players[0]; }
        };
    }
}
