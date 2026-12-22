package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.dao.RankingDAO;
import com.tuyenngoc.gameserver.dao.UserMailDAO;
import com.tuyenngoc.gameserver.dto.UserLeaderboardDTO;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReferenceArray;

@Slf4j
public class LeaderboardService {
    public static final String[] CATEGORIES = {"DANH DỰ", "CAO THỦ", "ĐẠI GIA XU", "ĐẠI GIA LƯỢNG", "DANH DỰ TUẦN", "ĐẠI GIA TUẦN"};
    public static final String[] LABELS = {"Danh dự", "XP", "Xu", "Lượng", "Danh dự", "Xu"};
    public static final int PAGE_SIZE = 10;
    private static final String TOP_CUP_MAIL_TITLE = "Phần thưởng Top Danh Dự";

    private final RankingDAO rankingDAO;
    private final UserMailDAO userMailDAO;
    private final Clock clock;
    private final ScheduledExecutorService scheduler;
    private final AtomicReferenceArray<List<UserLeaderboardDTO>> leaderboardEntries;
    @Getter
    private volatile boolean isComplete;
    private volatile boolean shutdownRequested;

    public LeaderboardService(RankingDAO rankingDAO, UserMailDAO userMailDAO) {
        this(rankingDAO, userMailDAO, Clock.systemDefaultZone());
    }

    LeaderboardService(RankingDAO rankingDAO, UserMailDAO userMailDAO, Clock clock) {
        this.rankingDAO = rankingDAO;
        this.userMailDAO = userMailDAO;
        this.clock = clock;
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "leaderboard-scheduler");
            t.setDaemon(true);
            return t;
        });
        this.leaderboardEntries = new AtomicReferenceArray<>(CATEGORIES.length);
        for (int i = 0; i < CATEGORIES.length; i++) {
            this.leaderboardEntries.set(i, List.of());
        }
    }

    public void init() {
        // Load leaderboards immediately on startup WITHOUT awarding daily top gifts.
        refreshAllLeaderboards();
        isComplete = true;
        scheduleNextMidnightRun();
    }

    public void shutdown() {
        shutdownRequested = true;
        scheduler.shutdownNow();
    }

    long computeDelayUntilNextMidnightMs() {
        LocalDateTime now = LocalDateTime.now(clock);
        LocalDateTime nextMidnight = now.toLocalDate().plusDays(1).atStartOfDay();
        long delayMs = Duration.between(now, nextMidnight).toMillis();
        return Math.max(1_000L, delayMs);
    }

    private void scheduleNextMidnightRun() {
        if (shutdownRequested || scheduler.isShutdown()) {
            return;
        }
        long delayMs = computeDelayUntilNextMidnightMs();
        log.info("Scheduled next leaderboard refresh & top reward at midnight (in {} ms)", delayMs);
        scheduler.schedule(() -> {
            try {
                runMidnightCycle();
            } catch (Exception e) {
                log.error("Unexpected error during midnight leaderboard cycle: {}", e.getMessage(), e);
            } finally {
                scheduleNextMidnightRun();
            }
        }, delayMs, TimeUnit.MILLISECONDS);
    }

    void runMidnightCycle() {
        refreshAllLeaderboards();
        isComplete = true;
        addBonusGiftsForPlayers(LocalDate.now(clock));
        log.info("Completed midnight leaderboard refresh and top reward distribution");
    }

    void refreshAllLeaderboards() {
        for (int i = 0; i < CATEGORIES.length; i++) {
            try {
                refreshXH(i);
            } catch (Exception e) {
                log.error("Failed to refresh leaderboard category {}: {}", i, e.getMessage(), e);
            }
        }
    }

    void addBonusGiftsForPlayers(LocalDate rewardDate) {
        if (userMailDAO == null) {
            return;
        }
        List<UserLeaderboardDTO> topCup = leaderboardEntries.get(0);
        long sourceId = toDateSourceId(rewardDate);
        int limit = Math.min(GameConstants.TOP_BONUS.length, topCup.size());
        for (int i = 0; i < limit; i++) {
            UserLeaderboardDTO entry = topCup.get(i);
            int bonusXu = GameConstants.TOP_BONUS[i];
            String content = GameString.createDailyTopRewardMessage(bonusXu);
            String rewardValueJson = "{\"amount\":" + bonusXu + "}";
            userMailDAO.insertRewardMailIfAbsent(
                    entry.getUserId(),
                    TOP_CUP_MAIL_TITLE,
                    content,
                    UserMailDAO.REWARD_TYPE_XU,
                    rewardValueJson,
                    UserMailDAO.SOURCE_TOP_CUP,
                    sourceId
            );
        }
    }

    static long toDateSourceId(LocalDate date) {
        return date.getYear() * 10_000L + date.getMonthValue() * 100L + date.getDayOfMonth();
    }

    public int getTotalPageByType(byte type) {
        if (type < 0 || type >= CATEGORIES.length) {
            return 0;
        }
        int size = leaderboardEntries.get(type).size();
        return size == 0 ? 0 : (size - 1) / PAGE_SIZE;
    }

    public List<UserLeaderboardDTO> getUsers(int type, int page, int pageSize) {
        if (type < 0 || type >= CATEGORIES.length || page < 0 || pageSize <= 0) {
            return List.of();
        }
        List<UserLeaderboardDTO> list = leaderboardEntries.get(type);
        int startIndex = page * pageSize;
        if (startIndex >= list.size()) {
            return List.of();
        }
        int endIndex = Math.min(startIndex + pageSize, list.size());
        return list.subList(startIndex, endIndex);
    }

    private void refreshXH(int type) {
        List<UserLeaderboardDTO> fetched = switch (type) {
            case 0 -> rankingDAO.getTopCup();
            case 1 -> rankingDAO.getTopMasters();
            case 2 -> rankingDAO.getTopRichestXu();
            case 3 -> rankingDAO.getTopRichestLuong();
            case 4 -> rankingDAO.getWeeklyTopCup();
            case 5 -> rankingDAO.getWeeklyTopRichest();
            default -> List.of();
        };
        leaderboardEntries.set(type, fetched == null ? List.of() : List.copyOf(fetched));
    }
}
