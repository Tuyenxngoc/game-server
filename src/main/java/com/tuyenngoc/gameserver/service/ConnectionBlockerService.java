package com.tuyenngoc.gameserver.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public class ConnectionBlockerService {
    public static final int DEFAULT_MAX_CONNECTIONS_PER_IP = 8;

    private final int maxConnectionsPerIp;
    private final Map<String, AtomicInteger> connectionMap = new ConcurrentHashMap<>();

    public ConnectionBlockerService() {
        this(DEFAULT_MAX_CONNECTIONS_PER_IP);
    }

    public ConnectionBlockerService(int maxConnectionsPerIp) {
        this.maxConnectionsPerIp = maxConnectionsPerIp;
    }

    /**
     * Tăng số kết nối hiện tại một cách atomic. Trả về true nếu kết nối được phép, false nếu vượt giới hạn.
     * Khi trả về false, bộ đếm không bị tăng.
     */
    public boolean tryIncrementConnection(String ipAddress) {
        if (ipAddress == null || ipAddress.isEmpty()) {
            return true;
        }
        AtomicBoolean allowed = new AtomicBoolean(false);
        connectionMap.compute(ipAddress, (ip, count) -> {
            int current = (count == null) ? 0 : count.get();
            if (current >= maxConnectionsPerIp) {
                allowed.set(false);
                return count;
            }
            allowed.set(true);
            if (count == null) {
                return new AtomicInteger(1);
            }
            count.incrementAndGet();
            return count;
        });
        return allowed.get();
    }

    /**
     * Giảm số kết nối một cách atomic khi kết thúc. Tự động xóa key khi về 0.
     */
    public void decrementConnection(String ipAddress) {
        if (ipAddress == null || ipAddress.isEmpty()) {
            return;
        }
        connectionMap.computeIfPresent(ipAddress, (ip, count) -> {
            int remaining = count.decrementAndGet();
            return remaining <= 0 ? null : count;
        });
    }

    public int getConnectionCount(String ipAddress) {
        if (ipAddress == null || ipAddress.isEmpty()) {
            return 0;
        }
        AtomicInteger count = connectionMap.get(ipAddress);
        return count != null ? count.get() : 0;
    }
}
