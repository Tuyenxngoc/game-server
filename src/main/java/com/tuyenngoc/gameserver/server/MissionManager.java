package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.entity.Mission;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

public class MissionManager {
    public static final Map<Byte, Mission> MISSIONS = new HashMap<>();
    public static final Map<Byte, List<Byte>> MISSIONS_BY_TYPE = new TreeMap<>();

    public static void addMission(Mission mission) {
        if (mission == null) {
            return;
        }
        MISSIONS.put(mission.getId(), mission);

        List<Byte> missionIds = MISSIONS_BY_TYPE.computeIfAbsent(mission.getType(), k -> new ArrayList<>());
        if (!missionIds.contains(mission.getId())) {
            missionIds.add(mission.getId());
        }
        missionIds.sort(Comparator.comparingInt(id -> {
            Mission entry = MISSIONS.get(id);
            return entry != null ? entry.getLevel() : Integer.MAX_VALUE;
        }));
    }

    public static Mission getMissionById(byte missionId) {
        return MISSIONS.get(missionId);
    }

    public static Mission getMissionByTypeAndLevel(byte missionType, byte level) {
        List<Byte> missionIds = MISSIONS_BY_TYPE.get(missionType);
        if (missionIds == null) {
            return null;
        }
        for (Byte id : missionIds) {
            Mission mission = MISSIONS.get(id);
            if (mission != null && mission.getLevel() == level) {
                return mission;
            }
        }
        return null;
    }

    /**
     * Kích thước mảng {@code mission[]} / {@code missionLevel[]} cần cấp phát cho mỗi User,
     * đánh chỉ số trực tiếp theo {@code missionType} ({@code maxMissionType + 1}).
     */
    public static int getMissionArraySize() {
        int maxType = -1;
        for (Byte type : MISSIONS_BY_TYPE.keySet()) {
            if (type != null && type > maxType) {
                maxType = type;
            }
        }
        return maxType + 1;
    }

    public static void clear() {
        MISSIONS.clear();
        MISSIONS_BY_TYPE.clear();
    }
}
