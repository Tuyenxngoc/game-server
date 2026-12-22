package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.fight.Point;

public class ItemMuaDan extends Bullet {
    private final int baseDamage;

    public ItemMuaDan(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 28, damage, player, x, y, vx, vy, 0, 20);
        this.baseDamage = damage;
        this.canCollide = false;
        this.canSuperType = false;
    }

    @Override
    public void update() {
        super.update();
        if (isMaxY) {
            isCollected = true;
        }

        if (isCollected) {
            FightMapManager map = bulletManager.getFightMapManager();
            if (!isOutOfBounds(bullId, x, y, map.getWidth(), map.getHeight())) {
                for (int i = 0; i < 20; i++) {// freeze the position for a moment
                    trajectory.add(new Point(x, y));
                }
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x + 18, y - 20, 2, -1, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x - 19, y - 20, -3, -1, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x + 16, y - 23, 3, -2, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x - 17, y - 23, 4, -2, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x + 14, y - 26, 3, -3, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x - 15, y - 26, -4, -3, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x + 11, y - 28, 3, -4, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x - 12, y - 28, -4, -4, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x + 8, y - 30, 2, -5, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x - 9, y - 30, -3, -5, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x + 5, y - 31, 1, -6, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x - 6, y - 31, -2, -6, 15, 60));
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 29, baseDamage, player, x - 2, y - 31, 1, -7, 15, 60));
            }
        }
    }
}