package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.entity.FightItem;
import com.tuyenngoc.gameserver.util.RandomUtil;

import java.util.ArrayList;
import java.util.List;

public class FightItemManager {
    public static final List<FightItem> FIGHT_ITEMS = new ArrayList<>(List.of(
            new FightItem("HP", (short) 0, (short) -1, (byte) 2),
            new FightItem("Teleport", (short) 0, (short) -1, (byte) 2),
            new FightItem("Bắn x2", (short) 200, (short) -1, (byte) 1),
            new FightItem("Di chuyển x2", (short) 70, (short) -1, (byte) 1),
            new FightItem("Tàng hình", (short) 100, (short) -1, (byte) 1),
            new FightItem("Ngưng gió", (short) 100, (short) -1, (byte) 1),
            new FightItem("Bom phá đất", (short) 200, (short) -1, (byte) 1),
            new FightItem("Lựu đạn", (short) 200, (short) -1, (byte) 1),
            new FightItem("Bom hủy diệt", (short) 500, (short) -1, (byte) 1),
            new FightItem("Tơ nhện", (short) 200, (short) -1, (byte) 1),
            new FightItem("HP đồng đội", (short) 700, (short) -1, (byte) 1),
            new FightItem("Đạn trái phá", (short) 500, (short) -1, (byte) 1),
            new FightItem("Túi đựng item 1", (short) 100, (short) -1, (byte) -1),
            new FightItem("Túi đựng item 2", (short) 200, (short) -1, (byte) -1),
            new FightItem("Túi đựng item 3", (short) 300, (short) -1, (byte) -1),
            new FightItem("Túi đựng item 4", (short) 400, (short) -1, (byte) -1),
            new FightItem("Đạn lazer", (short) 500, (short) -1, (byte) 1),
            new FightItem("Vòi rồng", (short) 200, (short) -1, (byte) 1),
            new FightItem("Chuột gắn bom", (short) 400, (short) -1, (byte) 1),
            new FightItem("Tên lửa", (short) 300, (short) -1, (byte) 1),
            new FightItem("Đạn xuyên đất", (short) 300, (short) -1, (byte) 1),
            new FightItem("Sao băng", (short) 400, (short) -1, (byte) 1),
            new FightItem("Mưa đạn", (short) 500, (short) -1, (byte) 1),
            new FightItem("Khoang đất", (short) 150, (short) -1, (byte) 1),
            new FightItem("Tự sát", (short) 600, (short) -1, (byte) 1),
            new FightItem("Bom mù", (short) 600, (short) -1, (byte) 1),
            new FightItem("Khoang đất 2", (short) 500, (short) -1, (byte) 1),
            new FightItem("UFO", (short) 500, (short) -1, (byte) 1),
            new FightItem("Đóng băng", (short) 300, (short) -1, (byte) 1),
            new FightItem("Khói độc", (short) 700, (short) -1, (byte) 1),
            new FightItem("Tơ nhện 2", (short) 600, (short) -1, (byte) 1),
            new FightItem("Bom hẹn giờ", (short) 400, (short) -1, (byte) 1),
            new FightItem("HP 50%", (short) 500, (short) -1, (byte) 1),
            new FightItem("HP 100%", (short) 1000, (short) -1, (byte) 1),
            new FightItem("Vô hình", (short) 500, (short) -1, (byte) 1),
            new FightItem("Ma cà rồng", (short) 800, (short) -1, (byte) 1)
    ));

    public static byte getRandomItem() {
        return (byte) (RandomUtil.nextInt(FIGHT_ITEMS.size() - 2) + 2);
    }
}
