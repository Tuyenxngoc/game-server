package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.constant.Cmd;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.Session;
import com.tuyenngoc.gameserver.server.FightItemManager;
import com.tuyenngoc.gameserver.service.DailyUsageLimiter;
import com.tuyenngoc.gameserver.util.RandomUtil;

import java.io.DataOutputStream;
import java.io.IOException;

public class SpinMessageHandler extends BaseMessageHandler {
    private static final int SPIN_WAIT_TIME_MS = 5000;
    private static final int SPIN_XU_COST = 1000;
    private static final int SPIN_LUONG_COST = 1;
    private static final int SLOT_COUNT = 10;

    // Tính chung cả lượt quay bằng xu và bằng lượng, theo tài khoản (userId) chứ không theo session,
    // để thoát ra đăng nhập lại không được thêm lượt.
    static final int MAX_DAILY_SPINS = 20;
    static final DailyUsageLimiter DAILY_SPIN_LIMITER = new DailyUsageLimiter(MAX_DAILY_SPINS);

    static final byte TYPE_ITEM = 0;
    static final byte TYPE_XU = 1;
    static final byte TYPE_XP = 2;
    static final byte TYPE_EMPTY = 3;

    // Vòng quay tập trung vào XP: XP 55%, Item 25%, Xu 15%, Rỗng 5%.
    // Xu + item chỉ hoàn ~32% chi phí để vòng quay rút bớt xu khỏi nền kinh tế (bảng cũ hoàn ~102%).
    static final int[] SPIN_TYPE_PROBABILITIES = {250, 150, 550, 50};

    // Mỗi mảng gồm 2 hàng: [0] là giá trị phần thưởng, [1] là trọng số tương ứng
    static final int[][] SPIN_ITEM_COUNTS = {
            {1, 2, 3, 5},
            {400, 300, 200, 100}
    };

    static final int[][] SPIN_XU_COUNTS = {
            {200, 500, 1000, 3000},
            {400, 300, 200, 100}
    };

    // XP cố định, không phụ thuộc cấp. Kỳ vọng ~730 XP mỗi ô XP, ~400 XP mỗi lượt quay (bảng cũ ~38 XP/lượt).
    static final int[][] SPIN_XP_COUNTS = {
            {200, 500, 1000, 3000},
            {400, 300, 200, 100}
    };

    public SpinMessageHandler() {
        super();
    }

    public void handleSpinWheel(Session session, Message ms) throws IOException {
        long currentTime = System.currentTimeMillis();
        User user = us(session);
        if (currentTime - session.getLastSpinTime() < SPIN_WAIT_TIME_MS) {
            messageSender.sendServerMessage(user, GameString.SPIN_WAIT_TIME);
            return;
        }

        byte unit = ms.reader().readByte();
        boolean payWithXu = unit == 0;
        boolean canAfford = payWithXu ? user.getXu() >= SPIN_XU_COST : user.getLuong() >= SPIN_LUONG_COST;
        if (!canAfford) {
            messageSender.sendServerMessage(user, GameString.INSUFFICIENT_FUNDS);
            return;
        }
        // Chỉ ghi nhận lượt sau khi chắc chắn đủ tiền, để người thiếu tiền không bị mất lượt oan
        if (!DAILY_SPIN_LIMITER.tryConsume(user.getUserId())) {
            messageSender.sendServerMessage(user, GameString.createSpinDailyLimitMessage(MAX_DAILY_SPINS));
            return;
        }
        if (payWithXu) {
            user.updateXu(-SPIN_XU_COST);
        } else {
            user.updateLuong(-SPIN_LUONG_COST);
        }

        ms = new Message(Cmd.RULET);
        DataOutputStream ds = ms.writer();
        int luckyIndex = RandomUtil.nextInt(SLOT_COUNT);
        for (byte i = 0; i < SLOT_COUNT; i++) {
            byte type = (byte) RandomUtil.nextInt(SPIN_TYPE_PROBABILITIES);
            byte itemId = 0;
            int quantity = 0;

            switch (type) {
                case TYPE_ITEM -> {
                    itemId = FightItemManager.getRandomItem();
                    quantity = pickWeighted(SPIN_ITEM_COUNTS);
                    if (i == luckyIndex) {
                        user.updateFightItems(itemId, (byte) quantity);
                    }
                }
                case TYPE_XU -> {
                    quantity = pickWeighted(SPIN_XU_COUNTS);
                    if (i == luckyIndex) {
                        user.updateXu(quantity);
                    }
                }
                case TYPE_XP -> {
                    quantity = pickWeighted(SPIN_XP_COUNTS);
                    if (i == luckyIndex) {
                        user.updateXp(quantity);
                    }
                }
                default -> {
                }
            }
            ds.writeByte(type);
            ds.writeByte(itemId);
            ds.writeInt(quantity);
        }
        ds.writeByte(luckyIndex);
        ds.flush();
        sendMessage(session, ms);

        session.setLastSpinTime(currentTime);
    }

    static int pickWeighted(int[][] table) {
        return table[0][RandomUtil.nextInt(table[1])];
    }
}
