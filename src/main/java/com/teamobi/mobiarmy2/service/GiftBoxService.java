package com.teamobi.mobiarmy2.service;

import com.teamobi.mobiarmy2.app.ApplicationContext;
import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.constant.GameString;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.network.Message;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.server.FightItemManager;
import com.teamobi.mobiarmy2.util.RandomUtil;
import com.teamobi.mobiarmy2.util.Utils;
import lombok.extern.slf4j.Slf4j;

import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

@Slf4j
public class GiftBoxService {
    private static final int MAX_GIFTS = 12;          // Số quà tối đa
    private static final int MAX_OPENED_GIFTS = 6;    // Số quà có thể mở tối đa
    private static final int XU_COST_PER_GIFT = 1000; // Chi phí mở mỗi quà khi hết lượt
    private static final int DEFAULT_GIFT_TIME = 10;  // Thời gian mặc định để mở quà (giây)
    private static final int PENDING_CLAIM_TIMEOUT_SECONDS = 5; // Thời gian tối đa chờ client gửi -3 sau MAP_SELECT
    public static final int MAX_DAILY_GIFT_SESSIONS = 10; // Giới hạn số lần mở quà cuối trận mỗi ngày / tài khoản

    // Bảng thưởng mỗi ô quà (trọng số /1000): Xu 25%, XP 15%, Ngọc 15%, Item chiến đấu 25%, Nguyên liệu 18%, Item hiếm 54: 2%.
    // Đã nâng từ bảng cũ (giá trị kỳ vọng xu + item ~408 xu/ô) lên ~700 xu/ô để hộp thắng trận đáng giá hơn.
    // Ô thứ 4 trở đi tốn XU_COST_PER_GIFT nên kỳ vọng xu + item vẫn dưới chi phí; ngọc/nguyên liệu mới là phần lãi.
    static final int[] REWARD_WEIGHTS = {250, 150, 150, 250, 180, 20};
    static final int XU_MIN = 300;
    static final int XU_MAX = 3049;
    static final int XP_MIN = 100;
    static final int XP_MAX = 1549;
    static final int GEM_LEVEL_COUNT = 6;
    static final int GEM_MIN_QUANTITY = 1;
    static final int GEM_MAX_QUANTITY = 2;
    static final int FIGHT_ITEM_MIN_QUANTITY = 2;
    static final int FIGHT_ITEM_MAX_QUANTITY = 6;
    static final int MATERIAL_MIN_QUANTITY = 2;
    static final int MATERIAL_MAX_QUANTITY = 6;

    private static final Object SCHEDULER_LOCK = new Object();
    private static volatile ScheduledExecutorService sharedScheduler;

    private static final Object DAILY_LIMIT_LOCK = new Object();
    private static final AtomicReference<LocalDate> currentLimitDate = new AtomicReference<>(LocalDate.now());
    private static final Map<Integer, Integer> dailySessionCounts = new ConcurrentHashMap<>();
    private static volatile Supplier<LocalDate> dateSupplier = LocalDate::now;

    private final MessageSender messageSender;
    private ScheduledFuture<?> giftTask;

    private final Map<Integer, PendingGift> pendingGifts = new ConcurrentHashMap<>();
    private final Map<Integer, GiftBoxState> userGiftStates = new ConcurrentHashMap<>();
    private boolean running = false;

    public GiftBoxService() {
        this(ApplicationContext.getInstance().getBean(MessageSender.class));
    }

    GiftBoxService(MessageSender messageSender) {
        this.messageSender = messageSender;
    }

    private static ScheduledExecutorService getScheduler() {
        ScheduledExecutorService current = sharedScheduler;
        if (current != null && !current.isShutdown()) {
            return current;
        }
        synchronized (SCHEDULER_LOCK) {
            if (sharedScheduler == null || sharedScheduler.isShutdown()) {
                sharedScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
                    Thread t = new Thread(r, "gift-box-scheduler");
                    t.setDaemon(true);
                    return t;
                });
            }
            return sharedScheduler;
        }
    }

    public static void shutdownScheduler() {
        ScheduledExecutorService toShutdown;
        synchronized (SCHEDULER_LOCK) {
            toShutdown = sharedScheduler;
            sharedScheduler = null;
        }
        if (toShutdown != null && !toShutdown.isShutdown()) {
            log.info("Shutting down GiftBoxService shared scheduler...");
            toShutdown.shutdownNow();
        }
    }

    static class PendingGift {
        final User user;
        final int freeGiftBoxCount;
        int remainingSeconds;

        PendingGift(User user, int freeGiftBoxCount, int remainingSeconds) {
            this.user = user;
            this.freeGiftBoxCount = freeGiftBoxCount;
            this.remainingSeconds = remainingSeconds;
        }
    }

    static class GiftBoxState {
        User user;
        int freeGiftBoxCount; // Số lượt mở quà miễn phí còn lại
        int remainingSeconds; // Thời gian mở quà còn lại (giây)
        boolean[] giftOpened = new boolean[MAX_GIFTS]; // Mảng kiểm tra quà đã mở hay chưa
        int openedGiftCount = 0; // Số quà đã mở
        boolean openingGift = true; // Trạng thái đang mở quà

        GiftBoxState(User user, int freeGiftBoxCount, int remainingSeconds) {
            this.user = user;
            this.freeGiftBoxCount = freeGiftBoxCount;
            this.remainingSeconds = remainingSeconds;
        }
    }

    static class Reward {
        byte id;
        byte type;
        String str;

        Reward(byte id, byte type, String str) {
            this.id = id;
            this.type = type;
            this.str = str;
        }
    }

    private void sendStartMessage(User user, int freeGiftBoxCount, int giftOpenTime) {
        try {
            Message ms = new Message(Cmd.GET_LUCKYGIFT);
            DataOutputStream ds = ms.writer();
            ds.writeByte(-1);
            ds.writeByte(giftOpenTime);
            ds.writeUTF(GameString.createGiftOpeningSummaryMessage(freeGiftBoxCount, MAX_OPENED_GIFTS, XU_COST_PER_GIFT));
            ds.flush();
            messageSender.sendTo(user, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    private void sendGiftResults(GiftBoxState state) {
        try {
            Message ms = new Message(Cmd.GET_LUCKYGIFT);
            DataOutputStream ds = ms.writer();
            ds.writeByte(-2);
            for (boolean opened : state.giftOpened) {
                if (opened) {
                    ds.writeByte(-1);
                } else {
                    Reward reward = generateAndProcessReward(null);
                    ds.writeByte(reward.type);
                    ds.writeByte(reward.id);
                    ds.writeUTF(reward.str);
                }
            }
            ds.flush();
            messageSender.sendTo(state.user, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }
    }

    /**
     * Rolls one end-of-match gift and, when {@code user} is non-null, credits it to that user.
     *
     * @param user the receiving user, or {@code null} to only roll a preview for an unopened box
     */
    Reward generateAndProcessReward(User user) {
        byte id;
        byte type = 2;
        String str;
        switch (RandomUtil.nextInt(REWARD_WEIGHTS)) {
            case 0 -> {
                int xuUp = roundDownTo50(RandomUtil.getNonLinearRandom(XU_MIN, XU_MAX));
                if (user != null) {
                    user.updateXu(xuUp);
                }
                id = 55;
                str = "+" + Utils.getStringNumber(xuUp) + " xu";
            }
            case 1 -> {
                int xpUp = roundDownTo50(RandomUtil.getNonLinearRandom(XP_MIN, XP_MAX));
                if (user != null) {
                    user.updateXp(xpUp, false);
                }
                id = 56;
                str = "+" + Utils.getStringNumber(xpUp) + " xp";
            }
            case 2 -> {
                // Id ngọc = cấp (0..5) + offset hệ (0, 10, 20, 30, 40)
                byte[] gemElementOffsets = new byte[]{0, 10, 20, 30, 40};
                byte gemLevel = (byte) RandomUtil.nextInt(GEM_LEVEL_COUNT);
                id = (byte) (gemLevel + gemElementOffsets[RandomUtil.nextInt(gemElementOffsets.length)]);
                short numb = (short) RandomUtil.nextInt(GEM_MIN_QUANTITY, GEM_MAX_QUANTITY);
                if (user != null) {
                    user.addSpecialItem(id, numb);
                }
                str = "+" + numb;
            }
            case 3 -> {
                type = 3;
                id = FightItemManager.getRandomItem();
                byte numb = (byte) RandomUtil.nextInt(FIGHT_ITEM_MIN_QUANTITY, FIGHT_ITEM_MAX_QUANTITY);
                if (user != null) {
                    user.updateFightItems(id, numb);
                }
                str = "+" + numb;
            }
            case 4 -> {
                id = (byte) RandomUtil.nextInt(62, 68);
                short numb = (short) RandomUtil.nextInt(MATERIAL_MIN_QUANTITY, MATERIAL_MAX_QUANTITY);
                if (user != null) {
                    user.addSpecialItem(id, numb);
                }
                str = "+" + numb;
            }
            default -> {
                id = 54;
                if (user != null) {
                    user.addSpecialItem(id, (short) 1);
                }
                str = "+1";
            }
        }
        return new Reward(id, type, str);
    }

    private static int roundDownTo50(int value) {
        return (value / 50) * 50;
    }

    static boolean tryConsumeDailySession(int userId) {
        LocalDate today = dateSupplier.get();
        synchronized (DAILY_LIMIT_LOCK) {
            if (!today.equals(currentLimitDate.get())) {
                dailySessionCounts.clear();
                currentLimitDate.set(today);
            }
            int used = dailySessionCounts.getOrDefault(userId, 0);
            if (used >= MAX_DAILY_GIFT_SESSIONS) {
                return false;
            }
            dailySessionCounts.put(userId, used + 1);
            return true;
        }
    }

    static int getDailySessionCount(int userId) {
        LocalDate today = dateSupplier.get();
        synchronized (DAILY_LIMIT_LOCK) {
            if (!today.equals(currentLimitDate.get())) {
                return 0;
            }
            return dailySessionCounts.getOrDefault(userId, 0);
        }
    }

    static boolean hasRemainingDailySession(int userId) {
        return getDailySessionCount(userId) < MAX_DAILY_GIFT_SESSIONS;
    }

    static void resetDailyLimitsForTest(Supplier<LocalDate> customDateSupplier) {
        synchronized (DAILY_LIMIT_LOCK) {
            dateSupplier = customDateSupplier != null ? customDateSupplier : LocalDate::now;
            dailySessionCounts.clear();
            currentLimitDate.set(dateSupplier.get());
        }
    }

    private void ensureSchedulerRunning() {
        if (!running) {
            running = true;
            giftTask = getScheduler().scheduleAtFixedRate(this::onTick, 1, 1, TimeUnit.SECONDS);
        }
    }

    /**
     * Đặt quyền mở hộp quà ở trạng thái chờ ngay trước khi gửi MAP_SELECT (75).
     * Khi client chuyển về phòng chờ và gửi GET_LUCKYGIFT (-3), hộp quà sẽ được mở ngay lập tức.
     */
    public synchronized void prepareGiftBoxOpening(List<User> winners, int freeGiftBoxCount) {
        stopGiftEvent();
        if (winners == null || winners.isEmpty()) {
            return;
        }

        for (User u : winners) {
            if (u != null && hasRemainingDailySession(u.getUserId())) {
                pendingGifts.put(u.getUserId(), new PendingGift(u, freeGiftBoxCount, PENDING_CLAIM_TIMEOUT_SECONDS));
            }
        }

        if (!pendingGifts.isEmpty()) {
            ensureSchedulerRunning();
        }
    }

    public synchronized void startGiftBoxOpening(List<User> winners, int freeGiftBoxCount) {
        if (running || winners == null || winners.isEmpty()) {
            return;
        }

        List<User> eligibleWinners = new ArrayList<>();
        for (User u : winners) {
            if (u != null && tryConsumeDailySession(u.getUserId())) {
                eligibleWinners.add(u);
            }
        }

        if (eligibleWinners.isEmpty()) {
            return;
        }

        // Khởi tạo trạng thái từng người
        for (User u : eligibleWinners) {
            GiftBoxState state = new GiftBoxState(u, freeGiftBoxCount, DEFAULT_GIFT_TIME);
            userGiftStates.put(u.getUserId(), state);
            sendStartMessage(u, freeGiftBoxCount, DEFAULT_GIFT_TIME);
        }

        ensureSchedulerRunning();
    }

    private synchronized void onTick() {
        if (!running) {
            return;
        }
        try {
            // Hết hạn các quyền chờ mở quà nếu client không gửi -3
            pendingGifts.entrySet().removeIf(entry -> {
                PendingGift pending = entry.getValue();
                pending.remainingSeconds--;
                return pending.remainingSeconds <= 0;
            });

            // Lặp qua toàn bộ người chơi đang mở quà
            for (GiftBoxState state : userGiftStates.values()) {
                if (!state.openingGift) {
                    continue;
                }

                state.remainingSeconds--;

                if (state.openedGiftCount >= MAX_OPENED_GIFTS || state.remainingSeconds <= 0) {
                    finishForPlayer(state);
                }
            }

            // Dừng khi không còn người chơi nào chờ nhận hoặc đang mở quà
            if (allPlayersDone()) {
                stopGiftEvent();
            }
        } catch (Exception e) {
            log.error("Error in GiftBoxService tick", e);
        }
    }

    private boolean allPlayersDone() {
        return pendingGifts.isEmpty() && userGiftStates.values().stream().noneMatch(s -> s.openingGift);
    }

    public synchronized boolean isOpeningGift(int userId) {
        if (pendingGifts.containsKey(userId)) {
            return true;
        }
        GiftBoxState state = userGiftStates.get(userId);
        return state != null && state.openingGift;
    }

    private void finishForPlayer(GiftBoxState state) {
        if (!state.openingGift) {
            return;
        }
        state.openingGift = false;
        sendGiftResults(state);
    }

    public synchronized void cancelForPlayer(int userId) {
        pendingGifts.remove(userId);
        GiftBoxState state = userGiftStates.remove(userId);
        if (state != null) {
            state.openingGift = false;
        }
        if (running && allPlayersDone()) {
            stopGiftEvent();
        }
    }

    public synchronized void stopGiftEvent() {
        if (giftTask != null) {
            giftTask.cancel(false);
            giftTask = null;
        }
        running = false;
        pendingGifts.clear();
        userGiftStates.clear();
    }

    public synchronized void openGiftBoxAfterFight(int userId, byte boxIndex) {
        // Client gửi -3 ngay sau khi nhận MAP_SELECT (75) và chuyển về phòng chờ PrepareScr
        if (boxIndex == -3) {
            PendingGift pending = pendingGifts.remove(userId);
            if (pending == null) {
                return;
            }
            if (!tryConsumeDailySession(userId)) {
                if (running && allPlayersDone()) {
                    stopGiftEvent();
                }
                return;
            }
            GiftBoxState state = new GiftBoxState(pending.user, pending.freeGiftBoxCount, DEFAULT_GIFT_TIME);
            userGiftStates.put(userId, state);
            sendStartMessage(pending.user, pending.freeGiftBoxCount, DEFAULT_GIFT_TIME);
            ensureSchedulerRunning();
            return;
        }

        GiftBoxState state = userGiftStates.get(userId);
        if (state == null || !state.openingGift) {
            return;
        }

        if (boxIndex == -2) {// Lệnh đóng mở quà
            finishForPlayer(state);
            if (allPlayersDone()) {
                stopGiftEvent();
            }
            return;
        }
        if (state.openedGiftCount >= MAX_OPENED_GIFTS) {
            finishForPlayer(state);
            if (allPlayersDone()) {
                stopGiftEvent();
            }
            return;
        }
        if (boxIndex < 0 || boxIndex >= state.giftOpened.length || state.giftOpened[boxIndex]) {// Kiểm tra chỉ số hợp lệ
            return;
        }

        User user = state.user;
        if (state.freeGiftBoxCount > 0) {
            state.freeGiftBoxCount--;
        } else if (user.getXu() >= XU_COST_PER_GIFT) {
            user.updateXu(-XU_COST_PER_GIFT);
        } else {
            finishForPlayer(state);
            if (allPlayersDone()) {
                stopGiftEvent();
            }
            return;
        }

        state.giftOpened[boxIndex] = true;
        state.openedGiftCount++;

        Reward reward = generateAndProcessReward(user);
        try {
            Message ms = new Message(Cmd.GET_LUCKYGIFT);
            DataOutputStream ds = ms.writer();
            ds.writeByte(0);
            ds.writeByte(boxIndex);
            ds.writeByte(reward.type);
            ds.writeByte(reward.id);
            ds.writeUTF(reward.str);
            ds.flush();
            messageSender.sendTo(user, ms);
        } catch (IOException e) {
            e.printStackTrace();
        }

        if (state.openedGiftCount >= MAX_OPENED_GIFTS) {
            finishForPlayer(state);
            if (allPlayersDone()) {
                stopGiftEvent();
            }
        }
    }
}
