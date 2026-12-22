package com.tuyenngoc.gameserver.dao;

import com.tuyenngoc.gameserver.constant.AccountStatus;
import com.tuyenngoc.gameserver.dto.AccountDTO;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import lombok.extern.slf4j.Slf4j;
import org.mindrot.jbcrypt.BCrypt;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.function.BiPredicate;

@Slf4j
public class AccountDAO {
    private static final long BCRYPT_ACQUIRE_TIMEOUT_MS = 2_000L;

    private final HikariCPManager hikariCPManager;
    private final BiPredicate<String, String> passwordVerifier;
    private final Semaphore bcryptLimiter;

    public AccountDAO(HikariCPManager hikariCPManager) {
        this(hikariCPManager, AccountDAO::verifyBcrypt, Math.max(2, Runtime.getRuntime().availableProcessors()));
    }

    AccountDAO(HikariCPManager hikariCPManager, BiPredicate<String, String> passwordVerifier, int maxConcurrentChecks) {
        this.hikariCPManager = hikariCPManager;
        this.passwordVerifier = passwordVerifier;
        this.bcryptLimiter = new Semaphore(Math.max(1, maxConcurrentChecks));
    }

    public AccountDTO findByUsernameAndPassword(String username, String password) {
        String accountId;
        String hashedPassword;
        String status;

        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement userStatement = connection.prepareStatement(
                     "SELECT `account_id`, `password`, `status` FROM accounts WHERE username = ?")) {
            userStatement.setString(1, username);
            try (ResultSet userResultSet = userStatement.executeQuery()) {
                if (!userResultSet.next()) {
                    return null;
                }
                accountId = userResultSet.getString("account_id");
                hashedPassword = userResultSet.getString("password");
                status = userResultSet.getString("status");
            }
        } catch (SQLException e) {
            log.error("Database error querying account for username={}", username, e);
            return null;
        }

        if (hashedPassword == null || !checkPasswordWithBackpressure(password, hashedPassword)) {
            return null;
        }

        AccountDTO accountDTO = new AccountDTO();
        accountDTO.setAccountId(accountId);
        accountDTO.setStatus(AccountStatus.valueOf(status));
        return accountDTO;
    }

    public boolean existsByAccountIdAndPassword(String accountId, String password) {
        String hashedPassword;

        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT password FROM accounts WHERE account_id = ?")) {
            statement.setString(1, accountId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (!resultSet.next()) {
                    return false;
                }
                hashedPassword = resultSet.getString("password");
            }
        } catch (SQLException e) {
            log.error("Database error checking password for accountId={}", accountId, e);
            return false;
        }

        return hashedPassword != null && checkPasswordWithBackpressure(password, hashedPassword);
    }

    private boolean checkPasswordWithBackpressure(String plainPassword, String hashedPassword) {
        boolean acquired = false;
        try {
            acquired = bcryptLimiter.tryAcquire(BCRYPT_ACQUIRE_TIMEOUT_MS, TimeUnit.MILLISECONDS);
            if (!acquired) {
                log.warn("Rejected password verification due to BCrypt concurrency limit");
                return false;
            }
            return passwordVerifier.test(plainPassword, hashedPassword);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        } finally {
            if (acquired) {
                bcryptLimiter.release();
            }
        }
    }

    private static boolean verifyBcrypt(String plainPassword, String hashedPassword) {
        try {
            return BCrypt.checkpw(plainPassword, hashedPassword);
        } catch (IllegalArgumentException e) {
            log.warn("Invalid BCrypt hash format encountered during password verification");
            return false;
        }
    }

    public void changePassword(String accountId, String newPass) {
        String hashedPassword = BCrypt.hashpw(newPass, BCrypt.gensalt());
        // language=SQL
        String sql = "UPDATE `accounts` SET `password` = ? WHERE account_id = ?";
        hikariCPManager.update(sql, hashedPassword, accountId);
    }
}
