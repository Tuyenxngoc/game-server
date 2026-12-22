package com.tuyenngoc.gameserver.dao;

import com.tuyenngoc.gameserver.server.HikariCPManager;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;

public class UserGiftCodeDAO {
    private final HikariCPManager hikariCPManager;

    public UserGiftCodeDAO(HikariCPManager hikariCPManager) {
        this.hikariCPManager = hikariCPManager;
    }

    public boolean existsByGiftCodeIdAndUserId(long giftCodeId, int userId) {
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT 1 FROM user_gift_codes WHERE gift_code_id = ? AND user_id = ? LIMIT 1")) {
            statement.setLong(1, giftCodeId);
            statement.setInt(2, userId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return false;
    }

    public void create(Connection connection, long giftCodeId, int userId) throws SQLException {
        // language=SQL
        String sql = "INSERT INTO user_gift_codes (created_date, gift_code_id, user_id) VALUES (?, ?, ?)";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, LocalDateTime.now());
            statement.setLong(2, giftCodeId);
            statement.setInt(3, userId);
            statement.executeUpdate();
        }
    }
}
