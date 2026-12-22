package com.tuyenngoc.gameserver.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongSupplier;

public class LoginRateLimiterService {
    private static final int LOGIN_BLOCK_DURATION_SECONDS = 10;
    static final long FAILED_WINDOW_MS = 60_000L;
    static final int MAX_FAILED_ATTEMPTS_PER_USER = 5;
    static final int MAX_FAILED_ATTEMPTS_PER_IP = 10;
    static final long USER_BLOCK_DURATION_MS = 15_000L;
    static final long IP_BLOCK_DURATION_MS = 30_000L;
    private static final int MAX_TRACKED_ENTRIES = 10_000;

    private record AttemptWindow(int failures, long windowStartMs, long blockedUntilMs) {
    }

    private final LongSupplier clock;
    private final Map<String, Long> blockedUsers = new ConcurrentHashMap<>();
    private final Map<String, AttemptWindow> userFailures = new ConcurrentHashMap<>();
    private final Map<String, AttemptWindow> ipFailures = new ConcurrentHashMap<>();

    public LoginRateLimiterService() {
        this(System::currentTimeMillis);
    }

    LoginRateLimiterService(LongSupplier clock) {
        this.clock = clock;
    }

    /**
     * Trả về số giây còn lại của cooldown sau logout, 0 nếu không bị block.
     */
    public long getRemainingLoginTime(String username) {
        if (username == null || username.isEmpty()) {
            return 0;
        }
        Long expireTime = blockedUsers.get(username);
        if (expireTime == null) {
            return 0;
        }

        long now = clock.getAsLong();
        long remainingMs = expireTime - now;

        if (remainingMs <= 0) {
            blockedUsers.remove(username, expireTime);
            return 0;
        }

        return toRemainingSeconds(remainingMs);
    }

    /**
     * Trả về số giây còn lại bị chặn đăng nhập (gộp cooldown logout + khóa do login sai theo username/IP).
     */
    public long getLoginBlockRemainingSeconds(String ip, String username) {
        long logoutRemaining = getRemainingLoginTime(username);
        long userFailRemaining = getFailureBlockRemainingSeconds(userFailures, username);
        long ipFailRemaining = getFailureBlockRemainingSeconds(ipFailures, ip);
        return Math.max(logoutRemaining, Math.max(userFailRemaining, ipFailRemaining));
    }

    /**
     * Ghi nhận một lần đăng nhập thất bại cho IP và username.
     *
     * @return {@code true} nếu IP hoặc username vừa đạt ngưỡng bị khóa.
     */
    public boolean recordLoginFailure(String ip, String username) {
        long now = clock.getAsLong();
        boolean userBlocked = recordFailure(userFailures, username, now, MAX_FAILED_ATTEMPTS_PER_USER, USER_BLOCK_DURATION_MS);
        boolean ipBlocked = recordFailure(ipFailures, ip, now, MAX_FAILED_ATTEMPTS_PER_IP, IP_BLOCK_DURATION_MS);
        return userBlocked || ipBlocked;
    }

    /**
     * Xóa bộ đếm thất bại sau khi đăng nhập thành công.
     */
    public void clearLoginFailures(String ip, String username) {
        if (username != null && !username.isEmpty()) {
            userFailures.remove(username);
        }
        if (ip != null && !ip.isEmpty()) {
            long now = clock.getAsLong();
            ipFailures.computeIfPresent(ip, (k, existing) -> existing.blockedUntilMs() > now ? existing : null);
        }
    }

    /**
     * Lưu thời gian block cho user sau khi đăng xuất.
     */
    public void saveLogoutTime(String username) {
        if (username == null || username.isEmpty()) {
            return;
        }
        long expireTime = clock.getAsLong() + LOGIN_BLOCK_DURATION_SECONDS * 1000L;
        blockedUsers.put(username, expireTime);
    }

    private long getFailureBlockRemainingSeconds(Map<String, AttemptWindow> map, String key) {
        if (key == null || key.isEmpty()) {
            return 0;
        }
        AttemptWindow window = map.get(key);
        if (window == null) {
            return 0;
        }
        long now = clock.getAsLong();
        long remainingMs = window.blockedUntilMs() - now;
        if (remainingMs > 0) {
            return toRemainingSeconds(remainingMs);
        }
        if (now - window.windowStartMs() >= FAILED_WINDOW_MS) {
            map.remove(key, window);
        }
        return 0;
    }

    private boolean recordFailure(Map<String, AttemptWindow> map,
                                  String key,
                                  long now,
                                  int maxAttempts,
                                  long blockDurationMs) {
        if (key == null || key.isEmpty()) {
            return false;
        }
        if (map.size() >= MAX_TRACKED_ENTRIES) {
            evictExpired(map, now);
        }

        AtomicBoolean triggeredBlock = new AtomicBoolean(false);
        map.compute(key, (k, existing) -> {
            if (existing == null || (existing.blockedUntilMs() <= now && now - existing.windowStartMs() >= FAILED_WINDOW_MS)) {
                int failures = 1;
                long blockedUntil = failures >= maxAttempts ? now + blockDurationMs : 0L;
                if (blockedUntil > 0L) {
                    triggeredBlock.set(true);
                }
                return new AttemptWindow(failures, now, blockedUntil);
            }
            if (existing.blockedUntilMs() > now) {
                triggeredBlock.set(true);
                return existing;
            }
            int failures = existing.failures() + 1;
            if (failures >= maxAttempts) {
                triggeredBlock.set(true);
                return new AttemptWindow(failures, existing.windowStartMs(), now + blockDurationMs);
            }
            return new AttemptWindow(failures, existing.windowStartMs(), 0L);
        });
        return triggeredBlock.get();
    }

    private static void evictExpired(Map<String, AttemptWindow> map, long now) {
        map.entrySet().removeIf(entry -> {
            AttemptWindow window = entry.getValue();
            return window.blockedUntilMs() <= now && now - window.windowStartMs() >= FAILED_WINDOW_MS;
        });
    }

    private static long toRemainingSeconds(long remainingMs) {
        return (remainingMs + 999L) / 1000L;
    }
}
