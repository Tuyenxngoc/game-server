package com.tuyenngoc.gameserver.server;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.entity.LevelXpRequired;
import com.tuyenngoc.gameserver.util.Utils;

import java.util.ArrayList;
import java.util.List;

public class UserXpManager {
    private static final int[] HIGH_LEVEL_XP = {
            8_100_000, 8_439_956, 8_794_180, 9_163_271, 9_547_852, 9_948_574, 10_366_115, 10_801_180,
            11_254_504, 11_726_854, 12_219_029, 12_731_860, 13_266_215, 13_822_996, 14_403_146, 15_007_644,
            15_637_513, 16_293_818, 16_977_668, 17_690_218, 18_432_675, 19_206_292, 20_012_378, 20_852_295,
            21_727_464, 22_639_363, 23_589_534, 24_579_584, 25_611_187, 26_686_085, 27_806_097, 28_973_116,
            30_189_114, 31_456_148, 32_776_359, 34_151_979, 35_585_333, 37_078_846, 38_635_041, 40_256_549,
            41_946_112, 43_706_585, 45_540_946, 47_452_294, 49_443_861, 51_519_014, 53_681_261, 55_934_258,
            58_281_812, 60_727_893, 63_276_636, 65_932_349, 68_699_522, 71_582_833, 74_587_156, 77_717_571,
            80_979_368, 84_378_063, 87_919_401, 91_609_368, 95_454_203, 99_460_404, 103_634_746, 107_984_285,
            112_516_373, 117_238_672, 122_159_165, 127_286_172, 132_628_358, 138_194_755, 143_994_773, 150_038_217,
            156_335_303, 162_896_678, 169_733_433, 176_857_126, 184_279_799, 192_014_001, 200_072_806, 208_469_839,
            217_219_294, 226_335_963, 235_835_258, 245_733_236, 256_046_632, 266_792_880, 277_990_146, 289_657_361,
            301_814_247, 314_481_356, 327_680_103, 341_432_799, 355_762_694, 370_694_014, 386_251_999, 402_462_951,
            419_354_275, 436_954_526, 455_293_457, 474_402_071, 494_312_671, 515_058_917, 536_675_881, 559_200_106,
            582_669_670, 607_124_250, 632_605_185, 659_155_552, 686_820_234, 715_646_001, 745_681_581, 776_977_752,
            809_587_419, 843_565_710, 878_970_066, 915_860_338, 954_298_891, 994_350_706, 1_036_083_491, 1_079_567_797,
            1_124_877_133, 1_172_088_097, 1_221_280_500, 1_272_537_502, 1_325_945_755, 1_381_595_546, 1_439_580_953, 1_500_000_000
    };

    public static final List<LevelXpRequired> LEVEL_XP_REQUIRED_LIST = new ArrayList<>(255);

    static {
        for (int level = 1; level <= 127; level++) {
            int xp = (level * (level - 1) / 2) * 1_000;
            LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) level, xp));
        }
        for (int i = 0; i < HIGH_LEVEL_XP.length; i++) {
            LEVEL_XP_REQUIRED_LIST.add(new LevelXpRequired((short) (128 + i), HIGH_LEVEL_XP[i]));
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
