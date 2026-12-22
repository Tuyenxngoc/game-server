package com.tuyenngoc.gameserver.app;

import ch.qos.logback.classic.AsyncAppender;
import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.joran.JoranConfigurator;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.Appender;
import ch.qos.logback.core.joran.spi.JoranException;
import ch.qos.logback.core.rolling.RollingFileAppender;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Pins the production logback.xml: fight-loop threads log on every packet sent,
 * so the default level and the appender setup directly affect match latency.
 */
class LogbackConfigTest {

    private static final String APP_LOGGER = "com.tuyenngoc.gameserver";

    private LoggerContext loadProductionConfig(Map<String, String> properties) throws JoranException {
        LoggerContext context = new LoggerContext();
        properties.forEach(context::putProperty);
        JoranConfigurator configurator = new JoranConfigurator();
        configurator.setContext(context);
        configurator.doConfigure(LogbackConfigTest.class.getResource("/logback.xml"));
        return context;
    }

    @Test
    void appLoggerDefaultsToInfoSoPerPacketDebugLogsAreOff() throws JoranException {
        LoggerContext context = loadProductionConfig(Map.of());
        try {
            assertEquals(Level.INFO, context.getLogger(APP_LOGGER).getEffectiveLevel());
        } finally {
            context.stop();
        }
    }

    @Test
    void appLogLevelCanBeRaisedToDebugWithProperty() throws JoranException {
        LoggerContext context = loadProductionConfig(Map.of("APP_LOG_LEVEL", "DEBUG"));
        try {
            assertEquals(Level.DEBUG, context.getLogger(APP_LOGGER).getEffectiveLevel());
        } finally {
            context.stop();
        }
    }

    @Test
    void consoleAndFileAreWrittenByNonBlockingAsyncAppenders() throws JoranException {
        LoggerContext context = loadProductionConfig(Map.of());
        try {
            Logger root = context.getLogger(Logger.ROOT_LOGGER_NAME);
            for (String name : List.of("ASYNC_STDOUT", "ASYNC_FILE")) {
                Appender<ILoggingEvent> appender = root.getAppender(name);
                AsyncAppender async = assertInstanceOf(AsyncAppender.class, appender, name + " must be async");
                assertTrue(async.isNeverBlock(), name + " must drop events instead of blocking the caller");
                assertEquals(8192, async.getQueueSize(), name + " queueSize must match production config");
            }
            assertNull(root.getAppender("STDOUT"), "Console must not be attached synchronously to root");
            assertNull(root.getAppender("FILE"), "File must not be attached synchronously to root");
            assertInstanceOf(RollingFileAppender.class, root.getAppender("ERROR_FILE"),
                    "ERROR_FILE must remain synchronous so crash errors are flushed immediately");
        } finally {
            context.stop();
        }
    }
}
