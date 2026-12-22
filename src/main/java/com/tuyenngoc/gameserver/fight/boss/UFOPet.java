package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.Bullet;
import com.tuyenngoc.gameserver.fight.FightMapManager;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.Player;
import com.tuyenngoc.gameserver.util.RandomUtil;
import lombok.Getter;

@Getter
public class UFOPet extends Boss {
    public static final int DEFAULT_HP = 550;
    public static final byte DEFAULT_SHOTS = 3;
    private static final int MIN_HOVER_OFFSET_Y = 150;
    private static final int MAX_HOVER_OFFSET_Y = 350;

    private final Player owner;
    private boolean readyToShoot;
    private byte remainingShots;

    public UFOPet(IFightManager fightManager, Player owner, short x, short y) {
        this(fightManager, owner, x, y, DEFAULT_HP, DEFAULT_SHOTS);
    }

    public UFOPet(IFightManager fightManager, Player owner, short x, short y, int maxHp, byte shots) {
        super(fightManager, (byte) 16, "UFO", x, y, (short) 51, (short) 46, maxHp, 0);
        this.owner = owner;
        this.isTeamBlue = owner != null && owner.isTeamBlue();
        this.isFlying = true;
        this.readyToShoot = false;
        this.remainingShots = shots;
    }

    @Override
    public boolean shouldCollide() {
        return !isDead;
    }

    @Override
    public boolean shouldCollideWith(Bullet bullet) {
        return bullet.getPlayer() != this;
    }

    @Override
    public void turnAction() {
        if (isDead) {
            fightManager.doNextTurn();
            return;
        }
        if (remainingShots <= 0) {
            die();
            fightManager.doNextTurn();
            return;
        }

        if (readyToShoot && !hasGroundBelow()) {
            readyToShoot = false;
        }

        if (readyToShoot) {
            readyToShoot = false;
            remainingShots--;
            // Đánh dấu chết ngay ở phát bắn cuối để advanceTurn() sau phát bắn gửi UPDATE_HP=0, không tốn thêm 1 lượt trống
            if (remainingShots <= 0) {
                die();
            }
            fightManager.createShoot(this, (byte) 42, (short) 270, (byte) 20, (byte) 0, (byte) 1);
            return;
        }

        Player target = findTarget();
        if (target == null) {
            die();
            fightManager.doNextTurn();
            return;
        }

        readyToShoot = true;
        x = target.getX();
        y = (short) (target.getY() - RandomUtil.nextInt(MIN_HOVER_OFFSET_Y, MAX_HOVER_OFFSET_Y));
        fightManager.sendPlayerFlyPosition(index);
        fightManager.doNextTurn();
    }

    private Player findTarget() {
        Player target = fightManager.getRandomPlayer(
                p -> p.isTeamBlue() != this.isTeamBlue && p.getInvisibleCount() <= 0 && p.getVanishCount() <= 0);
        if (target == null) {
            target = fightManager.getRandomPlayer(p -> p.isTeamBlue() != this.isTeamBlue);
        }
        return target;
    }

    private boolean hasGroundBelow() {
        FightMapManager mapManager = fightManager.getFightMapManager();
        int limitY = mapManager.getHeight();
        for (int ys = y; ys <= limitY; ys++) {
            if (mapManager.isCollision(x, (short) ys)) {
                return true;
            }
        }
        return false;
    }
}
