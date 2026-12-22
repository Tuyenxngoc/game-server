package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;

public class ItemKhoanDat2 extends Bullet {
    public ItemKhoanDat2(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 52, damage, player, x, y, vx, vy, 10, 100);
        this.canPassThroughMap = true;
    }

    @Override
    public void update() {
        frame++;
        trajectory.add(new Point(x, y));

        FightMapManager map = bulletManager.getFightMapManager();
        // Khớp Bullet.fixedUpdate() trên client: mỗi frame đạn 52 nằm trong đất đều đào lỗ h36x30 (mask 3)
        if (map.isCollision(x, y)) {
            map.collision(x, y, this);
        }

        // Khớp biên loại bỏ đạn trên client (±100 theo X, +100 theo Y)
        if (x < -100 || x > map.getWidth() + 100 || y > map.getHeight() + 100) {
            isCollected = true;
            return;
        }

        short preX = x;
        short preY = y;
        x += vx;
        y += vy;

        // Xuyên địa hình nhưng dừng và kích nổ khi chạm người chơi
        short[] collisionResult = bulletManager.getCollisionPoint(this, preX, preY, x, y, canPassThroughPlayers, true);
        if (collisionResult != null) {
            isCollected = true;
            short cx = collisionResult[0];
            short cy = collisionResult[1];
            if (cx != preX || cy != preY) {
                trajectory.add(new Point(cx, cy));
            }
            x = cx;
            y = cy;
            if (canCollide) {
                bulletManager.handleCollision(x, y, this);
            }
            return;
        }

        updateAcceleration();
        applyGravityFieldEffect();
    }
}