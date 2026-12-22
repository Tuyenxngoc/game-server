package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;

public class BalloonLazer extends Bullet {
    public BalloonLazer(BulletManager bulletManager, int damage, Player player, int x, int y) {
        super(bulletManager, (byte) 45, damage, player, x, y, 0, 0, 0, 100);
        this.canSuperType = false;
    }

    @Override
    public void update() {
        frame++;
        // Chỉ nhảy tới mục tiêu gần nhất ở frame đầu; các frame sau rơi theo trọng lực để không lặp vô hạn nếu mục tiêu đang vô hiệu va chạm
        if (frame == 1 && bulletManager.getFightManager() instanceof IFightManager fm) {
            Player target = fm.findClosestPlayer(x, y);
            if (target == null) {
                isCollected = true;
                return;
            }
            x = target.getX();
            y = target.getY();
        }
        trajectory.add(new Point(x, y));

        FightMapManager map = bulletManager.getFightMapManager();
        if (x < -200 || x > map.getWidth() + 200 || y > map.getHeight() + 200) {
            isCollected = true;
            return;
        }

        short preX = x;
        short preY = y;
        y += vy;

        short[] collisionResult = bulletManager.getCollisionPoint(this, preX, preY, x, y, canPassThroughPlayers, canPassThroughMap);
        if (collisionResult != null) {
            isCollected = true;
            x = collisionResult[0];
            y = collisionResult[1];
            trajectory.add(new Point(x, y));
            if (canCollide) {
                bulletManager.handleCollision(x, y, this);
            }
            return;
        }

        updateAcceleration();
    }
}
