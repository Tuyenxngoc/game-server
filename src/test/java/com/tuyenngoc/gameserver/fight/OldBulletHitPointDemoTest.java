package com.tuyenngoc.gameserver.fight;

import com.tuyenngoc.gameserver.fight.*;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Chạy thật Bullet.update() của logic cũ trên map giả để xem điểm cuối của trajectory
 * (điểm mà client sẽ cho nổ) có trùng điểm server xử lý va chạm hay không.
 */
class OldBulletHitPointDemoTest {

    /** Bắn ngang từ (100,100) với vx = 10, tường dựng đứng bắt đầu tại wallX. */
    private static Bullet shootAtWall(int wallX) {
        FightMapManager map = new FightMapManager();
        int[] pixels = new int[10 * 200];
        Arrays.fill(pixels, 0xff000000); // toàn pixel đặc
        map.addNewTiles(new MapTile(-1, (short) wallX, (short) 0, new ImageData(10, 200, pixels), false));

        IFightBase fight = new IFightBase() {
            public void startGame() {}
            public void handlePlayerShoot(int u, byte b, short x, short y, short a, byte f, byte f2, byte n) {}
            public void sendMessageUpdateXY(int index) {}
            public FightMapManager getFightMapManager() { return map; }
            public Player[] getPlayers() { return new Player[0]; }
            public int getTotalPlayers() { return 0; }
            public byte getWindX() { return 0; }
            public byte getWindY() { return 0; }
            public void doNextTurn() {}
            public Player getPlayerTurn() { return null; }
        };

        BulletManager manager = new BulletManager(fight, map);
        Player shooter = new Player(fight, (byte) 0, (short) 0, (short) 0, (short) 24, (short) 24, 1000, 0);
        Bullet bullet = new Bullet(manager, (byte) 0, 0, shooter, 100, 100, 10, 0, 0, 0);
        bullet.setCanCollide(false); // bỏ phần đục đất/sát thương, chỉ xem quỹ đạo
        manager.addBullet(bullet);
        manager.updateBullets();
        return bullet;
    }

    private static void report(String name, int wallX, Bullet b) {
        List<Point> t = b.getTrajectory();
        Point last = t.get(t.size() - 1);
        System.out.printf("%n[%s] tường tại x=%d%n", name, wallX);
        System.out.println("  trajectory gửi client : " + t);
        System.out.printf("  server nổ tại         : (%d,%d)%n", b.getX(), b.getY());
        System.out.printf("  client nổ tại (cuối)  : (%d,%d)%n", last.getX(), last.getY());
    }

    @Test
    void wallInTheMiddleOfAStep() {
        Bullet b = shootAtWall(105);
        report("A - đụng giữa bước", 105, b);
        Point last = b.getTrajectory().get(b.getTrajectory().size() - 1);
        assertEquals(b.getX(), last.getX(), "client phải nổ đúng chỗ server nổ");
    }

    @Test
    void wallExactlyAtTheEndOfAStep() {
        Bullet b = shootAtWall(110);
        report("B - đụng đúng cuối bước", 110, b);
        Point last = b.getTrajectory().get(b.getTrajectory().size() - 1);
        assertEquals(b.getX(), last.getX(), "client phải nổ đúng chỗ server nổ");
    }
}
