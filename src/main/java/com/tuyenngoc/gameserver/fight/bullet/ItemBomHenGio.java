package com.tuyenngoc.gameserver.fight.bullet;

import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.BulletManager;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.Player;

public class ItemBomHenGio extends Bullet {
    public ItemBomHenGio(BulletManager bulletManager, int damage, Player player, int x, int y, int vx, int vy) {
        super(bulletManager, (byte) 57, damage, player, x, y, vx, vy, 0, 120);
        this.canPassThroughPlayers = true;
        this.canSuperType = false;
        this.canCollide = false;
    }

    @Override
    public void update() {
        super.update();
        if (isCollected) {
            FightMapManager map = bulletManager.getFightMapManager();
            if (x >= 0 && x < map.getWidth() && y < map.getHeight()) {
                // Bật lại va chạm để khi hết giờ đếm ngược bom sẽ gây sát thương và phá đất
                canCollide = true;
                bulletManager.addPendingBomb(this);
            }
        }
    }
}