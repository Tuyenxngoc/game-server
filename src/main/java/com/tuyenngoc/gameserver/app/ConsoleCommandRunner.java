package com.tuyenngoc.gameserver.app;

import com.tuyenngoc.gameserver.server.ServerManager;
import com.tuyenngoc.gameserver.service.MaintenanceService;
import lombok.extern.slf4j.Slf4j;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

@Slf4j
public class ConsoleCommandRunner {
    private final ServerManager serverManager;
    private final MaintenanceService maintenanceService;

    public ConsoleCommandRunner(ServerManager serverManager, MaintenanceService maintenanceService) {
        this.serverManager = serverManager;
        this.maintenanceService = maintenanceService;
    }

    public void start() {
        Thread thread = new Thread(this::runLoop, "ServerConsole");
        thread.setDaemon(true);
        thread.start();
    }

    private void runLoop() {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                String trimmed = line.trim();
                if (!trimmed.isEmpty() && !handleCommand(trimmed)) {
                    break;
                }
            }
        } catch (IOException e) {
            log.debug("Console CLI stopped: {}", e.getMessage());
        }
    }

    boolean handleCommand(String input) {
        String[] parts = input.split("\\s+", 2);
        String cmd = parts[0].toLowerCase();
        String arg = parts.length > 1 ? parts[1].trim() : "";

        switch (cmd) {
            case "maintain" -> handleMaintain(arg);
            case "stop" -> {
                maintenanceService.shutdown();
                serverManager.stop();
                System.exit(0);
                return false;
            }
            default -> log.info("Commands: maintain <seconds> | stop");
        }
        return true;
    }

    private void handleMaintain(String arg) {
        try {
            int seconds = Integer.parseInt(arg);
            if (seconds <= 0) {
                log.warn("Usage: maintain <seconds>");
                return;
            }
            if (!maintenanceService.startCountdown(seconds)) {
                log.warn("Maintenance already running ({}s left).", maintenanceService.getRemainingSeconds());
            }
        } catch (NumberFormatException e) {
            log.warn("Usage: maintain <seconds>");
        }
    }
}
