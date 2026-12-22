package com.tuyenngoc.gameserver.dao;

import com.tuyenngoc.gameserver.constant.AccountStatus;
import com.tuyenngoc.gameserver.dao.AccountDAO;
import com.tuyenngoc.gameserver.dto.AccountDTO;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import org.junit.jupiter.api.Test;
import org.mindrot.jbcrypt.BCrypt;

import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

class AccountDAOP0Test {

    private static HikariCPManager fakeHikariManager(AtomicBoolean connectionClosed,
                                                     String accountId,
                                                     String hashedPassword,
                                                     String status) {
        ResultSet resultSet = (ResultSet) Proxy.newProxyInstance(
                ResultSet.class.getClassLoader(),
                new Class<?>[]{ResultSet.class},
                new java.lang.reflect.InvocationHandler() {
                    private boolean returnedRow = false;

                    @Override
                    public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args) {
                        return switch (method.getName()) {
                            case "next" -> {
                                if (!returnedRow) {
                                    returnedRow = true;
                                    yield true;
                                }
                                yield false;
                            }
                            case "getString" -> switch ((String) args[0]) {
                                case "account_id" -> accountId;
                                case "password" -> hashedPassword;
                                case "status" -> status;
                                default -> null;
                            };
                            case "close" -> null;
                            default -> null;
                        };
                    }
                }
        );

        PreparedStatement statement = (PreparedStatement) Proxy.newProxyInstance(
                PreparedStatement.class.getClassLoader(),
                new Class<?>[]{PreparedStatement.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "executeQuery" -> resultSet;
                    case "setString", "close" -> null;
                    default -> null;
                }
        );

        Connection connection = (Connection) Proxy.newProxyInstance(
                Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "prepareStatement" -> statement;
                    case "close" -> {
                        connectionClosed.set(true);
                        yield null;
                    }
                    case "isClosed" -> connectionClosed.get();
                    default -> null;
                }
        );

        return new HikariCPManager() {
            @Override
            public Connection getConnection() {
                connectionClosed.set(false);
                return connection;
            }
        };
    }

    @Test
    void findByUsernameAndPasswordReleasesConnectionBeforePasswordVerification() {
        AtomicBoolean connectionClosed = new AtomicBoolean(false);
        AtomicBoolean verifierSawClosedConnection = new AtomicBoolean(false);
        String hashed = BCrypt.hashpw("secret123", BCrypt.gensalt(4));

        HikariCPManager hikari = fakeHikariManager(connectionClosed, "acc-1", hashed, "ACTIVE");
        AccountDAO dao = new AccountDAO(hikari, (plain, hash) -> {
            verifierSawClosedConnection.set(connectionClosed.get());
            return BCrypt.checkpw(plain, hash);
        }, 2);

        AccountDTO result = dao.findByUsernameAndPassword("tester", "secret123");

        assertNotNull(result);
        assertEquals("acc-1", result.getAccountId());
        assertEquals(AccountStatus.ACTIVE, result.getStatus());
        assertTrue(verifierSawClosedConnection.get(),
                "JDBC Connection must be closed BEFORE BCrypt password verification starts");
    }

    @Test
    void existsByAccountIdAndPasswordReleasesConnectionBeforePasswordVerification() {
        AtomicBoolean connectionClosed = new AtomicBoolean(false);
        AtomicBoolean verifierSawClosedConnection = new AtomicBoolean(false);
        String hashed = BCrypt.hashpw("oldpass", BCrypt.gensalt(4));

        HikariCPManager hikari = fakeHikariManager(connectionClosed, "acc-1", hashed, "ACTIVE");
        AccountDAO dao = new AccountDAO(hikari, (plain, hash) -> {
            verifierSawClosedConnection.set(connectionClosed.get());
            return BCrypt.checkpw(plain, hash);
        }, 2);

        assertTrue(dao.existsByAccountIdAndPassword("acc-1", "oldpass"));
        assertTrue(verifierSawClosedConnection.get(),
                "JDBC Connection must be closed BEFORE BCrypt password verification starts");
    }

    @Test
    void malformedBcryptHashReturnsNullSafely() {
        AtomicBoolean connectionClosed = new AtomicBoolean(false);
        HikariCPManager hikari = fakeHikariManager(connectionClosed, "acc-1", "not-a-valid-bcrypt-hash", "ACTIVE");
        AccountDAO dao = new AccountDAO(hikari);

        assertNull(dao.findByUsernameAndPassword("tester", "secret123"));
        assertTrue(connectionClosed.get());
    }
}
