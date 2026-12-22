package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;

public class ItemTeleport extends Bullet {
    public ItemTeleport(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 5, damage, player, x, y, vx, vy, 0, 80);
        this.canCollide = false;
        this.canSuperType = false;
        this.canPassThroughPlayers = true;
    }

    @Override
    public void update() {
        super.update();
        if (isCollected) {
            FightMapManager map = bulletManager.getFightMapManager();
            if (x >= -100 && x <= map.getWidth() + 100 && y <= map.getHeight() + 100) {
                player.setXY(x, y);
            }
        }
    }
}