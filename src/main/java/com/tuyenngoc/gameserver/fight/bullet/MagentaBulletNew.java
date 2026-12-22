package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;
import com.tuyenngoc.gameserver.util.Utils;

public class MagentaBulletNew extends Bullet {
    private static final int MAX_LASER_STEPS = 3000;
    private static final int MIN_UPWARD_LASER_Y = -1500;

    private final int force;

    public MagentaBulletNew(BulletManager bulletManager, byte bullId, int damage, Player player, int x, int y, int vx, int vy, byte force) {
        super(bulletManager, bullId, damage, player, x, y, vx, vy, 40, 70);
        this.force = force;
        this.canSuperType = false;
    }

    @Override
    public void update() {
        super.update();

        // Viên đạn đã đạt đỉnh khi vy >= 0 (chỉ chiếu laser nếu chưa va chạm/ra biên trước đó)
        if (!isCollected && vy >= 0) {
            isCollected = true; // Kết thúc viên đạn khi đạt đỉnh

            // Lưu lại tọa độ tại đỉnh
            trajectory.add(new Point(x, y));

            // Tính toán sau khi đạt đỉnh
            Point first = trajectory.getFirst();
            Point last = trajectory.getLast();

            int deltaX = last.getX() - first.getX();
            int deltaY = last.getY() - first.getY();

            int arg = Utils.getArg(deltaX, deltaY);
            deltaX = (force * Utils.cos(arg)) >> 10;
            deltaY = (force * Utils.sin(arg)) >> 10;

            // Tránh lặp vô hạn khi vector bước tia laser bằng (0, 0) (vd: force = 0 ở chế độ luyện tập)
            if (deltaX == 0 && deltaY == 0) {
                return;
            }

            int newX = last.getX();
            int newY = last.getY();
            int mapWidth = bulletManager.getFightMapManager().getWidth();
            int mapHeight = bulletManager.getFightMapManager().getHeight();

            for (int step = 0; step < MAX_LASER_STEPS; step++) {
                if (newX < -100 || newX > mapWidth + 100 || newY > mapHeight + 100
                        || (deltaY > 0 && newY < MIN_UPWARD_LASER_Y)) {
                    break;
                }
                int nextX = newX + deltaX;
                int nextY = newY - deltaY;
                short[] collisionResult = bulletManager.getCollisionPoint(
                        this, (short) newX, (short) newY, (short) nextX, (short) nextY, false, false);
                if (collisionResult != null) {
                    newX = collisionResult[0];
                    newY = collisionResult[1];

                    if (canCollide) {
                        bulletManager.handleCollision((short) newX, (short) newY, this);
                    }

                    break;
                }

                newX = nextX;
                newY = nextY;
            }

            trajectory.add(new Point(newX, newY));

            dXLaser = (byte) deltaX;
            dYLaser = (byte) deltaY;
        }
    }
}