package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.service.GiftBoxService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GiftBoxRewardTableTest {

    private static final int ROLLS = 50_000;

    @Test
    void rewardCategoriesFollowConfiguredWeights() {
        GiftBoxService service = new GiftBoxService(null);
        int[] counts = new int[6];

        for (int i = 0; i < ROLLS; i++) {
            GiftBoxService.Reward reward = service.generateAndProcessReward(null);
            counts[categoryOf(reward)]++;
        }

        int totalWeight = 0;
        for (int w : GiftBoxService.REWARD_WEIGHTS) {
            totalWeight += w;
        }
        for (int c = 0; c < counts.length; c++) {
            double expected = (double) GiftBoxService.REWARD_WEIGHTS[c] / totalWeight;
            double actual = (double) counts[c] / ROLLS;
            // Sai số cho phép 1,5 điểm phần trăm với 50.000 lần quay (> 4 độ lệch chuẩn)
            assertEquals(expected, actual, 0.015, "Category " + c);
        }
    }

    @Test
    void stackableQuantitiesStayWithinNewRanges() {
        GiftBoxService service = new GiftBoxService(null);

        for (int i = 0; i < ROLLS; i++) {
            GiftBoxService.Reward reward = service.generateAndProcessReward(null);
            int category = categoryOf(reward);
            if (category == 2) {
                assertRange(reward, GiftBoxService.GEM_MIN_QUANTITY, GiftBoxService.GEM_MAX_QUANTITY);
            } else if (category == 3) {
                assertRange(reward, GiftBoxService.FIGHT_ITEM_MIN_QUANTITY, GiftBoxService.FIGHT_ITEM_MAX_QUANTITY);
            } else if (category == 4) {
                assertRange(reward, GiftBoxService.MATERIAL_MIN_QUANTITY, GiftBoxService.MATERIAL_MAX_QUANTITY);
            }
        }
    }

    @Test
    void quarterOfGiftsAreFiveToFifteenMaterials() {
        GiftBoxService service = new GiftBoxService(null);
        int materialGifts = 0;
        int minQuantity = Integer.MAX_VALUE;
        int maxQuantity = 0;

        for (int i = 0; i < ROLLS; i++) {
            GiftBoxService.Reward reward = service.generateAndProcessReward(null);
            if (categoryOf(reward) == 4) {
                materialGifts++;
                int quantity = Integer.parseInt(reward.str.substring(1));
                minQuantity = Math.min(minQuantity, quantity);
                maxQuantity = Math.max(maxQuantity, quantity);
            }
        }

        assertEquals(0.25, (double) materialGifts / ROLLS, 0.015);
        assertEquals(5, minQuantity);
        assertEquals(15, maxQuantity);
    }

    private static void assertRange(GiftBoxService.Reward reward, int min, int max) {
        int quantity = Integer.parseInt(reward.str.substring(1));
        assertTrue(quantity >= min && quantity <= max,
                "Quantity " + quantity + " outside [" + min + ", " + max + "] for id " + reward.id);
    }

    private static int categoryOf(GiftBoxService.Reward reward) {
        if (reward.type == 3) {
            return 3;
        }
        if (reward.id == 55) {
            return 0;
        }
        if (reward.id == 56) {
            return 1;
        }
        if (reward.id == 54) {
            return 5;
        }
        if (reward.id >= 62 && reward.id <= 68) {
            return 4;
        }
        return 2;
    }
}
