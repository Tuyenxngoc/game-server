package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.*;
import com.tuyenngoc.gameserver.fight.bullet.ItemBomHenGio;
import com.tuyenngoc.gameserver.fight.bullet.ItemBomMu;
import com.tuyenngoc.gameserver.fight.bullet.ItemDongBang;
import com.tuyenngoc.gameserver.fight.bullet.ItemKhoanDat;
import com.tuyenngoc.gameserver.fight.bullet.ItemKhoanDat2;
import com.tuyenngoc.gameserver.fight.bullet.ItemKhoiDoc;
import com.tuyenngoc.gameserver.fight.bullet.ItemTenLua;
import com.tuyenngoc.gameserver.fight.bullet.ItemToNhen;
import com.tuyenngoc.gameserver.fight.bullet.ItemXuyenDat;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpecialBulletMapDiggingTest {

    @Test
    void itemKhoangDat2DigsTunnelAlongFlightAndExplodesOnPlayerHit() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        // Tường đất dày ở x = 100..220, y = 0..300
        FightMapManager map = setupMap(fm, 500, 300, 100, 0, 120, 300);
        Player shooter = createPlayer(fm, 1, (byte) 0, (short) 50, (short) 150);

        BulletManager bm = new BulletManager(fm, map);
        // Bắn ngang xuyên qua tường đất -> đạn không dừng ở mép tường mà đào hầm qua đất
        ItemKhoanDat2 drill = new ItemKhoanDat2(bm, 500, shooter, 50, 150, 15, 0);
        bm.addBullet(drill);
        bm.updateBullets();

        assertTrue(drill.isCollected());
        assertTrue(drill.getX() > 220, "ItemKhoangDat2 must pass all the way through terrain");
        assertFalse(map.getHoles().isEmpty(), "ItemKhoangDat2 must dig holes along terrain path");
        assertTrue(map.getHoles().stream().allMatch(h -> h.holeType() == 52));
        // Kiểm tra thực sự có pixel đã bị khoét rỗng trên đường bay trong tường
        assertFalse(map.isCollision((short) 110, (short) 150), "Tunnel pixel along flight path must be cleared");
    }

    @Test
    void itemXuyenDatDigsTunnelWithoutDuplicateFinalTrajectoryPoint() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 100, 0, 150, 300);
        Player shooter = createPlayer(fm, 1, (byte) 0, (short) 50, (short) 150);

        BulletManager bm = new BulletManager(fm, map);
        ItemXuyenDat bullet = new ItemXuyenDat(bm, 500, shooter, 50, 150, 10, 0, (byte) 20);
        bm.addBullet(bullet);
        bm.updateBullets();

        assertTrue(bullet.isCollected());
        List<Point> traj = bullet.getTrajectory();
        assertEquals(10, traj.size(), "Trajectory must have exact maxFrames points without duplicating last point");
        assertFalse(map.getHoles().isEmpty());
        // Tại x = 100 (frame 5), tâm (100, 149..150) nằm trong tường -> đã bị khoét
        Point inWall = traj.get(4);
        assertFalse(map.isCollision((short) inWall.getX(), (short) inWall.getY()));
    }

    @Test
    void itemKhoangDatDigsAtCheckYMinus5MatchingClientHoleBulletUpdate() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        // Mặt đất bắt đầu từ y = 100..250
        FightMapManager map = setupMap(fm, 500, 300, 0, 100, 500, 150);
        Player shooter = createPlayer(fm, 1, (byte) 0, (short) 150, (short) 100);

        BulletManager bm = new BulletManager(fm, map);
        // Khởi tạo tại y = player.y + 8 = 108; frame 1: checkY = 110 -> tâm hố đầu là 110 - 5 = 105 (mask h32x26 khoét tới ~y=117).
        // Với force = 6 (maxFrame = 12), checkY đi tới 132 -> phải đào thêm hố mới sau khi vượt đáy hố đầu.
        ItemKhoanDat drill = new ItemKhoanDat(bm, shooter, (byte) 6);
        bm.addBullet(drill);
        bm.updateBullets();

        assertTrue(drill.isCollected());
        assertEquals(12, drill.getTrajectory().size());
        assertEquals(108, drill.getTrajectory().get(0).getY());

        assertTrue(map.getHoles().size() >= 2, "Must dig multiple holes as drill passes below the first hole");
        assertEquals(105, map.getHoles().get(0).y(), "First hole center must be (y + 2) - 5 = 105 matching client");
        assertTrue(map.getHoles().get(1).y() > 105, "Subsequent hole must dig deeper matching client");

        // force = 0 vẫn phải kết thúc an toàn, không lặp vô hạn
        bm.resetBullets();
        ItemKhoanDat zeroForce = new ItemKhoanDat(bm, shooter, (byte) 0);
        bm.addBullet(zeroForce);
        bm.updateBullets();
        assertTrue(zeroForce.isCollected());
    }

    @Test
    void itemToNhenAddsWebTileWithoutDiggingMapHole() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);
        Player shooter = createPlayer(fm, 1, (byte) 0, (short) 50, (short) 180);

        int tilesBefore = map.getMapTiles().size();
        BulletManager bm = new BulletManager(fm, map);
        ItemToNhen web = new ItemToNhen(bm, 300, shooter, 150, 190, 0, 10);
        bm.addBullet(web);
        bm.updateBullets();

        assertTrue(web.isCollected());
        assertTrue(map.getHoles().isEmpty(), "Spider web bullet must not dig holes on the map");
        assertEquals(tilesBefore + 1, map.getMapTiles().size(), "Spider web bullet must append one web tile");

        // Bay ra ngoài biên bản đồ -> không thêm tile mạng nhện
        bm.resetBullets();
        ItemToNhen outOfBounds = new ItemToNhen(bm, 300, shooter, 490, 100, 50, 0);
        bm.addBullet(outOfBounds);
        bm.updateBullets();
        assertEquals(tilesBefore + 1, map.getMapTiles().size(), "Out-of-bounds spider web must not add tile");
    }

    @Test
    void smokeFreezeAndPoisonBulletsDigMapLikeClientAndApplyStatusEffects() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);
        Player shooter = createPlayer(fm, 1, (byte) 0, (short) 50, (short) 200);
        Player target = createPlayer(fm, 2, (byte) 1, (short) 150, (short) 200);
        fm.getPlayers()[0] = shooter;
        fm.getPlayers()[1] = target;
        setField(fm, "totalPlayers", 2);

        BulletManager bm = new BulletManager(fm, map);

        // 1. Bom mù (51): đào hố + gây mù, không mất máu (damage = 0)
        bm.addBullet(new ItemBomMu(bm, shooter, 150, 195, 0, 5));
        bm.updateBullets();
        assertEquals(1, map.getHoles().size());
        assertEquals(51, map.getHoles().get(0).holeType());
        assertEquals(5, target.getEyeSmokeCount());
        assertEquals(1000, target.getHp(), "Smoke bomb must deal 0 damage");

        // 2. Đóng băng (54): mục tiêu đang dính bom mù vẫn bị bắn trúng bình thường + đào hố + đóng băng (damage = 0)
        bm.resetBullets();
        bm.addBullet(new ItemDongBang(bm, shooter, 150, 195, 0, 5));
        bm.updateBullets();
        assertTrue(map.getHoles().stream().anyMatch(h -> h.holeType() == 54));
        assertEquals(5, target.getFreezeCount());
        assertEquals(1000, target.getHp(), "Freeze bomb must deal 0 damage");

        // 3. Khói độc (55): đào hố + gây độc + gây sát thương
        bm.resetBullets();
        bm.addBullet(new ItemKhoiDoc(bm, 150, shooter, 150, 195, 0, 5));
        bm.updateBullets();
        assertTrue(map.getHoles().stream().anyMatch(h -> h.holeType() == 55));
        assertTrue(target.isPoisoned());
        assertTrue(target.getHp() < 1000, "Poison bomb must apply its configured impact damage");
    }

    @Test
    void timeBombFallsOntoLowerPlatformWhenUpperGroundIsDestroyedBeforeDetonation() throws Exception {
        List<String> events = new ArrayList<>();
        FightManager fm = new FightManager(null, null, null) {
            @Override
            public void sendBombPlaced(int bombId, int x, int y) {
                events.add("placed:" + bombId + ":" + x + ":" + y);
            }

            @Override
            public void sendBombExplode(int bombId) {
                events.add("explode:" + bombId);
            }
        };
        FightMapManager map = fm.getFightMapManager();
        setField(map, "width", (short) 500);
        setField(map, "height", (short) 300);

        // Hai tầng đất: tầng trên y = 150..160 (dày 10px), tầng dưới y = 220..260
        int[] upperPixels = new int[500 * 10];
        Arrays.fill(upperPixels, 0xFF00FF00);
        MapTile upperTile = new MapTile(1, (short) 0, (short) 150, new ImageData(500, 10, upperPixels), true);

        int[] lowerPixels = new int[500 * 40];
        Arrays.fill(lowerPixels, 0xFF00FF00);
        MapTile lowerTile = new MapTile(2, (short) 0, (short) 220, new ImageData(500, 40, lowerPixels), true);

        map.addNewTiles(upperTile);
        map.addNewTiles(lowerTile);

        Player shooter = createPlayer(fm, 1, (byte) 0, (short) 50, (short) 150);
        BulletManager bm = new BulletManager(fm, map);

        // Đặt bom lên tầng trên (150, 150)
        bm.addBullet(new ItemBomHenGio(bm, 600, shooter, 150, 145, 0, 5));
        bm.updateBullets();
        bm.tickAndFlushBombs(fm);
        assertEquals(List.of("placed:0:150:150"), events);

        // Phá rỗng toàn bộ tầng trên bên dưới bom (dải rộng > 14px)
        Arrays.fill(upperTile.getImage().getPixelData(), 0);

        // Lượt tiếp theo bom phải rơi xuống tầng dưới y = 220
        bm.tickAndFlushBombs(fm);
        assertEquals(1, bm.getActiveBombs().size());
        assertEquals(220, bm.getActiveBombs().get(0).Y, "Bomb must fall onto lower terrain at y=220");

        // Chạy hết đếm ngược để nổ -> lỗ bom phải đào tại tầng dưới y = 220
        bm.tickAndFlushBombs(fm);
        bm.tickAndFlushBombs(fm);
        bm.tickAndFlushBombs(fm);
        assertEquals(List.of("placed:0:150:150", "explode:0"), events);
        assertFalse(map.getHoles().isEmpty());
        assertEquals(220, map.getHoles().get(0).y(), "Detonated bomb must dig hole at fallen y=220");
    }

    @Test
    void timeBombFallingOffMapExplodesWithoutDiggingHole() throws Exception {
        List<String> events = new ArrayList<>();
        FightManager fm = new FightManager(null, null, null) {
            @Override
            public void sendBombPlaced(int bombId, int x, int y) {
                events.add("placed:" + bombId);
            }

            @Override
            public void sendBombExplode(int bombId) {
                events.add("explode:" + bombId);
            }
        };
        FightMapManager map = setupMap(fm, 500, 300, 0, 150, 500, 10);
        Player shooter = createPlayer(fm, 1, (byte) 0, (short) 50, (short) 150);
        BulletManager bm = new BulletManager(fm, map);

        bm.addBullet(new ItemBomHenGio(bm, 600, shooter, 150, 145, 0, 5));
        bm.updateBullets();
        bm.tickAndFlushBombs(fm);

        // Xóa sạch toàn bộ đất dưới bom -> bom rơi xuống vực
        Arrays.fill(map.getMapTiles().get(0).getImage().getPixelData(), 0);

        for (int i = 0; i < 4; i++) {
            bm.tickAndFlushBombs(fm);
        }

        assertEquals(List.of("placed:0", "explode:0"), events, "Client must still receive explode packet to remove TimeBomb");
        assertTrue(map.getHoles().isEmpty(), "Bomb fallen into abyss must not dig any map hole");
    }

    @Test
    void itemTenLuaParentDigsMapHoleOnGroundImpactWithoutDirectPlayerDamage() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 200, 500, 50);
        Player shooter = createPlayer(fm, 1, (byte) 0, (short) 50, (short) 180);
        Player target = createPlayer(fm, 2, (byte) 1, (short) 150, (short) 200);
        fm.getPlayers()[0] = shooter;
        fm.getPlayers()[1] = target;
        setField(fm, "totalPlayers", 2);

        BulletManager bm = new BulletManager(fm, map);
        // Bắn sát đất (y=195, vy=5) để viên mẹ 26 chạm đất ngay frame 1 (trước khi force=10)
        ItemTenLua parent = new ItemTenLua(bm, 150, shooter, 150, 195, 0, 5, (byte) 10);
        assertFalse(parent.isCanCollide());
        bm.addBullet(parent);
        parent.update();

        assertTrue(parent.isCollected());
        assertEquals(5, bm.getBullets().size(), "Must spawn 4 child bullets on ground hit (matching client nBull=5)");
        assertTrue(map.getHoles().stream().anyMatch(h -> h.holeType() == 26),
                "Parent bullet 26 must dig hole at impact point matching client Bullet.explode case 26");
        assertEquals(1000, target.getHp(), "Parent bullet 26 must not deal direct damage (only children deal damage)");
    }

    @Test
    void bulletOutOfBoundsMatchesClientMarginsForNormalAndChickyBullets() throws Exception {
        FightManager fm = new FightManager(null, null, null);
        FightMapManager map = setupMap(fm, 500, 300, 0, 250, 500, 50);
        Player shooter = createPlayer(fm, 1, (byte) 0, (short) 50, (short) 100);
        BulletManager bm = new BulletManager(fm, map);

        // Đạn thường (bullId = 0): vượt quá -100 theo X là dừng ngay
        Bullet normal = new Bullet(bm, (byte) 0, 100, shooter, -101, 100, -5, 0, 0, 0);
        normal.update();
        assertTrue(normal.isCollected(), "Normal bullet must stop outside ±100 horizontal margin");

        // Đạn Chicky (bullId = 19): biên ngang là ±500 nên tại x = -250 vẫn tiếp tục bay
        Bullet chickyInside = new Bullet(bm, (byte) 19, 100, shooter, -250, 100, -5, 0, 0, 0);
        chickyInside.update();
        assertFalse(chickyInside.isCollected(), "Chicky bullet 19 must remain active within ±500 margin");

        Bullet chickyOutside = new Bullet(bm, (byte) 19, 100, shooter, -501, 100, -5, 0, 0, 0);
        chickyOutside.update();
        assertTrue(chickyOutside.isCollected(), "Chicky bullet 19 must stop outside ±500 margin");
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

    private static Player createPlayer(FightManager fm, int userId, byte index, short x, short y) {
        User u = new User(null, null);
        u.setUserId(userId);
        Player p = new Player(fm, (byte) 0, x, y, (short) 24, (short) 24, 1000, 0);
        p.setUser(u);
        p.setIndex(index);
        p.setDamagePercent(100);
        return p;
    }

    private static void setField(Object target, String name, Object value) throws Exception {
        Field field = target.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(target, value);
    }
}
