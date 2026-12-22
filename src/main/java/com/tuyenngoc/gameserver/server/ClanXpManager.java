package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.entity.LevelXpRequired;
import com.tuyenngoc.gameserver.util.Utils;

import java.util.ArrayList;
import java.util.List;

public class ClanXpManager {
    public static final List<LevelXpRequired> LEVEL_XP_REQUIRED_LIST = new ArrayList<>(127);

    static {
        for (int level = 1; level <= 127; level++) {
            int xp = (level * (level - 1) / 2) * 50_000;
            LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) level, xp));
        }
    }

    public static int getMaxLevel() {
        if (LEVEL_XP_REQUIRED_LIST.isEmpty()) {
            return 1;
        }
        return LEVEL_XP_REQUIRED_LIST.get(LEVEL_XP_REQUIRED_LIST.size() - 1).getLevel();
    }

    public static int getMaxXp() {
        if (LEVEL_XP_REQUIRED_LIST.isEmpty()) {
            return GameConstants.MAX_XP;
        }
        return LEVEL_XP_REQUIRED_LIST.get(LEVEL_XP_REQUIRED_LIST.size() - 1).getXp();
    }

    public static int getRequiredXpLevel(int index) {
        if (LEVEL_XP_REQUIRED_LIST.isEmpty()) {
            return GameConstants.MAX_XP;
        }
        if (index < 0) {
            return LEVEL_XP_REQUIRED_LIST.get(0).getXp();
        }
        if (index >= LEVEL_XP_REQUIRED_LIST.size()) {
            return getMaxXp();
        }

        return LEVEL_XP_REQUIRED_LIST.get(index).getXp();
    }

    public static int getNextLevelRequiredXp(int currentLevel) {
        if (LEVEL_XP_REQUIRED_LIST.isEmpty()) {
            return GameConstants.MAX_XP;
        }
        if (currentLevel < 1) {
            return LEVEL_XP_REQUIRED_LIST.get(0).getXp();
        }
        if (currentLevel >= LEVEL_XP_REQUIRED_LIST.size()) {
            return getMaxXp();
        }
        return LEVEL_XP_REQUIRED_LIST.get(currentLevel).getXp();
    }

    public static byte calculateLevelPercent(int currentXp, int currentLevel) {
        if (LEVEL_XP_REQUIRED_LIST.isEmpty()) {
            return 0;
        }
        if (currentLevel >= LEVEL_XP_REQUIRED_LIST.size()) {
            return (byte) (currentXp >= getMaxXp() ? 100 : 0);
        }
        int requiredXpCurrentLevel = getRequiredXpLevel(currentLevel - 1);
        int requiredXpNextLevel = getNextLevelRequiredXp(currentLevel);
        return Utils.calculateLevelPercent(
                (long) currentXp - requiredXpCurrentLevel,
                (long) requiredXpNextLevel - requiredXpCurrentLevel
        );
    }

    public static int getLevelByXP(long xp) {
        int left = 0;
        int right = LEVEL_XP_REQUIRED_LIST.size() - 1;

        while (left <= right) {
            int mid = (left + right) / 2;
            LevelXpRequired levelXpRequired = LEVEL_XP_REQUIRED_LIST.get(mid);

            if (xp < levelXpRequired.getXp()) {
                right = mid - 1;
            } else {
                left = mid + 1;
            }
        }

        return right >= 0 ? LEVEL_XP_REQUIRED_LIST.get(right).getLevel() : 1;
    }
}
