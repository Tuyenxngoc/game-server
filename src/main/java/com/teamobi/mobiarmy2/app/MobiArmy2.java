package com.teamobi.mobiarmy2.app;

import ch.qos.logback.classic.LoggerContext;
import com.teamobi.mobiarmy2.server.ServerManager;
import com.teamobi.mobiarmy2.service.MaintenanceService;
import org.slf4j.LoggerFactory;

public class MobiArmy2 {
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
