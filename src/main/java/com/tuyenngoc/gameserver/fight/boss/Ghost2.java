package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.util.RandomUtil;

public class Ghost2 extends Boss {
    public Ghost2(IFightManager fightManager, short x, short y, int maxHp) {
        super(fightManager, (byte) 26, "Ghost II", x, y, (short) 35, (short) 31, maxHp, 100);
        super.isFlying = true;
    }

    @Override
    public boolean shouldCollide() {
        return !isDead;
    }

    @Override
    public void turnAction() {
        Player player = fightManager.getRandomPlayer(null);
        if (player == null) {
            fightManager.doNextTurn();
            return;
        }

        // Di chuyển lại người chơi
        if (x > player.getX()) {
            x = (short) (player.getX() + 30);
        } else {
            x = (short) (player.getX() - 30);
        }
        y = (short) (player.getY() - 15);

        // Gửi cập nhật vị trí
        fightManager.sendPlayerFlyPosition(index);

        // Tấn công
        fightManager.sendGhostAttackInfo(index, player.getIndex());

        // Cập nhật vị trí ngẫu nhiên
        short[] position = fightManager.getFightMapManager().getRandomPosition((short) 100, (short) 100, (short) 50, (short) 200);
        x = position[0];
        y = position[1];

        // Gửi cập nhật vị trí
        fightManager.sendPlayerFlyPosition(index);

        // Trừ máu người chơi
        player.updateHP(-scaleDamage(RandomUtil.nextInt(400, 800)));

        // Tiếp tục chơi
        fightManager.doNextTurn();
    }
}