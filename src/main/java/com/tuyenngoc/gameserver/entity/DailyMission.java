package com.tuyenngoc.gameserver.entity;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class DailyMission {
    private byte id;          // ID dương trong DB (1..127)
    private byte type;        // DailyMissionType
    private String name;      // Tên hiển thị trên client (VD: "[Ngày] Thắng 2 ván đấu")
    private int requirement;  // Mục tiêu (> 0)
    private String reward;    // Mô tả phần thưởng hiển thị trên client
    private int rewardXu;
    private int rewardLuong;
    private int rewardXp;
    private int rewardCup;

    /**
     * ID gửi qua gói tin {@code Cmd.MISSISON}: dùng số âm (-1..-127) để tách biệt
     * hoàn toàn với ID dương (1..127) của nhiệm vụ dài hạn.
     */
    public byte getProtocolId() {
        return (byte) -id;
    }
}
