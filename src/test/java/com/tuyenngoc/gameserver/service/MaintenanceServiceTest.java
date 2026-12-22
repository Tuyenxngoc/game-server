package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.server.ServerManager;
import com.tuyenngoc.gameserver.service.MaintenanceService;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class MaintenanceServiceTest {

    private static final class RecordingMessageSender extends MessageSender {
        final List<String> broadcasts = new CopyOnWriteArrayList<>();

        RecordingMessageSender(ServerManager serverManager) {
            super(serverManager);
        }

        @Override
        public void sendServerInfo(User user, String message, boolean toServer) {
            if (toServer) {
                broadcasts.add(message);
            }
        }
    }

    @Test
    void countdownBroadcastsAndTriggersShutdown() throws InterruptedException {
        ServerManager serverManager = new ServerManager(null, null, null, null, null);
        RecordingMessageSender sender = new RecordingMessageSender(serverManager);
        CountDownLatch shutdownLatch = new CountDownLatch(1);

        MaintenanceService service = new MaintenanceService(serverManager, sender, shutdownLatch::countDown, 25L);
        try {
            assertTrue(service.startCountdown(3));
            assertTrue(serverManager.isMaintenanceMode());
            assertFalse(service.startCountdown(5), "Should reject duplicate countdown");

            assertTrue(shutdownLatch.await(2, TimeUnit.SECONDS), "Shutdown action should run when countdown hits 0");
            assertFalse(service.isScheduled());
            assertEquals(0, service.getRemainingSeconds());
            assertFalse(sender.broadcasts.isEmpty());
            assertTrue(sender.broadcasts.getFirst().contains("3 giây"));
        } finally {
            service.shutdown();
        }
    }

    @Test
    void cancelStopsCountdownAndDisablesMaintenanceMode() {
        ServerManager serverManager = new ServerManager(null, null, null, null, null);
        RecordingMessageSender sender = new RecordingMessageSender(serverManager);
        CountDownLatch shutdownLatch = new CountDownLatch(1);

        MaintenanceService service = new MaintenanceService(serverManager, sender, shutdownLatch::countDown, 1000L);
        try {
            assertTrue(service.startCountdown(60));
            assertTrue(service.isScheduled());
            assertTrue(serverManager.isMaintenanceMode());

            assertTrue(service.cancel());
            assertFalse(service.isScheduled());
            assertFalse(serverManager.isMaintenanceMode());
            assertEquals(0, service.getRemainingSeconds());
            assertEquals(1, shutdownLatch.getCount());
            assertTrue(sender.broadcasts.stream().anyMatch(msg -> msg.contains("đã được hủy")));
        } finally {
            service.shutdown();
        }
    }

    @Test
    void reminderIntervalsMatchExpectedMilestones() {
        assertTrue(MaintenanceService.shouldBroadcastReminder(180));
        assertTrue(MaintenanceService.shouldBroadcastReminder(60));
        assertTrue(MaintenanceService.shouldBroadcastReminder(30));
        assertTrue(MaintenanceService.shouldBroadcastReminder(10));
        assertFalse(MaintenanceService.shouldBroadcastReminder(45));
        assertFalse(MaintenanceService.shouldBroadcastReminder(5));
    }
}
