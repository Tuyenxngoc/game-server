package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.entity.DailyMission;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;

public class DailyMissionManager {
    public static final int DEFAULT_DAILY_MISSION_COUNT = 5;
    public static final Map<Byte, DailyMission> DAILY_MISSIONS = new TreeMap<>();
    public static volatile int DAILY_MISSION_COUNT = DEFAULT_DAILY_MISSION_COUNT;

    public static void addMission(DailyMission mission) {
        if (mission == null || mission.getId() < 1 || mission.getRequirement() <= 0) {
            return;
        }
        DAILY_MISSIONS.put(mission.getId(), mission);
    }

    public static DailyMission getMissionById(byte dailyMissionId) {
        return DAILY_MISSIONS.get(dailyMissionId);
    }

    /**
     * Tra cứu nhiệm vụ hằng ngày từ ID âm gửi qua giao thức {@code Cmd.MISSISON} (-1..-127).
     */
    public static DailyMission getMissionByProtocolId(byte protocolId) {
        if (protocolId >= 0 || protocolId == Byte.MIN_VALUE) {
            return null;
        }
        return DAILY_MISSIONS.get((byte) -protocolId);
    }

    public static List<DailyMission> pickRandomDailyMissions(int count) {
        return pickRandomDailyMissions(count, ThreadLocalRandom.current());
    }

    /**
     * Chọn ngẫu nhiên tối đa {@code count} nhiệm vụ hằng ngày, đảm bảo mỗi {@code type}
     * xuất hiện tối đa 1 lần trong ngày để tránh trùng mục tiêu.
     */
    public static List<DailyMission> pickRandomDailyMissions(int count, Random random) {
        if (count <= 0 || DAILY_MISSIONS.isEmpty()) {
            return Collections.emptyList();
        }
        List<DailyMission> pool = new ArrayList<>(DAILY_MISSIONS.values());
        Collections.shuffle(pool, random != null ? random : ThreadLocalRandom.current());

        List<DailyMission> selected = new ArrayList<>(Math.min(count, pool.size()));
        Set<Byte> usedTypes = new HashSet<>();
        for (DailyMission candidate : pool) {
            if (usedTypes.add(candidate.getType())) {
                selected.add(candidate);
                if (selected.size() >= count) {
                    break;
                }
            }
        }
        return selected;
    }

    public static void clear() {
        DAILY_MISSIONS.clear();
        DAILY_MISSION_COUNT = DEFAULT_DAILY_MISSION_COUNT;
    }
}
