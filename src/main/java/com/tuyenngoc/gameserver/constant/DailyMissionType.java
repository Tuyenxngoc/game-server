package com.tuyenngoc.gameserver.constant;

/**
 * Các loại nhiệm vụ hằng ngày được server hỗ trợ.
 * Mỗi ngày mỗi người chơi được random tối đa 1 nhiệm vụ cho mỗi loại (không trùng loại trong cùng ngày).
 */
public final class DailyMissionType {
    public static final byte PLAY_MATCH = 0;      // Chơi X ván đấu hợp lệ
    public static final byte WIN_MATCH = 1;       // Thắng X ván đấu (PvP hoặc Boss)
    public static final byte WIN_PVP = 2;         // Thắng X ván PvP
    public static final byte WIN_BOSS = 3;        // Thắng X ván đấu Boss
    public static final byte DEAL_DAMAGE = 4;     // Gây X điểm sát thương HP lên kẻ địch
    public static final byte KILL_ENEMY = 5;      // Hạ gục X kẻ địch (người chơi, bot hoặc boss)
    public static final byte SUPER_SHOT = 6;      // Bắn X phát siêu cao / siêu xa trúng địch
    public static final byte USE_FIGHT_ITEM = 7;  // Dùng X item chiến đấu trong trận
    public static final byte THROW_B52 = 8;       // Ném X quả bom B52
    public static final byte UPGRADE_GEM = 9;     // Nâng cấp ngọc thành công X lần

    private DailyMissionType() {
    }
}
