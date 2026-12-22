package com.tuyenngoc.gameserver.dao;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.tuyenngoc.gameserver.dto.UserMailDTO;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import lombok.extern.slf4j.Slf4j;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

@Slf4j
public class UserMailDAO {
    public static final String REWARD_TYPE_XU = "XU";
    public static final String REWARD_TYPE_LUONG = "LUONG";
    public static final String REWARD_TYPE_XP = "XP";
    public static final String SOURCE_TOP_CUP = "TOP_CUP";

    private final HikariCPManager hikariCPManager;

    public UserMailDAO(HikariCPManager hikariCPManager) {
        this.hikariCPManager = hikariCPManager;
    }

    /**
     * Inserts a reward mail if no mail already exists for the same (user_id, source, source_id).
     * Guarantees idempotency across restarts or duplicate scheduler invocations.
     */
    public boolean insertRewardMailIfAbsent(int userId,
                                            String title,
                                            String content,
                                            String rewardType,
                                            String rewardValueJson,
                                            String source,
                                            long sourceId) {
        // language=SQL
        String sql = "INSERT INTO user_mails " +
                "(user_id, title, content, reward_type, reward_value, source, source_id, claimed, created_date, last_modified_date) " +
                "SELECT ?, ?, ?, ?, CAST(? AS JSON), ?, ?, b'0', NOW(6), NOW(6) " +
                "FROM DUAL " +
                "WHERE NOT EXISTS (" +
                "    SELECT 1 FROM user_mails WHERE user_id = ? AND source = ? AND source_id = ?" +
                ")";
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            statement.setString(2, title);
            statement.setString(3, content);
            statement.setString(4, rewardType);
            statement.setString(5, rewardValueJson);
            statement.setString(6, source);
            statement.setLong(7, sourceId);
            statement.setInt(8, userId);
            statement.setString(9, source);
            statement.setLong(10, sourceId);
            return statement.executeUpdate() > 0;
        } catch (SQLException e) {
            log.error("Failed to insert reward mail for userId={}, source={}, sourceId={}: {}",
                    userId, source, sourceId, e.getMessage(), e);
            return false;
        }
    }

    public List<UserMailDTO> findUnclaimedByUserId(int userId) {
        List<UserMailDTO> mails = new ArrayList<>();
        // language=SQL
        String sql = "SELECT user_mail_id, user_id, title, content, reward_type, reward_value, source, source_id " +
                "FROM user_mails " +
                "WHERE user_id = ? AND claimed = b'0' " +
                "ORDER BY user_mail_id ASC";
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, userId);
            try (ResultSet rs = statement.executeQuery()) {
                while (rs.next()) {
                    UserMailDTO dto = new UserMailDTO();
                    dto.setUserMailId(rs.getLong("user_mail_id"));
                    dto.setUserId(rs.getInt("user_id"));
                    dto.setTitle(rs.getString("title"));
                    dto.setContent(rs.getString("content"));
                    dto.setRewardType(rs.getString("reward_type"));
                    dto.setRewardValue(rs.getString("reward_value"));
                    dto.setSource(rs.getString("source"));
                    long sourceId = rs.getLong("source_id");
                    dto.setSourceId(rs.wasNull() ? null : sourceId);
                    mails.add(dto);
                }
            }
        } catch (SQLException e) {
            log.error("Failed to fetch unclaimed mails for userId={}: {}", userId, e.getMessage(), e);
        }
        return mails;
    }

    public boolean markClaimed(Connection connection, long userMailId) throws SQLException {
        // language=SQL
        String sql = "UPDATE user_mails " +
                "SET claimed = b'1', claimed_at = NOW(6), last_modified_date = NOW(6) " +
                "WHERE user_mail_id = ? AND claimed = b'0'";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setLong(1, userMailId);
            return statement.executeUpdate() == 1;
        }
    }

    public boolean markClaimed(long userMailId) {
        try (Connection connection = hikariCPManager.getConnection()) {
            return markClaimed(connection, userMailId);
        } catch (SQLException e) {
            log.error("Failed to mark mail claimed userMailId={}: {}", userMailId, e.getMessage(), e);
            return false;
        }
    }

    /**
     * Parses a numeric reward amount from JSON reward_value.
     * Supports {"amount": 30000}, {"xu": 30000}, {"luong": 100}, {"xp": 1000000}, {"value": 30000}, or a bare JSON number 30000.
     *
     * @return the amount, or 0 if it is missing, malformed, fractional or outside the int range
     */
    public static int parseRewardAmount(String rewardValueJson) {
        if (rewardValueJson == null || rewardValueJson.isBlank()) {
            return 0;
        }
        try {
            JsonElement element = JsonParser.parseString(rewardValueJson);
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
                return element.getAsBigDecimal().intValueExact();
            }
            if (element.isJsonObject()) {
                JsonObject obj = element.getAsJsonObject();
                for (String key : new String[]{"amount", "xu", "luong", "xp", "value"}) {
                    JsonElement val = obj.get(key);
                    if (val != null && val.isJsonPrimitive() && val.getAsJsonPrimitive().isNumber()) {
                        return val.getAsBigDecimal().intValueExact();
                    }
                }
            }
        } catch (Exception e) {
            log.warn("Invalid reward_value JSON '{}': {}", rewardValueJson, e.getMessage());
        }
        return 0;
    }
}
