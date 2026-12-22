package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.bullet.BalloonLazer;
import com.tuyenngoc.gameserver.fight.bullet.ChickyTrung;
import com.tuyenngoc.gameserver.fight.bullet.ItemBomHenGio;
import com.tuyenngoc.gameserver.fight.bullet.ItemTenLua;
import com.tuyenngoc.gameserver.fight.bullet.ItemVoiRong;
import com.tuyenngoc.gameserver.fight.bullet.ItemXuyenDat;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MissingBulletsTest {

    @Test
    void balloonLazerTargetsClosestPlayerAndTerminatesCleanly() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);

        // Không có player nào -> kết thúc an toàn, không treo vòng lặp
        Player boss = new Player(fm, (byte) 17, (short) 250, (short) 80, (short) 40, (short) 40, 1000, 0);
        BulletManager bm = new BulletManager(fm, map);
        BalloonLazer noTargetLazer = new BalloonLazer(bm, 200, boss, 250, 80);
        bm.addBullet(noTargetLazer);
        bm.updateBullets();
        assertTrue(noTargetLazer.isCollected());

        // Có player đứng trên đất tại (180, 200) -> tia nhảy tới (180, 200) và nổ
        User user = new User(null, null);
        user.setUserId(7);
        Player target = new Player(fm, (byte) 0, (short) 180, (short) 200, (short) 24, (short) 24, 1000, 0);
        target.setUser(user);
        fm.getPlayers()[0] = target;
        setField(fm, "totalPlayers", 1);

        bm.resetBullets();
        BalloonLazer lazer = new BalloonLazer(bm, 200, boss, 250, 80);
        bm.addBullet(lazer);
        bm.updateBullets();

        assertTrue(lazer.isCollected());
        assertEquals(180, lazer.getX());
        assertEquals(200, lazer.getY());
        assertFalse(lazer.getTrajectory().isEmpty());
    }

    @Test
    void itemXuyenDatPassesThroughMapAndStopsAtForceLimitOrPlayerHit() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        // Tường đất dày từ x=100..250, y=0..300
        FightMapManager map = setupMap(fm, 500, 300, 100, 0, 150, 300);
        Player shooter = new Player(fm, (byte) 0, (short) 50, (short) 150, (short) 24, (short) 24, 1000, 0);

        BulletManager bm = new BulletManager(fm, map);
        // force = 20 -> maxFrames = 10; bay xuyên tường (vx = 10 -> x = 150) mà không nổ vào đất
        ItemXuyenDat passThrough = new ItemXuyenDat(bm, 300, shooter, 50, 150, 10, 0, (byte) 20);
        bm.addBullet(passThrough);
        bm.updateBullets();

        assertTrue(passThrough.isCollected());
        assertEquals(150, passThrough.getX(), "Must pass through solid ground up to force/2 frames");
        assertFalse(map.getHoles().isEmpty(), "Passing through ground must dig tunnel holes matching client undergUpdate()");
        assertTrue(map.getHoles().stream().allMatch(h -> h.holeType() == 25), "Tunnel holes must record bullet 25");

        // Đặt mục tiêu đứng sau tường ở (140, 150) -> đạn xuyên đất dừng lại khi trúng mục tiêu
        User enemyUser = new User(null, null);
        enemyUser.setUserId(9);
        Player enemy = new Player(fm, (byte) 0, (short) 140, (short) 155, (short) 24, (short) 24, 1000, 0);
        enemy.setUser(enemyUser);
        fm.getPlayers()[0] = enemy;
        setField(fm, "totalPlayers", 1);

        bm.resetBullets();
        ItemXuyenDat hitEnemy = new ItemXuyenDat(bm, 300, shooter, 50, 150, 10, 0, (byte) 30);
        bm.addBullet(hitEnemy);
        bm.updateBullets();

        assertTrue(hitEnemy.isCollected());
        assertTrue(hitEnemy.getX() >= 125 && hitEnemy.getX() <= 155, "Must stop upon colliding with enemy behind wall");
    }

    @Test
    void itemVoiRongRegistersTornadoDeflectsBulletsAndExpires() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);
        Player shooter = new Player(fm, (byte) 0, (short) 50, (short) 180, (short) 24, (short) 24, 1000, 0);

        BulletManager bm = new BulletManager(fm, map);
        ItemVoiRong tornadoShot = new ItemVoiRong(bm, shooter, 150, 190, 0, 10);
        bm.addBullet(tornadoShot);
        bm.updateBullets();

        assertTrue(bm.hasVoiRong(), "Tornado must be registered when ItemVoiRong lands");
        assertEquals(1, bm.getVoiRongs().size());

        // Đạn bay qua vùng [vr.x - 5, vr.x + 10] bị lệch vx -= 2, vy -= 2
        Bullet probe = new Bullet(bm, (byte) 0, 100, shooter, 150, 100, 10, 0, 0, 0);
        probe.update();
        assertEquals(8, probe.getVx(), "Bullet vx must be deflected by -2 inside tornado");
        assertEquals(-2, probe.getVy(), "Bullet vy must be deflected by -2 inside tornado");

        // Tồn tại 3 lượt (count 3 -> 2 -> 1 -> 0 -> -1 bị xóa)
        for (int i = 0; i < 3; i++) {
            bm.tickVoiRongs();
            assertTrue(bm.hasVoiRong());
        }
        bm.tickVoiRongs();
        assertFalse(bm.hasVoiRong(), "Tornado must expire after its turn duration");
    }

    @Test
    void itemBomHenGioPlacesBombAndDetonatesAfterCountdown() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);
        Player shooter = new Player(fm, (byte) 0, (short) 50, (short) 180, (short) 24, (short) 24, 1000, 0);

        List<String> events = new ArrayList<>();
        IFightManager spyFm = new FightManager(null, null, null) {
            @Override
            public void sendBombPlaced(int bombId, int x, int y) {
                events.add("placed:" + bombId + ":" + x + ":" + y);
            }

            @Override
            public void sendBombExplode(int bombId) {
                events.add("explode:" + bombId);
            }
        };

        BulletManager bm = new BulletManager(spyFm, map);
        ItemBomHenGio bombShot = new ItemBomHenGio(bm, 500, shooter, 150, 190, 0, 10);
        bm.addBullet(bombShot);
        bm.updateBullets();

        assertTrue(bombShot.isCollected());
        assertTrue(map.getHoles().isEmpty(), "Time bomb must not dig hole immediately when planted");

        // Lượt kết thúc phát bắn: bom được kích hoạt (count=5) và gửi gói đặt bom
        bm.tickAndFlushBombs(spyFm);
        assertEquals(List.of("placed:0:150:200"), events);

        // 3 lượt kế tiếp (count 5->4->3->2): chưa nổ
        bm.tickAndFlushBombs(spyFm);
        bm.tickAndFlushBombs(spyFm);
        bm.tickAndFlushBombs(spyFm);
        assertEquals(1, events.size(), "Bomb must not explode before countdown reaches 1");

        // Lượt thứ 4 (count 2->1): kích nổ, đào hố và gửi gói nổ bom
        bm.tickAndFlushBombs(spyFm);
        assertEquals(List.of("placed:0:150:200", "explode:0"), events);
        assertFalse(map.getHoles().isEmpty(), "Detonated time bomb must dig a hole on the map");
    }

    @Test
    void chickyTrungDetectsCollisionWithinInitialEightPixelDrop() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        // Lớp đất mỏng dày 2px ở y=104..105 (nằm trong đoạn rơi 8px từ y=100 -> y=108)
        FightMapManager map = setupMap(fm, 500, 300, 0, 104, 500, 2);
        Player shooter = new Player(fm, (byte) 4, (short) 50, (short) 100, (short) 24, (short) 24, 1000, 0);

        BulletManager bm = new BulletManager(fm, map);
        ChickyTrung egg = new ChickyTrung(bm, (byte) 20, 200, shooter, 150, 100, 0, 0, 10, 30);
        bm.addBullet(egg);
        bm.updateBullets();

        assertTrue(egg.isCollected());
        assertEquals(104, egg.getY(), "Egg must collide with thin ground at y=104 instead of tunneling past it");
    }

    @Test
    void chickyBalanceSplitDamageNoSuperTypeAndPowRadiusOnlyForEgg() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 600, 400, 0, 350, 600, 50);
        Player chicky = new Player(fm, 0, 100, 350, 1000, 1000, (short) 2, (byte) 6, true);
        BulletManager bm = new BulletManager(fm, map);

        // 1. Bắn thường: đạn mẹ = 150, trứng = 240, cả hai đều tắt superType
        bm.addShoot(chicky, (byte) 19, (short) 45, (byte) 20, (byte) 3, (byte) 1);
        bm.updateBullets();
        assertEquals(2, bm.getBullets().size());
        Bullet normalMother = bm.getBullets().get(0);
        Bullet normalEgg = bm.getBullets().get(1);
        assertEquals(150, normalMother.getDamage());
        assertEquals(240, normalEgg.getDamage());
        assertFalse(normalMother.isCanSuperType(), "Chicky mother bullet must disable superType");
        assertFalse(normalEgg.isCanSuperType(), "Chicky egg must disable superType");

        // 2. Item x2: đạn mẹ = 113, trứng = 180 (2 lượt = 586 tối đa)
        bm.resetBullets();
        bm.addShoot(chicky, (byte) 19, (short) 45, (byte) 20, (byte) 3, (byte) 2);
        bm.updateBullets();
        assertEquals(4, bm.getBullets().size());
        assertEquals(113, bm.getBullets().get(0).getDamage());
        assertEquals(180, bm.getBullets().get(2).getDamage());

        // 3. Pow + 200% damagePercent: đạn mẹ = 300*2 = 600, trứng = 480*2 = 960 (chỉ nhân 1 lần)
        chicky.setUsePow(true);
        chicky.setDamagePercent(200);
        bm.resetBullets();
        bm.addShoot(chicky, (byte) 19, (short) 45, (byte) 20, (byte) 3, (byte) 1);
        bm.updateBullets();
        assertEquals(2, bm.getBullets().size());
        assertEquals(600, bm.getBullets().get(0).getDamage());
        assertEquals(960, bm.getBullets().get(1).getDamage());

        // 4. Pow x2 bán kính nổ chỉ áp dụng cho trứng (bullId=20), không áp dụng cho đạn mẹ (bullId=19)
        chicky.setDamagePercent(100);
        Player target = new Player(fm, 1, 200, 350, 1000, 1000, (short) 0, (byte) 0, false);

        // Đạn mẹ (impactRadius=13, không x2 khi Pow): nổ cách tâm 25px -> distance - 12 = 13 -> 0 sát thương
        Bullet powMother = new Bullet(bm, (byte) 19, 300, chicky, 225, 338, 0, 0, 20, 50);
        target.collision((short) 225, (short) 338, powMother);
        assertEquals(1000, target.getHp(), "Chicky Pow mother bullet must NOT double impactRadius");

        // Trứng (impactRadius=18 -> 36 khi Pow): nổ cách tâm 30px -> giảm 18/36 = 50% -> gây 240 sát thương
        ChickyTrung powEgg = new ChickyTrung(bm, (byte) 20, 480, chicky, 230, 338, 0, 0, 10, 30);
        target.collision((short) 230, (short) 338, powEgg);
        assertEquals(760, target.getHp(), "Chicky Pow egg must keep doubled impactRadius (36px)");
    }

    @Test
    void allPlayableCharactersUseBalancedPowDamages() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 600, 400, 0, 350, 600, 50);
        BulletManager bm = new BulletManager(fm, map);

        // characterId -> {expectedCount, expectedDamagePerBullet} cho các nhân vật không tách đạn
        int[][] simpleCases = {
                {0, 1, 800}, // Gunner: 800
                {1, 6, 135}, // Miss 6: 6 * 135 = 810
                {2, 7, 120}, // Electician: 7 * 120 = 840
                {3, 4, 210}, // King Kong: 4 * 210 = 840
                {4, 3, 270}, // Rocketer: 3 * 270 = 810
                {5, 5, 170}, // Granos: 5 * 170 = 850
                {7, 1, 800}, // Tarzan: 800
                {9, 1, 860}  // Magenta: 860
        };

        for (int[] c : simpleCases) {
            byte chId = (byte) c[0];
            byte bullId = (byte) BulletFactory.getDefaultBulletId(chId);
            Player pl = new Player(fm, 0, 100, 350, 1000, 1000, (short) 0, chId, true);
            pl.setUsePow(true);

            List<Bullet> bullets = BulletFactory.createBullets(bm, pl, bullId, (short) 45, (byte) 20, (byte) 0, (byte) 1);
            assertEquals(c[1], bullets.size(), "Pow bullet count mismatch for characterId=" + chId);
            for (Bullet b : bullets) {
                assertEquals(c[2], b.getDamage(), "Pow damage mismatch for characterId=" + chId);
            }
        }

        // Apache (id=8): đạn mẹ + 3 đạn con đều 230 (3 con = 690, full 4 = 920)
        Player apache = new Player(fm, 0, 100, 350, 1000, 1000, (short) 0, (byte) 8, true);
        apache.setUsePow(true);
        bm.resetBullets();
        bm.addShoot(apache, (byte) 17, (short) 45, (byte) 20, (byte) 3, (byte) 1);
        bm.updateBullets();
        assertEquals(4, bm.getBullets().size(), "Apache Pow must produce 1 mother + 3 child bullets");
        for (Bullet b : bm.getBullets()) {
            assertEquals(230, b.getDamage(), "Each Apache Pow bullet must deal 230 damage");
        }
    }

    @Test
    void itemTenLuaDisablesParentCollisionAndSplitsOnlyOnce() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);
        BulletManager bm = new BulletManager(fm, map);
        Player shooter = new Player(fm, (byte) 0, (short) 50, (short) 100, (short) 24, (short) 24, 1000, 0);

        ItemTenLua parent = new ItemTenLua(bm, 150, shooter, 50, 100, 10, -5, (byte) 3);
        assertFalse(parent.isCanCollide());

        bm.addBullet(parent);
        bm.updateBullets();

        // 1 viên mẹ + đúng 4 viên con (khớp client BM.java nBull = 5, không tách lần 2 khi viên mẹ chạm đất)
        assertEquals(5, bm.getBullets().size(), "ItemTenLua must split into 4 children (5 trajectories total) at most once");
    }

    @Test
    void balloonLazerFallsToGroundWhenTargetIsInvisibleInMidAir() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);

        User user = new User(null, null);
        user.setUserId(11);
        Player target = new Player(fm, (byte) 0, (short) 180, (short) 120, (short) 24, (short) 24, 1000, 0);
        target.setUser(user);
        target.setInvisibleCount((byte) 3); // Vô hình -> isCollision() trả về false
        fm.getPlayers()[0] = target;
        setField(fm, "totalPlayers", 1);

        Player boss = new Player(fm, (byte) 17, (short) 250, (short) 80, (short) 40, (short) 40, 1000, 0);
        BulletManager bm = new BulletManager(fm, map);
        BalloonLazer lazer = new BalloonLazer(bm, 200, boss, 250, 80);
        bm.addBullet(lazer);
        bm.updateBullets();

        assertTrue(lazer.isCollected(), "BalloonLazer must not infinite-loop when target is invisible in mid-air");
        assertEquals(180, lazer.getX());
        assertEquals(200, lazer.getY(), "BalloonLazer must fall onto ground below target");
    }

    @Test
    void itemVoiRongAndItemBomHenGioIgnoreOutOfBoundsImpact() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 290, 100, 10);
        Player shooter = new Player(fm, (byte) 0, (short) 490, (short) 100, (short) 24, (short) 24, 1000, 0);

        BulletManager bm = new BulletManager(fm, map);
        bm.addBullet(new ItemVoiRong(bm, shooter, 490, 100, 50, 0));
        bm.addBullet(new ItemBomHenGio(bm, 500, shooter, 490, 100, 50, 0));
        bm.updateBullets();

        assertFalse(bm.hasVoiRong(), "Out-of-bounds ItemVoiRong must not spawn a tornado");
        bm.tickAndFlushBombs(fm);
        assertTrue(bm.getActiveBombs().isEmpty(), "Out-of-bounds ItemBomHenGio must not plant a bomb");
    }

    @Test
    void multipleTimeBombsOnStaggeredTurnsKeepIndependentIdsAndCountdowns() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);
        Player shooter = new Player(fm, (byte) 0, (short) 50, (short) 180, (short) 24, (short) 24, 1000, 0);

        List<String> events = new ArrayList<>();
        IFightManager spyFm = new FightManager(null, null, null) {
            @Override
            public void sendBombPlaced(int bombId, int x, int y) {
                events.add("placed:" + bombId);
            }

            @Override
            public void sendBombExplode(int bombId) {
                events.add("explode:" + bombId);
            }
        };

        BulletManager bm = new BulletManager(spyFm, map);

        // Lượt 1: đặt bom 0
        bm.addBullet(new ItemBomHenGio(bm, 500, shooter, 150, 190, 0, 10));
        bm.updateBullets();
        bm.resetBullets();
        bm.tickAndFlushBombs(spyFm); // placed:0 (count=5)

        // Lượt 2: bom 0 (5->4), đặt bom 1 (count=5)
        bm.addBullet(new ItemBomHenGio(bm, 500, shooter, 250, 190, 0, 10));
        bm.updateBullets();
        bm.resetBullets();
        bm.tickAndFlushBombs(spyFm); // placed:1

        // Lượt 3: bom 0 (4->3), bom 1 (5->4)
        bm.tickAndFlushBombs(spyFm);
        // Lượt 4: bom 0 (3->2), bom 1 (4->3)
        bm.tickAndFlushBombs(spyFm);
        assertEquals(List.of("placed:0", "placed:1"), events);

        // Lượt 5: bom 0 nổ (2->1), bom 1 còn (3->2)
        bm.tickAndFlushBombs(spyFm);
        assertEquals(List.of("placed:0", "placed:1", "explode:0"), events);

        // Lượt 6: bom 1 nổ (2->1) giữ nguyên id=1
        bm.tickAndFlushBombs(spyFm);
        assertEquals(List.of("placed:0", "placed:1", "explode:0", "explode:1"), events);
        assertTrue(bm.getActiveBombs().isEmpty());
    }

    @Test
    void itemXuyenDatWithZeroForceStillTerminatesSafely() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);
        Player shooter = new Player(fm, (byte) 0, (short) 50, (short) 100, (short) 24, (short) 24, 1000, 0);

        BulletManager bm = new BulletManager(fm, map);
        ItemXuyenDat zeroForce = new ItemXuyenDat(bm, 200, shooter, 50, 100, 5, 0, (byte) 0);
        bm.addBullet(zeroForce);
        bm.updateBullets();

        assertTrue(zeroForce.isCollected());
    }

    @Test
    void timeBombDoesNotInheritLaterPowRadiusOrClanBonus() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);
        BulletManager bm = new BulletManager(fm, map);

        // King Kong (id=3) có item clan Pow (4: +5%, 11: +10%)
        Player shooter = new Player(fm, 0, 100, 200, 1000, 1000, (short) 0, (byte) 3, true);
        boolean[] clanItems = new boolean[16];
        clanItems[4] = true;
        clanItems[11] = true;
        shooter.setClanItems(clanItems);
        shooter.setUsedItemId((byte) 31); // Item bom hẹn giờ

        // Đặt bom tại x=200, rơi chạm đất y=200
        ItemBomHenGio bomb = new ItemBomHenGio(bm, BulletDamage.ITEM_TIME_BOMB.damage(), shooter, 200, 190, 0, 10);
        bm.addBullet(bomb);
        bm.updateBullets();
        bm.resetBullets();

        // Lượt sau trước khi bom nổ, chủ bom bật Pow
        shooter.resetValueInNewTurn();
        shooter.setUsePow(true);

        // Mục tiêu A ở khoảng cách 90px (ngoài bán kính thường 70+12=82, nhưng trong bán kính x2 140+12=152)
        Player farTarget = new Player(fm, 1, 290, 200, 1000, 1000, (short) 0, (byte) 0, false);
        // Mục tiêu B đứng ngay điểm nổ (khoảng cách ~12px <= width/2) -> phải chịu đúng 600 damage, không cộng clan Pow
        Player closeTarget = new Player(fm, 2, 200, 200, 1000, 1000, (short) 0, (byte) 0, false);

        fm.getPlayers()[0] = shooter;
        fm.getPlayers()[1] = farTarget;
        fm.getPlayers()[2] = closeTarget;
        setField(fm, "totalPlayers", 3);

        // Tick đến khi bom nổ
        bm.tickAndFlushBombs(null); // activate (count=5)
        bm.tickAndFlushBombs(null); // 4
        bm.tickAndFlushBombs(null); // 3
        bm.tickAndFlushBombs(null); // 2
        bm.tickAndFlushBombs(null); // 1 -> explode

        assertEquals(1000, farTarget.getHp(), "Time bomb must NOT double impactRadius from shooter's later Pow");
        assertEquals(400, closeTarget.getHp(), "Time bomb must NOT gain clan Pow damage bonuses from shooter's later Pow");
    }

    @Test
    void emptyShootClearsLuckyFlags() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        setupMap(fm, 500, 300, 0, 200, 500, 50);
        setField(fm, "phase", FightPhase.PLAYER_ACTION);

        Player p0 = new Player(fm, 0, 100, 200, 1000, 1000, (short) 0, (byte) 0, true);
        Player p1 = new Player(fm, 1, 200, 200, 1000, 1000, (short) 0, (byte) 0, false);
        p0.setUser(new User(null, null));
        p1.setUser(new User(null, null));
        p0.setLuck(1_000_000_000);
        p1.setLuck(1_000_000_000);
        fm.getPlayers()[0] = p0;
        fm.getPlayers()[1] = p1;
        setField(fm, "totalPlayers", 2);

        // bullId=99 không hợp lệ -> addShoot trả 0 viên đạn -> phải dọn sạch cờ isLucky
        fm.createShoot(p0, (byte) 99, (short) 45, (byte) 10, (byte) 0, (byte) 1, false);

        assertFalse(p0.isLucky(), "Shooter lucky flag must be cleared when shot produces 0 bullets");
        assertFalse(p1.isLucky(), "Other players' lucky flags must be cleared when shot produces 0 bullets");
    }

    private static FightMapManager setupMap(FightManager fm, int mapW, int mapH,
                                            int tileX, int tileY, int tileW, int tileH) throws Exception {
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) mapW);
        setField(map, "height", (short) mapH);
        int[] pixels = new int[tileW * tileH];
        Arrays.fill(pixels, 0xFF00FF00);
        map.addNewTiles(new MapTile(1, (short) tileX, (short) tileY, new ImageData(tileW, tileH, pixels), true));
        return map;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
