package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.dao.RankingDAO;
import com.tuyenngoc.gameserver.dao.UserMailDAO;
import com.tuyenngoc.gameserver.dto.UserLeaderboardDTO;
import com.tuyenngoc.gameserver.service.LeaderboardService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class LeaderboardServiceTest {

    private static List<UserLeaderboardDTO> makeEntries(int count) {
        List<UserLeaderboardDTO> list = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            UserLeaderboardDTO dto = new UserLeaderboardDTO();
            dto.setIndex((byte) i);
            dto.setUserId(1000 + i);
            dto.setUsername("player" + i);
            list.add(dto);
        }
        return list;
    }

    private static final class StubRankingDAO extends RankingDAO {
        volatile List<UserLeaderboardDTO> topCup = List.of();
        volatile List<UserLeaderboardDTO> topMasters = List.of();

        StubRankingDAO() {
            super(null);
        }

        @Override
        public List<UserLeaderboardDTO> getTopCup() {
            return topCup;
        }

        @Override
        public List<UserLeaderboardDTO> getTopMasters() {
            return topMasters;
        }

        @Override
        public List<UserLeaderboardDTO> getTopRichestXu() {
            return List.of();
        }

        @Override
        public List<UserLeaderboardDTO> getTopRichestLuong() {
            return List.of();
        }

        @Override
        public List<UserLeaderboardDTO> getWeeklyTopCup() {
            return List.of();
        }

        @Override
        public List<UserLeaderboardDTO> getWeeklyTopRichest() {
            return List.of();
        }
    }

    private static final class RecordingUserMailDAO extends UserMailDAO {
        record InsertedMail(int userId, String title, String content, String rewardType,
                            String rewardValueJson, String source, long sourceId) {}

        final List<InsertedMail> inserted = new ArrayList<>();
        private final Set<String> dedupeKeys = new HashSet<>();

        RecordingUserMailDAO() {
            super(null);
        }

        @Override
        public synchronized boolean insertRewardMailIfAbsent(int userId,
                                                             String title,
                                                             String content,
                                                             String rewardType,
                                                             String rewardValueJson,
                                                             String source,
                                                             long sourceId) {
            String key = userId + ":" + source + ":" + sourceId;
            if (!dedupeKeys.add(key)) {
                return false;
            }
            inserted.add(new InsertedMail(userId, title, content, rewardType, rewardValueJson, source, sourceId));
            return true;
        }
    }

    @Test
    void initLoadsLeaderboardsWithoutAwardingBonusGifts() {
        StubRankingDAO rankingDAO = new StubRankingDAO();
        rankingDAO.topCup = makeEntries(5);
        RecordingUserMailDAO mailDAO = new RecordingUserMailDAO();

        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        Instant now = LocalDateTime.of(2026, 12, 13, 20, 15, 0).atZone(zone).toInstant();
        LeaderboardService service = new LeaderboardService(rankingDAO, mailDAO, Clock.fixed(now, zone));
        try {
            service.init();
            assertTrue(service.isComplete());
            assertEquals(5, service.getUsers(0, 0, 10).size());
            assertTrue(mailDAO.inserted.isEmpty(), "Startup/restart must NOT award daily top bonus gifts");
        } finally {
            service.shutdown();
        }
    }

    @Test
    void midnightCycleAwardsTopThreeViaUserMailsIdempotently() {
        StubRankingDAO rankingDAO = new StubRankingDAO();
        rankingDAO.topCup = makeEntries(5);
        RecordingUserMailDAO mailDAO = new RecordingUserMailDAO();

        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        Instant midnight = LocalDateTime.of(2026, 12, 14, 0, 0, 0).atZone(zone).toInstant();
        LeaderboardService service = new LeaderboardService(rankingDAO, mailDAO, Clock.fixed(midnight, zone));
        try {
            service.runMidnightCycle();
            assertEquals(3, mailDAO.inserted.size());
            for (int i = 0; i < 3; i++) {
                var mail = mailDAO.inserted.get(i);
                assertEquals(1001 + i, mail.userId());
                assertEquals(UserMailDAO.REWARD_TYPE_XU, mail.rewardType());
                assertEquals(GameConstants.TOP_BONUS[i], UserMailDAO.parseRewardAmount(mail.rewardValueJson()));
                assertEquals(UserMailDAO.SOURCE_TOP_CUP, mail.source());
                assertEquals(20261214L, mail.sourceId());
            }

            // Re-running on the same date must not duplicate rewards
            service.runMidnightCycle();
            assertEquals(3, mailDAO.inserted.size());

            // Next day awards fresh mails
            service.addBonusGiftsForPlayers(LocalDate.of(2026, 12, 15));
            assertEquals(6, mailDAO.inserted.size());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void computeDelayUntilNextMidnightIsExact() {
        ZoneId zone = ZoneId.of("Asia/Ho_Chi_Minh");
        Instant now = LocalDateTime.of(2026, 12, 13, 20, 15, 0).atZone(zone).toInstant();
        LeaderboardService service = new LeaderboardService(new StubRankingDAO(), new RecordingUserMailDAO(), Clock.fixed(now, zone));
        try {
            long expectedMs = (3 * 60 + 45) * 60 * 1000L;
            assertEquals(expectedMs, service.computeDelayUntilNextMidnightMs());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void paginationHandlesExactMultiplesOfTenAndBounds() {
        StubRankingDAO rankingDAO = new StubRankingDAO();
        LeaderboardService service = new LeaderboardService(rankingDAO, new RecordingUserMailDAO());
        try {
            rankingDAO.topCup = List.of();
            service.refreshAllLeaderboards();
            assertEquals(0, service.getTotalPageByType((byte) 0));
            assertTrue(service.getUsers(0, 0, 10).isEmpty());

            rankingDAO.topCup = makeEntries(10);
            service.refreshAllLeaderboards();
            assertEquals(0, service.getTotalPageByType((byte) 0));
            assertEquals(10, service.getUsers(0, 0, 10).size());
            assertTrue(service.getUsers(0, 1, 10).isEmpty());

            rankingDAO.topCup = makeEntries(20);
            service.refreshAllLeaderboards();
            assertEquals(1, service.getTotalPageByType((byte) 0));
            assertEquals(10, service.getUsers(0, 1, 10).size());
            assertTrue(service.getUsers(0, 2, 10).isEmpty());

            rankingDAO.topCup = makeEntries(100);
            service.refreshAllLeaderboards();
            assertEquals(9, service.getTotalPageByType((byte) 0));
            assertEquals(10, service.getUsers(0, 9, 10).size());

            // Out-of-bounds type/page never throw
            assertEquals(0, service.getTotalPageByType((byte) -1));
            assertEquals(0, service.getTotalPageByType((byte) 99));
            assertTrue(service.getUsers(-1, 0, 10).isEmpty());
            assertTrue(service.getUsers(0, -1, 10).isEmpty());
        } finally {
            service.shutdown();
        }
    }

    @Test
    void concurrentReadsDuringRefreshNeverThrow() throws Exception {
        StubRankingDAO rankingDAO = new StubRankingDAO();
        rankingDAO.topCup = makeEntries(50);
        LeaderboardService service = new LeaderboardService(rankingDAO, new RecordingUserMailDAO());
        service.refreshAllLeaderboards();

        AtomicBoolean running = new AtomicBoolean(true);
        ExecutorService pool = Executors.newFixedThreadPool(4);
        CountDownLatch started = new CountDownLatch(3);
        List<Future<?>> readers = new ArrayList<>();
        try {
            for (int r = 0; r < 3; r++) {
                readers.add(pool.submit(() -> {
                    started.countDown();
                    while (running.get()) {
                        int maxPage = service.getTotalPageByType((byte) 0);
                        for (int p = 0; p <= maxPage + 1; p++) {
                            List<UserLeaderboardDTO> page = service.getUsers(0, p, 10);
                            for (UserLeaderboardDTO dto : page) {
                                assertNotNull(dto.getUsername());
                            }
                        }
                    }
                }));
            }
            assertTrue(started.await(2, TimeUnit.SECONDS));

            for (int i = 0; i < 200; i++) {
                rankingDAO.topCup = makeEntries((i % 5) * 10 + 3);
                service.refreshAllLeaderboards();
            }
            running.set(false);
            for (Future<?> f : readers) {
                f.get(3, TimeUnit.SECONDS);
            }
        } finally {
            running.set(false);
            pool.shutdownNow();
            service.shutdown();
        }
    }

    @Test
    void parseRewardAmountSupportsCommonFormats() {
        assertEquals(30000, UserMailDAO.parseRewardAmount("{\"amount\":30000}"));
        assertEquals(20000, UserMailDAO.parseRewardAmount("{\"xu\":20000}"));
        assertEquals(50, UserMailDAO.parseRewardAmount("{\"luong\":50}"));
        assertEquals(10000, UserMailDAO.parseRewardAmount("10000"));
        assertEquals(0, UserMailDAO.parseRewardAmount("not-json"));
        assertEquals(0, UserMailDAO.parseRewardAmount(null));
    }
}
