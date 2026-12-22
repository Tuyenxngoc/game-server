package com.tuyenngoc.gameserver.fight;

import lombok.AccessLevel;
import lombok.Getter;

/**
 * Bảng damage gốc duy nhất cho mọi viên đạn do {@link BulletFactory} tạo ra.
 *
 * <p>Đây là damage <b>trước khi</b> cộng chỉ số: constructor của {@link Bullet} nhân thêm
 * {@code damagePercent} của người bắn, sau đó {@link Player#collision} mới trừ theo khoảng cách
 * và cộng các bonus (may mắn, item clan, đạn siêu cao).
 *
 * <p>Bảng chỉ chứa damage. Vật lý, bán kính nổ và số viên / góc toả đạn phải khớp với client
 * nên vẫn để trong code, không đưa vào đây.
 */
@Getter
public enum BulletDamage {
    // Súng nhân vật: (bullId, damage thường, damage Pow). Damage x2 tự tính = 75% damage thường.
    // Boss Robot (14) bắn chung GUNNER, TRIPLE, ROCKET: đổi damage các súng này là đổi luôn boss Robot.
    GUNNER(0, 280, 800),
    AKA(1, 145, 135),
    TRIPLE(2, 100, 120),         // 3 tia
    KING_KONG(9, 105, 210),
    ROCKET(10, 107, 270),
    GRANOS(11, 62, 170),
    APACHE(17, 108, 230),
    CHICKY(19, 150, 300),        // Chicky: đạn mẹ
    CHICKY_EGG(20, 240, 480),    // Chicky: quả trứng thả ra từ đạn mẹ
    TAZRAN(21, 340, 800),
    MAGENTA(49, 410, 860),

    // Item: (bullId, damage cố định). Không phụ thuộc nhân vật vì sức mạnh người chơi đã có qua damagePercent.
    // Boss dùng chung: Robot (14) bắn ITEM_DIG_BOMB, ITEM_GRENADE; Robot Spider (13) bắn ITEM_SPIDER_WEB, ITEM_LASER.
    // Muốn chỉnh item mà không ảnh hưởng boss thì tách hằng số BOSS_ riêng và tách điều kiện trong BulletFactory.
    ITEM_B52(4, 600),            // Bom hủy diệt (B52)
    ITEM_DIG_BOMB(6, 200),       // Bom phá đất
    ITEM_GRENADE(7, 500),        // Lựu đạn
    ITEM_SPIDER_WEB(8, 300),     // Tổ nhện
    ITEM_LASER(14, 500),         // Laser
    ITEM_CANNON(16, 200),        // Trái phá
    ITEM_MOUSE_BOMB(22, 500),    // Chuột gắn bom
    ITEM_METEOR(23, 200),        // Sao băng
    ITEM_PIERCE(25, 500),        // Đạn xuyên đất
    ITEM_MISSILE(26, 200),       // Tên lửa
    ITEM_BULLET_RAIN(28, 200),   // Mưa đạn
    ITEM_SUICIDE(50, 1500),      // Tự sát
    ITEM_DRILL_2(52, 500),       // Khoan đất 2
    ITEM_POISON_SMOKE(55, 150),  // Khói độc
    ITEM_SPIDER_WEB_2(56, 300),  // Tổ nhện 2
    ITEM_TIME_BOMB(57, 600),     // Bom hẹn giờ

    // Boss: (bullId, damage cố định)
    BOSS_SPIDER_SILK(8, 400),          // Nhện độc (22): thả tơ
    BOSS_BIG_BOOM(31, 1400),           // Big Boom (12)
    BOSS_SMALL_BOOM(32, 220),          // Small Boom (11)
    BOSS_SPIDER_SHOT(33, 200),         // Robot Spider (13): đạn nhện
    BOSS_JUMP(35, 1500),               // T-rex / Robot: nhảy đè
    BOSS_TREX_ROCKET(37, 750),         // T-rex: tên lửa
    BOSS_TREX_LASER(40, 320),          // T-rex: laser
    BOSS_TREX_WHITE(41, 300),          // T-rex: đạn "white"
    BOSS_UFO_LASER(42, 1400),          // UFO boss: laser
    BOSS_UFO_PET_LASER(42, 600),       // UFO pet (gọi ra từ item): laser
    BOSS_BALLOON_GUN_BIG(43, 420),     // Khinh khí cầu: súng lớn
    BOSS_BALLOON_GUN(44, 150),         // Khinh khí cầu: súng nhỏ
    BOSS_BALLOON_LASER(45, 700),       // Khinh khí cầu: laser
    BOSS_VENOMOUS_SPIDER_SHOT(47, 520); // Nhện độc (22): bắn 5 tia

    private final int bullId;
    private final int normalDamage;
    private final int powDamage;
    // true với item/boss: damage không đổi theo Pow hay x2
    @Getter(AccessLevel.NONE)
    private final boolean fixed;

    BulletDamage(int bullId, int normalDamage, int powDamage) {
        this.bullId = bullId;
        this.normalDamage = normalDamage;
        this.powDamage = powDamage;
        this.fixed = false;
    }

    BulletDamage(int bullId, int damage) {
        this.bullId = bullId;
        this.normalDamage = damage;
        this.powDamage = damage;
        this.fixed = true;
    }

    /**
     * Damage gốc của đạn item hoặc boss — luôn cố định, không đổi theo Pow hay x2.
     */
    public int damage() {
        return normalDamage;
    }

    /**
     * Damage gốc của một phát bắn súng nhân vật. Thứ tự ưu tiên: Pow → x2 → thường.
     *
     * @param usePow     người bắn đang dùng tuyệt chiêu Pow
     * @param doubleShot lượt này bắn 2 phát ({@code numShoot == 2})
     */
    public int damage(boolean usePow, boolean doubleShot) {
        if (usePow) {
            return powDamage;
        }
        return doubleShot ? doubleShotDamage() : normalDamage;
    }

    /**
     * Damage mỗi viên khi bắn x2: bằng 75% damage thường, làm tròn lên khi lẻ nửa (ví dụ 62 → 47, 150 → 113).
     * Với item/boss thì trả nguyên damage cố định.
     */
    public int doubleShotDamage() {
        // (n * 3 + 2) / 4 là phép tính số nguyên tương đương Math.round(n * 0.75), tránh sai số float
        return fixed ? normalDamage : (normalDamage * 3 + 2) / 4;
    }
}
