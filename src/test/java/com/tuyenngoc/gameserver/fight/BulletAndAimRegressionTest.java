package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.aim.AimRequest;
import com.tuyenngoc.gameserver.fight.aim.AimSolver;
import com.tuyenngoc.gameserver.fight.aim.BulletProfile;
import com.tuyenngoc.gameserver.fight.aim.TerrainCollider;
import com.tuyenngoc.gameserver.fight.bullet.MagentaBulletNew;
import com.tuyenngoc.gameserver.util.Utils;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Kiểm thử hồi quy (regression) đảm bảo việc tách package {@code fight.aim} và nối
 * {@link BulletProfile} vào {@link BulletFactory} / {@link FightManager} không làm sai lệch
 * bất kỳ hành vi hay thông số vật lý nào của luồng cũ.
 */
class BulletAndAimRegressionTest {

    private static final byte TEST_WIND_X = 40;
    private static final byte TEST_WIND_Y = -20;

    private static IFightBase stubFight(FightMapManager map, byte windX, byte windY) {
        return new IFightBase() {
            public void startGame() {}
            public void handlePlayerShoot(int u, byte b, short x, short y, short a, byte f, byte f2, byte n) {}
            public void sendMessageUpdateXY(int index) {}
            public FightMapManager getFightMapManager() { return map; }
            public Player[] getPlayers() { return new Player[0]; }
            public int getTotalPlayers() { return 0; }
            public byte getWindX() { return windX; }
            public byte getWindY() { return windY; }
            public void doNextTurn() {}
            public Player getPlayerTurn() { return null; }
        };
    }

    private static Player makePlayer(IFightBase fight, int characterId, int x, int y, int usedItemId) {
        Player p = new Player(fight, (byte) characterId, (short) x, (short) y, (short) 24, (short) 24, 1000, 0);
        p.setDamagePercent(100);
        p.setUsedItemId((byte) usedItemId);
        return p;
    }

    private static void assertPhysics(Bullet bullet, int expectedWindPercent, int expectedGravity, String label) {
        short expectedAx = (short) (TEST_WIND_X * expectedWindPercent / 100);
        short expectedAy = (short) (TEST_WIND_Y * expectedWindPercent / 100);
        assertEquals(expectedAx, bullet.getAx100(), label + " ax100");
        assertEquals(expectedAy, bullet.getAy100(), label + " ay100");
        assertEquals((short) expectedGravity, bullet.getG100(), label + " g100");
    }

    @Test
    void bulletFactoryPreservesExactPhysicsAndCountsForAllModifiedBullets() {
        FightMapManager map = new FightMapManager();
        IFightBase fight = stubFight(map, TEST_WIND_X, TEST_WIND_Y);
        BulletManager bm = new BulletManager(fight, map);

        short angle = 45;
        byte force = 20;
        int sx = 300;
        int sy = 400;
        int[] baseTraj = BulletFactory.getInitTrajectory(makePlayer(fight, 0, sx, sy, -1), angle, force, 20);

        // 0: Gunner (1 viên, wind=80, g=100)
        List<Bullet> b0 = BulletFactory.createBullets(bm, makePlayer(fight, 0, sx, sy, -1), (byte) 0, angle, force, (byte) 0, (byte) 1);
        assertEquals(1, b0.size());
        assertPhysics(b0.getFirst(), 80, 100, "Gunner");
        assertEquals(baseTraj[0], b0.getFirst().getX());
        assertEquals(baseTraj[1], b0.getFirst().getY());

        // 1: Aka (2 viên thường, wind=50, g=50)
        List<Bullet> b1 = BulletFactory.createBullets(bm, makePlayer(fight, 1, sx, sy, -1), (byte) 1, angle, force, (byte) 0, (byte) 1);
        assertEquals(2, b1.size());
        assertPhysics(b1.getFirst(), 50, 50, "Aka");

        // 2: 3 tia (3 viên thường: 0, +5, -5; wind=80, g=60)
        List<Bullet> b2 = BulletFactory.createBullets(bm, makePlayer(fight, 2, sx, sy, -1), (byte) 2, angle, force, (byte) 0, (byte) 1);
        assertEquals(3, b2.size());
        assertPhysics(b2.getFirst(), 80, 60, "3 tia");

        // 6: Bom phá đất (3 viên, usedItemId=6, wind=70, g=90)
        List<Bullet> b6 = BulletFactory.createBullets(bm, makePlayer(fight, 0, sx, sy, 6), (byte) 6, angle, force, (byte) 0, (byte) 1);
        assertEquals(3, b6.size());
        assertPhysics(b6.getFirst(), 70, 90, "Bom pha dat");

        // 7: Lựu đạn (1 viên, usedItemId=7, wind=70, g=80)
        List<Bullet> b7 = BulletFactory.createBullets(bm, makePlayer(fight, 0, sx, sy, 7), (byte) 7, angle, force, (byte) 0, (byte) 1);
        assertEquals(1, b7.size());
        assertPhysics(b7.getFirst(), 70, 80, "Luu dan");

        // 9: King Kong (4 viên, wind=40, g=90)
        List<Bullet> b9 = BulletFactory.createBullets(bm, makePlayer(fight, 3, sx, sy, -1), (byte) 9, angle, force, (byte) 0, (byte) 1);
        assertEquals(4, b9.size());
        assertPhysics(b9.getFirst(), 40, 90, "King Kong");

        // 10: Rocket (3 viên, wind=50, g=80)
        List<Bullet> b10 = BulletFactory.createBullets(bm, makePlayer(fight, 4, sx, sy, -1), (byte) 10, angle, force, (byte) 0, (byte) 1);
        assertEquals(3, b10.size());
        assertPhysics(b10.getFirst(), 50, 80, "Rocket");

        // 11: Granos (5 viên, wind=30, g=90)
        List<Bullet> b11 = BulletFactory.createBullets(bm, makePlayer(fight, 5, sx, sy, -1), (byte) 11, angle, force, (byte) 0, (byte) 1);
        assertEquals(5, b11.size());
        assertPhysics(b11.getFirst(), 30, 90, "Granos");

        // 33: RobotSpider rocket (5 viên, characterId=13, wind=50, g=80)
        List<Bullet> b33 = BulletFactory.createBullets(bm, makePlayer(fight, 13, sx, sy, -1), (byte) 33, angle, force, (byte) 0, (byte) 1);
        assertEquals(5, b33.size());
        assertPhysics(b33.getFirst(), 50, 80, "RobotSpider rocket");

        // 40 & 41: T-Rex laser & white (1 viên, offset -20/-20, wind=10, g=80)
        for (byte trexBull : new byte[]{40, 41}) {
            List<Bullet> bTrex = BulletFactory.createBullets(bm, makePlayer(fight, 15, sx, sy, -1), trexBull, angle, force, (byte) 0, (byte) 1);
            assertEquals(1, bTrex.size());
            assertPhysics(bTrex.getFirst(), 10, 80, "T-Rex " + trexBull);
            assertEquals(baseTraj[0] - 20, bTrex.getFirst().getX(), "T-Rex start X offset");
            assertEquals(baseTraj[1] - 20, bTrex.getFirst().getY(), "T-Rex start Y offset");
        }

        // 42: UFO laser (1 viên, xuất phát tại pl.x, pl.y; wind=10, g=0)
        List<Bullet> b42 = BulletFactory.createBullets(bm, makePlayer(fight, 16, sx, sy, -1), (byte) 42, angle, force, (byte) 0, (byte) 1);
        assertEquals(1, b42.size());
        assertPhysics(b42.getFirst(), 10, 0, "UFO laser");
        assertEquals(sx, b42.getFirst().getX());
        assertEquals(sy, b42.getFirst().getY());

        // 43: Balloon Gun Big (10 viên, y + 50, wind=0, g=100)
        List<Bullet> b43 = BulletFactory.createBullets(bm, makePlayer(fight, 17, sx, sy, -1), (byte) 43, angle, force, (byte) 0, (byte) 1);
        assertEquals(10, b43.size());
        assertPhysics(b43.getFirst(), 0, 100, "Balloon Gun Big");
        assertEquals(baseTraj[1] + 50, b43.getFirst().getY());

        // 44: Balloon Gun (15 viên, x + 51, y + 40, wind=40, g=40)
        List<Bullet> b44 = BulletFactory.createBullets(bm, makePlayer(fight, 17, sx, sy, -1), (byte) 44, angle, force, (byte) 0, (byte) 1);
        assertEquals(15, b44.size());
        assertPhysics(b44.getFirst(), 40, 40, "Balloon Gun");
        assertEquals(baseTraj[0] + 51, b44.getFirst().getX());
        assertEquals(baseTraj[1] + 40, b44.getFirst().getY());

        // 47: VenomousSpider (5 viên, radius=30, wind=0, g=0)
        Player spider = makePlayer(fight, 22, sx, sy, -1);
        List<Bullet> b47 = BulletFactory.createBullets(bm, spider, (byte) 47, angle, force, (byte) 0, (byte) 1);
        assertEquals(5, b47.size());
        assertPhysics(b47.getFirst(), 0, 0, "VenomousSpider");
        int[] spiderTraj = BulletFactory.getInitTrajectory(spider, angle, force, 30);
        assertEquals(spiderTraj[0], b47.getFirst().getX());
        assertEquals(spiderTraj[1], b47.getFirst().getY());
    }

    @Test
    void magentaForceBonusAppliesInFightManagerButNotInTrainingMode() throws Exception {
        short angle = 45;
        byte force = 15;

        // 1. Chế độ luyện tập (không phải FightManager) -> không cộng +5
        FightMapManager trainMap = new FightMapManager();
        IFightBase trainFight = stubFight(trainMap, (byte) 0, (byte) 0);
        BulletManager trainBm = new BulletManager(trainFight, trainMap);
        Player trainMagenta = makePlayer(trainFight, 9, 200, 400, -1);

        List<Bullet> trainBullets = BulletFactory.createBullets(trainBm, trainMagenta, (byte) 49, angle, force, (byte) 0, (byte) 1);
        assertEquals(1, trainBullets.size());
        assertEquals((force * Utils.cos(angle)) >> 10, trainBullets.getFirst().getVx(), "Training Magenta vx must not add +5");
        assertEquals(-((force * Utils.sin(angle)) >> 10), trainBullets.getFirst().getVy(), "Training Magenta vy must not add +5");

        // 2. Chế độ đấu thường (FightManager) -> phải cộng +5 lực
        FightManager realFight = newIsolatedFightManager();
        try {
            BulletManager fightBm = new BulletManager(realFight, realFight.getFightMapManager());
            Player fightMagenta = makePlayer(realFight, 9, 200, 400, -1);

            List<Bullet> fightBullets = BulletFactory.createBullets(fightBm, fightMagenta, (byte) 49, angle, force, (byte) 0, (byte) 1);
            assertEquals(1, fightBullets.size());
            int boosted = force + 5;
            assertEquals((boosted * Utils.cos(angle)) >> 10, fightBullets.getFirst().getVx(), "Fight Magenta vx must include +5");
            assertEquals(-((boosted * Utils.sin(angle)) >> 10), fightBullets.getFirst().getVy(), "Fight Magenta vy must include +5");
        } finally {
            shutdownFightLoop(realFight);
        }
    }

    @Test
    void bulletFactoryStillRejectsUnauthorizedCharacterOrItem() {
        FightMapManager map = new FightMapManager();
        IFightBase fight = stubFight(map, (byte) 0, (byte) 0);
        BulletManager bm = new BulletManager(fight, map);

        // Gunner không được bắn đạn Aka
        assertTrue(BulletFactory.createBullets(bm, makePlayer(fight, 0, 200, 400, -1), (byte) 1, (short) 45, (byte) 15, (byte) 0, (byte) 1).isEmpty());
        // Đang dùng item không được bắn đạn thường
        assertTrue(BulletFactory.createBullets(bm, makePlayer(fight, 0, 200, 400, 6), (byte) 0, (short) 45, (byte) 15, (byte) 0, (byte) 1).isEmpty());
        // Không cầm item 7 thì không được bắn lựu đạn
        assertTrue(BulletFactory.createBullets(bm, makePlayer(fight, 0, 200, 400, -1), (byte) 7, (short) 45, (byte) 15, (byte) 0, (byte) 1).isEmpty());
        // Không phải T-Rex thì không được bắn đạn 40
        assertTrue(BulletFactory.createBullets(bm, makePlayer(fight, 14, 200, 400, -1), (byte) 40, (short) 45, (byte) 15, (byte) 0, (byte) 1).isEmpty());
        // Item Laser (bullId 14): RobotSpider (id=13) hoặc người chơi cầm item 16 mới được bắn
        assertEquals(1, BulletFactory.createBullets(bm, makePlayer(fight, 13, 200, 400, -1), (byte) 14, (short) 45, (byte) 15, (byte) 0, (byte) 1).size());
        assertEquals(1, BulletFactory.createBullets(bm, makePlayer(fight, 0, 200, 400, 16), (byte) 14, (short) 45, (byte) 15, (byte) 0, (byte) 1).size());
        assertTrue(BulletFactory.createBullets(bm, makePlayer(fight, 0, 200, 400, -1), (byte) 14, (short) 45, (byte) 15, (byte) 0, (byte) 1).isEmpty());
    }

    @Test
    void fightManagerGetForceArgXYHandlesBossCallsAndEdgeCasesSafely() throws Exception {
        FightManager fm = newIsolatedFightManager();
        try {
            setMapDimensions(fm.getFightMapManager(), (short) 1200, (short) 600);

            // Robot (characterId=14, isXuyenMap=true, bullId=0: msg=80, g100=100)
            short[] robotSol = fm.getForceArgXY(14, true, (short) 200, (short) 400, (short) 600, (short) 400,
                    (short) 12, (short) 12, 50, 5, 80, 100);
            assertNotNull(robotSol);
            assertTrue(robotSol[0] >= 0 && robotSol[0] < 360, "Robot angle in [0..359]");
            assertTrue(robotSol[1] >= 5 && robotSol[1] <= 30, "Robot force in [5..30]");

            // TRex (characterId=15, isXuyenMap=false, bullId=40/41: msg=10, g100=80)
            short[] trexSol = fm.getForceArgXY(15, false, (short) 886, (short) 428, (short) 350, (short) 428,
                    (short) 70, (short) 70, 110, 5, 10, 80);
            assertNotNull(trexSol);
            assertTrue(trexSol[0] >= 0 && trexSol[0] < 360, "T-Rex angle in [0..359]");
            assertTrue(trexSol[1] >= 5 && trexSol[1] <= 30, "T-Rex force in [5..30]");

            // Bọc hộp tường kín xung quanh mục tiêu (700, 388) để không thể bắn lọt từ bất kỳ góc nào
            int[] boxPixels = new int[120 * 120];
            Arrays.fill(boxPixels, 0xff000000);
            fm.getFightMapManager().addNewTiles(
                    new MapTile(-1, (short) 640, (short) 328, new ImageData(120, 120, boxPixels), false));

            // RobotSpider với isXuyenMap=false phải trả về null khi mục tiêu bị bọc kín trong tường
            short[] blockedSpider = fm.getForceArgXY(13, false, (short) 200, (short) 400, (short) 700, (short) 388,
                    (short) 12, (short) 24, 50, 5, 70, 70);
            assertNull(blockedSpider, "Blocked non-piercing boss shot must safely return null");

            // Robot với isXuyenMap=true vẫn tính được góc/lực xuyên tường
            short[] piercingRobot = fm.getForceArgXY(14, true, (short) 200, (short) 400, (short) 700, (short) 400,
                    (short) 12, (short) 12, 50, 5, 50, 80);
            assertNotNull(piercingRobot, "Piercing boss shot must ignore terrain wall");

            // Các trường hợp biên cực đoan không được ném exception
            assertDoesNotThrow(() -> fm.getForceArgXY(14, true, (short) 200, (short) 400, (short) 200, (short) 400,
                    (short) 0, (short) 0, 50, 0, 80, 100));
            assertDoesNotThrow(() -> fm.getForceArgXY(15, false, (short) 200, (short) 400, (short) 9999, (short) 400,
                    (short) 0, (short) 0, 110, 99, 10, 80));
        } finally {
            shutdownFightLoop(fm);
        }
    }

    @Test
    void specialSimulatorsHandleBlockedWallsAndExtremeWindSafely() {
        TerrainCollider fullWall = (x, y) -> x >= 350 && x <= 380;
        int[] specialCharacters = {6, 7, 8, 9}; // Chicky, Tazran, Apache, Magenta

        for (int ch : specialCharacters) {
            BulletProfile profile = BulletProfile.forCharacter(ch, false);

            // Tường kín chắn giữa -> trả về null, không treo vòng lặp hay ném exception
            AimRequest blockedReq = AimRequest.builder()
                    .shooter(200, 400)
                    .target(600, 400, 12, 12)
                    .wind(-70, 70)
                    .terrain(fullWall, false)
                    .mapSize(1200, 600)
                    .build();
            assertDoesNotThrow(() -> AimSolver.solveExact(blockedReq, profile),
                    "characterId=" + ch + " must not throw under full wall and extreme wind");

            // Mục tiêu quá cao ngoài tầm (y = -2000) -> trả về null an toàn cho mọi loại đạn
            AimRequest farReq = AimRequest.builder()
                    .shooter(200, 400)
                    .target(600, -2000, 12, 12)
                    .wind(0, 0)
                    .terrain((x, y) -> false, false)
                    .mapSize(1200, 600)
                    .build();
            assertNull(AimSolver.solveExact(farReq, profile),
                    "characterId=" + ch + " must return null for unreachable target");
        }
    }

    @Test
    void magentaBulletAvoidsInfiniteLoopAndDoesNotFireLaserAfterCollision() throws Exception {
        FightMapManager map = new FightMapManager();
        setMapDimensions(map, (short) 600, (short) 400);
        int[] floorPixels = new int[600 * 50];
        Arrays.fill(floorPixels, 0xff808080);
        map.addNewTiles(new MapTile(1, (short) 0, (short) 300, new ImageData(600, 50, floorPixels), true));

        IFightBase fight = stubFight(map, (byte) 0, (byte) 0);
        Player magenta = makePlayer(fight, 9, 100, 290, -1);

        // Case 1a: force = 0 (chế độ luyện tập, forceBonus = 0) -> deltaX=deltaY=0, không lặp vô hạn
        BulletManager bmZero = new BulletManager(fight, map);
        bmZero.addShoot(magenta, (byte) 49, (short) 45, (byte) 0, (byte) 0, (byte) 1);
        assertEquals(1, bmZero.getBullets().size());
        assertTimeoutPreemptively(Duration.ofSeconds(2), bmZero::updateBullets,
                "Magenta with force=0 must not hang in an infinite loop");
        Bullet zeroBullet = bmZero.getBullets().getFirst();
        assertTrue(zeroBullet.isCollected());
        assertEquals(0, zeroBullet.getDXLaser());
        assertEquals(0, zeroBullet.getDYLaser());

        // Case 1b: force = 1 với hướng 45° ((1 * 724) >> 10 == 0 cho cả X và Y) -> không lặp vô hạn
        BulletManager bmForceOneDiag = new BulletManager(fight, map);
        MagentaBulletNew diagForceOne = new MagentaBulletNew(bmForceOneDiag, (byte) 49, 400, magenta, 110, 110, 0, 0, (byte) 1);
        diagForceOne.getTrajectory().add(new Point(100, 100));
        bmForceOneDiag.addBullet(diagForceOne);
        assertTimeoutPreemptively(Duration.ofSeconds(2), bmForceOneDiag::updateBullets,
                "Magenta with force=1 at 45 degrees must not hang in an infinite loop");
        assertTrue(diagForceOne.isCollected());
        assertEquals(0, diagForceOne.getDXLaser());
        assertEquals(0, diagForceOne.getDYLaser());

        // Case 2: va chạm đất ngay khi đang có vy >= 0 -> chỉ nổ 1 lần, không bắn tiếp tia laser
        AtomicInteger collisionCalls = new AtomicInteger();
        BulletManager bmCollision = new BulletManager(fight, map) {
            @Override
            public void handleCollision(short x, short y, Bullet bullet) {
                collisionCalls.incrementAndGet();
            }
        };
        MagentaBulletNew downwardHit = new MagentaBulletNew(bmCollision, (byte) 49, 400, magenta, 100, 295, 10, 10, (byte) 20);
        bmCollision.addBullet(downwardHit);
        bmCollision.updateBullets();
        assertEquals(1, collisionCalls.get(), "Magenta colliding with vy>=0 must not collide a second time via laser");
        assertEquals(0, downwardHit.getDXLaser(), "Collided Magenta must not emit laser dX");
        assertEquals(0, downwardHit.getDYLaser(), "Collided Magenta must not emit laser dY");

        // Case 3: tia laser hướng lên trên (deltaY > 0, deltaX == 0) -> dừng sớm ở biên trên, không tràn short
        BulletManager bmUp = new BulletManager(fight, map);
        MagentaBulletNew upwardLaser = new MagentaBulletNew(bmUp, (byte) 49, 400, magenta, 200, 100, 0, 1, (byte) 10);
        // Thêm điểm đầu thấp hơn để deltaY = last.y - first.y > 0 (=> arg = 90°, sin > 0 => laser đi lên)
        upwardLaser.getTrajectory().add(new Point(200, 90));
        bmUp.addBullet(upwardLaser);
        assertTimeoutPreemptively(Duration.ofSeconds(2), bmUp::updateBullets,
                "Upward Magenta laser must terminate cleanly");
        assertTrue(upwardLaser.getTrajectory().getLast().getY() <= -1500
                && upwardLaser.getTrajectory().getLast().getY() >= -1600,
                "Upward Magenta laser should stop cleanly near upper Y bound");

        // Case 4: bắn vòng cung cao (đỉnh y < -1000) chiếu laser hướng xuống -> vẫn chạm sàn bình thường
        AtomicInteger highArcHits = new AtomicInteger();
        BulletManager bmHighArc = new BulletManager(fight, map) {
            @Override
            public void handleCollision(short x, short y, Bullet bullet) {
                highArcHits.incrementAndGet();
            }
        };
        MagentaBulletNew highArc = new MagentaBulletNew(bmHighArc, (byte) 49, 400, magenta, 200, -1100, 1, 1, (byte) 20);
        // Điểm đầu ở dưới (y = 280), đỉnh ở trên (y = -1100) => deltaY < 0 => laser chiếu xuống sàn y = 300
        highArc.getTrajectory().add(new Point(150, 280));
        bmHighArc.addBullet(highArc);
        bmHighArc.updateBullets();
        assertEquals(1, highArcHits.get(), "High-arc Magenta shot from y<-1000 must still hit the floor");
        assertEquals(300, highArc.getTrajectory().getLast().getY());
    }

    private static void setMapDimensions(FightMapManager map, short width, short height) throws Exception {
        Field w = FightMapManager.class.getDeclaredField("width");
        w.setAccessible(true);
        w.setShort(map, width);
        Field h = FightMapManager.class.getDeclaredField("height");
        h.setAccessible(true);
        h.setShort(map, height);
    }

    // Dùng executor riêng thay vì FightLoopExecutor dùng chung: shutdownNow() lên một EventLoop con của group
    // dùng chung làm FightManager tạo ở test sau (round-robin) nhận phải loop đã chết -> RejectedExecutionException.
    private static FightManager newIsolatedFightManager() {
        return new FightManager(null, null, null, Executors.newSingleThreadScheduledExecutor());
    }

    private static void shutdownFightLoop(FightManager fm) throws Exception {
        Field loopField = FightManager.class.getDeclaredField("fightLoop");
        loopField.setAccessible(true);
        ((java.util.concurrent.ExecutorService) loopField.get(fm)).shutdownNow();
    }
}
