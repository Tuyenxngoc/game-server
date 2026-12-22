package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;

public class ItemVoiRong extends Bullet {
    public ItemVoiRong(BulletManager bulletManager, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 13, 0, player, x, y, vx, vy, 50, 120);
        this.canSuperType = false;
        this.canCollide = false;
    }

    @Override
    public void update() {
        super.update();
        if (isCollected) {
            FightMapManager map = bulletManager.getFightMapManager();
            if (x >= 0 && x < map.getWidth() && y < map.getHeight()) {
                bulletManager.addVoiRong(x, y, 3);
            }
        }
    }
}