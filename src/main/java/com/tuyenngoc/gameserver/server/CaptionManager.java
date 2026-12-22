package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.entity.Caption;

import java.util.ArrayList;
import java.util.List;

public class CaptionManager {
    public static final List<Caption> CAPTIONS = new ArrayList<>(List.of(
            new Caption((byte) 0, "Trứng gà"),
            new Caption((byte) 3, "Gà con"),
            new Caption((byte) 5, "Gà lôi"),
            new Caption((byte) 10, "Đà điểu"),
            new Caption((byte) 15, "Cáo"),
            new Caption((byte) 20, "Sói"),
            new Caption((byte) 25, "Hà mã"),
            new Caption((byte) 30, "Tê giác"),
            new Caption((byte) 35, "Báo"),
            new Caption((byte) 40, "Hổ"),
            new Caption((byte) 45, "Sư tử"),
            new Caption((byte) 50, "Gấu"),
            new Caption((byte) 60, "Voi"),
            new Caption((byte) 70, "Diều hâu"),
            new Caption((byte) 80, "Đại bàng"),
            new Caption((byte) 85, "T.Rex"),
            new Caption((byte) 90, "Rồng trắng"),
            new Caption((byte) 95, "Rồng xanh"),
            new Caption((byte) 100, "Rồng đỏ"),
            new Caption((byte) 110, "Rồng vàng"),
            new Caption((byte) 120, "Rồng đen"),
            new Caption((byte) -126, "Rồng đất"),
            new Caption((byte) -116, "Rồng băng"),
            new Caption((byte) -106, "Rồng lửa"),
            new Caption((byte) -96, "Rồng huyền thoại"),
            new Caption((byte) -86, "Phụng hoàng băng"),
            new Caption((byte) -76, "Phụng hoàng lửa"),
            new Caption((byte) -66, "Phụng hoàng đất"),
            new Caption((byte) -56, "Rồng sắt"),
            new Caption((byte) -46, "Rồng thép"),
            new Caption((byte) -36, "Phụng hoàng sắt"),
            new Caption((byte) -16, "Phụng hoàng thép"),
            new Caption((byte) -1, "...")
    ));
}
