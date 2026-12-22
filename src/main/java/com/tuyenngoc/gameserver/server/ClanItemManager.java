package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.entity.ClanItemShop;

import java.util.Map;
import java.util.TreeMap;

public class ClanItemManager {
    public static final int DEFAULT_CLAN_ITEM_SLOTS = 16;
    public static final Map<Byte, ClanItemShop> CLAN_ITEM_MAP = new TreeMap<>();

    static {
        addClanItemShop(new ClanItemShop((byte) 1, (byte) 1, "x2 Kinh nghiệm toàn đội", (byte) 2, (byte) 1, -1, 30));
        addClanItemShop(new ClanItemShop((byte) 2, (byte) 2, "+5% May mắn toàn đội", (byte) 2, (byte) 1, 10000, 5));
        addClanItemShop(new ClanItemShop((byte) 3, (byte) 3, "+5% Điểm đồng đội", (byte) 2, (byte) 1, 12000, 6));
        addClanItemShop(new ClanItemShop((byte) 4, (byte) 4, "+5% Phòng thủ toàn đội", (byte) 2, (byte) 1, 14000, 7));
        addClanItemShop(new ClanItemShop((byte) 5, (byte) 5, "+5% Kĩ năng đặc biệt toàn đội", (byte) 2, (byte) 1, 16000, 8));
        addClanItemShop(new ClanItemShop((byte) 6, (byte) 6, "+5% HP toàn đội", (byte) 2, (byte) 1, 18000, 9));
        addClanItemShop(new ClanItemShop((byte) 7, (byte) 7, "+5% Sức mạnh toàn đội", (byte) 2, (byte) 1, 20000, 10));
        addClanItemShop(new ClanItemShop((byte) 8, (byte) 8, "x3 Kinh nghiệm toàn đội", (byte) 2, (byte) 1, -1, 40));
        addClanItemShop(new ClanItemShop((byte) 9, (byte) 9, "+10% May mắn toàn đội", (byte) 2, (byte) 1, 20000, 10));
        addClanItemShop(new ClanItemShop((byte) 10, (byte) 10, "+10% Điểm đồng đội", (byte) 2, (byte) 1, 24000, 12));
        addClanItemShop(new ClanItemShop((byte) 11, (byte) 11, "+10% Phòng thủ toàn đội", (byte) 2, (byte) 1, 28000, 14));
        addClanItemShop(new ClanItemShop((byte) 12, (byte) 12, "+10% Kĩ năng đặc biệt toàn đội", (byte) 2, (byte) 1, 32000, 16));
        addClanItemShop(new ClanItemShop((byte) 13, (byte) 13, "+10% HP toàn đội", (byte) 2, (byte) 1, 36000, 18));
        addClanItemShop(new ClanItemShop((byte) 14, (byte) 14, "+10% Sức mạnh toàn đội", (byte) 2, (byte) 1, 40000, 20));
        addClanItemShop(new ClanItemShop((byte) 15, (byte) 1, "+30% Phòng thủ cho Canon và AK", (byte) 2, (byte) 1, 30000, 15));
        addClanItemShop(new ClanItemShop((byte) 16, (byte) 1, "+15% Sức mạnh cho King Kong và Proton", (byte) 2, (byte) 1, 30000, 15));
    }

    public static ClanItemShop getItemClanById(byte id) {
        return CLAN_ITEM_MAP.get(id);
    }

    public static void addClanItemShop(ClanItemShop item) {
        CLAN_ITEM_MAP.put(item.getId(), item);
    }

    public static int getClanItemArraySize() {
        int maxId = DEFAULT_CLAN_ITEM_SLOTS;
        for (Byte id : CLAN_ITEM_MAP.keySet()) {
            if (id != null && id > maxId) {
                maxId = id;
            }
        }
        return maxId;
    }
}
