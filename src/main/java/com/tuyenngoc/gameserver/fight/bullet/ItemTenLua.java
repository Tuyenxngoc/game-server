package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;

public class ItemTenLua extends Bullet {
    private final int baseDamage;
    private final byte force;
    private boolean split;

    public ItemTenLua(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy, byte force) {
        super(bulletManager, (byte) 26, damage, player, x, y, vx, vy, 30, 60);
        this.baseDamage = damage;
        this.force = force;
        this.canCollide = false;
        this.canSuperType = false;
    }

    @Override
    public void update() {
        super.update();
        if (!split && (force == frame || isCollected)) {
            split = true;
            // Client BM.java (case 26/27) luôn đọc nBull = 5 (1 viên mẹ [0] + 4 viên con [1..4])
            bulletManager.addBullet(new Bullet(bulletManager, (byte) 27, baseDamage, player, x + 18, y - 20, 2, -1, 15, 60));
            bulletManager.addBullet(new Bullet(bulletManager, (byte) 27, baseDamage, player, x - 19, y - 20, -3, -1, 15, 60));
            bulletManager.addBullet(new Bullet(bulletManager, (byte) 27, baseDamage, player, x + 16, y - 23, 3, -2, 15, 60));
            bulletManager.addBullet(new Bullet(bulletManager, (byte) 27, baseDamage, player, x - 17, y - 23, -4, -2, 15, 60));
        }
        // Client (Bullet.explode case 26) luôn gọi makeHole tại điểm kết thúc viên mẹ trong biên map
        if (isCollected) {
            FightMapManager map = bulletManager.getFightMapManager();
            if (!isOutOfBounds(bullId, x, y, map.getWidth(), map.getHeight())) {
                map.collision(x, y, this);
            }
        }
    }
}