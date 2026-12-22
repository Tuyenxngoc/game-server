package com.tuyenngoc.gameserver.app;

import ch.qos.logback.classic.LoggerContext;
import com.tuyenngoc.gameserver.server.ServerManager;
import com.tuyenngoc.gameserver.service.MaintenanceService;
import org.slf4j.LoggerFactory;

public class GameServer {
    public static void main(String[] args) {
        BeanRegistry.registerBeans();
        ApplicationContext context = ApplicationContext.getInstance();
        ServerManager serverManager = context.getBean(ServerManager.class);
        MaintenanceService maintenanceService = context.getBean(MaintenanceService.class);

        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            try {
                maintenanceService.shutdown();
                serverManager.stop();
            } finally {
                // Log đi qua AsyncAppender (xem logback.xml): phải stop LoggerContext để xả hàng đợi,
                // nếu không các dòng log lúc tắt server (lưu user, ghi XP clan...) bị mất khi JVM thoát.
                if (LoggerFactory.getILoggerFactory() instanceof LoggerContext loggerContext) {
                    loggerContext.stop();
                }
            }
        }, "ServerShutdownHook"));

        new ConsoleCommandRunner(serverManager, maintenanceService).start();

        serverManager.init();
        serverManager.start();
    }
}
