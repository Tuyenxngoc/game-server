package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;

public class ItemSaoBang extends Bullet {
    private final int baseDamage;

    public ItemSaoBang(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 23, damage, player, x, y, vx, vy, 20, 100);
        this.baseDamage = damage;
        this.canCollide = false;
        this.canSuperType = false;
    }

    @Override
    public void update() {
        super.update();
        if (isCollected) {
            FightMapManager map = bulletManager.getFightMapManager();
            if (!isOutOfBounds(bullId, x, y, map.getWidth(), map.getHeight())) {
                bulletManager.addBullet(new Bullet(bulletManager, (byte) 24, baseDamage, player, x, y - 187, 0, 3, 0, 50));
                for (int i = 1; i < 7; i++) {
                    bulletManager.addBullet(new Bullet(bulletManager, (byte) 24, baseDamage, player, x + i * (i % 2 == 0 ? 30 : -30), y - 187, 0, Math.abs(3 - i), 0, 50));
                }
            }
        }
    }
}