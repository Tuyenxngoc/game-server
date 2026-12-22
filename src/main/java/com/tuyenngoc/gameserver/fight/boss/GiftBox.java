package com.tuyenngoc.gameserver.fight.boss;

import com.tuyenngoc.gameserver.fight.Boss;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.fight.Reward;
import com.tuyenngoc.gameserver.server.FightItemManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import com.tuyenngoc.gameserver.util.RandomUtil;

import java.util.ArrayList;
import java.util.List;

public class GiftBox extends Boss {
    // Trọng số 5 nhóm quà: Xu 35%, Item chiến đấu 25%, XP 20%, Ngọc/Nguyên liệu 15%, Trang bị 5%
    private static final int[] REWARD_WEIGHTS = {35, 25, 20, 15, 5};
    private static final short[] COINS_BONUS = {500, 1000, 1500, 2000, 3000, 5000};
    // Client đọc XP của Cmd.GIFT bằng readByte() (signed byte: tối đa 127)
    private static final short[] XP_BONUS = {20, 40, 60, 80, 100, 120};
    // Bỏ qua item 0 và 1 vì là item miễn phí mặc định vô hạn
    private static final byte[] FALLBACK_ITEM_IDS = {2, 3, 4, 5, 6, 7, 8, 9, 10, 11};
    // Ngọc cấp 1-4 thuộc 5 hệ (0..3, 10..13, 20..23, 30..33, 40..43)
    private static final byte[] SPECIAL_ITEM_IDS = {
            0, 1, 2, 3,
            10, 11, 12, 13,
            20, 21, 22, 23,
            30, 31, 32, 33,
            40, 41, 42, 43
    };

    public GiftBox(IFightManager fightManager, short x, short y) {
        super(fightManager, (byte) 24, "Gift Box", x, y, (short) 30, (short) 30, (short) 1, 0);
        super.isFlying = true;
    }

    @Override
    public void turnAction() {
        throw new UnsupportedOperationException("Cannot call nextTurn from GiftBox!");
    }

    @Override
    public boolean shouldCollide() {
        return !isDead;
    }

    public Reward getRandomReward() {
        return createRandomReward();
    }

    public static Reward createRandomReward() {
        Reward reward = new Reward();
        switch (RandomUtil.nextInt(REWARD_WEIGHTS)) {
            case 0 -> grantRandomCoins(reward);

            case 1 -> {
                byte itemId = pickRandomFightItemId();
                byte itemCount = (byte) RandomUtil.nextInt(1, 3);
                reward.items(itemId, itemCount);
            }

            case 2 -> {
                short randomXp = XP_BONUS[RandomUtil.nextInt(XP_BONUS.length)];
                reward.xp(randomXp);
            }

            case 3 -> {
                Byte specialItemId = pickRandomSpecialItemId();
                byte specialItemCount = (byte) RandomUtil.nextInt(1, 2);
                if (specialItemId == null || !reward.specialItems(specialItemId, specialItemCount)) {
                    grantRandomCoins(reward);
                }
            }

            case 4 -> {
                if (!reward.equip()) {
                    grantRandomCoins(reward);
                }
            }

            default -> grantRandomCoins(reward);
        }
        return reward;
    }

    private static void grantRandomCoins(Reward reward) {
        short randomCoins = COINS_BONUS[RandomUtil.nextInt(COINS_BONUS.length)];
        reward.coins(randomCoins);
    }

    private static byte pickRandomFightItemId() {
        if (FightItemManager.FIGHT_ITEMS.size() > 2) {
            return FightItemManager.getRandomItem();
        }
        return FALLBACK_ITEM_IDS[RandomUtil.nextInt(FALLBACK_ITEM_IDS.length)];
    }

    private static Byte pickRandomSpecialItemId() {
        List<Byte> availableIds = new ArrayList<>();
        for (byte id : SPECIAL_ITEM_IDS) {
            if (SpecialItemManager.getSpecialItemById(id) != null) {
                availableIds.add(id);
            }
        }
        if (availableIds.isEmpty()) {
            return null;
        }
        return availableIds.get(RandomUtil.nextInt(availableIds.size()));
    }
}
