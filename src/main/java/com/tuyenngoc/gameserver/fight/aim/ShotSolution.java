package com.tuyenngoc.gameserver.fight.aim;

import com.tuyenngoc.gameserver.fight.Bullet;

/**
 * Kết quả tìm được gồm góc, lực (và lực phụ force2 cho đạn 2 lực như Chicky/Apache),
 * số frame bay, tọa độ va chạm thực tế và số tia trúng mục tiêu ({@code hitCount}).
 */
public record ShotSolution(
        int angle,
        int force,
        int force2,
        int framesToHit,
        int hitX,
        int hitY,
        int hitCount,
        int dropHeight) {

    public ShotSolution(int angle, int force, int framesToHit, int hitX, int hitY) {
        this(angle, force, 0, framesToHit, hitX, hitY, 1, 0);
    }

    public ShotSolution(int angle, int force, int force2, int framesToHit, int hitX, int hitY) {
        this(angle, force, force2, framesToHit, hitX, hitY, 1, 0);
    }

    public ShotSolution(int angle, int force, int force2, int framesToHit, int hitX, int hitY, int hitCount) {
        this(angle, force, force2, framesToHit, hitX, hitY, hitCount, 0);
    }

    /**
     * Super-high tier matching {@link Bullet#calculateSuperType()}:
     * 2 for dropHeight &gt;= 450, 1 for 350 &lt; dropHeight &lt; 450, 0 otherwise.
     */
    public int superTier() {
        if (dropHeight >= 450) {
            return 2;
        }
        if (dropHeight > 350) {
            return 1;
        }
        return 0;
    }
}
