package com.tuyenngoc.gameserver.dao;

import com.google.gson.Gson;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.constant.GameString;
import com.tuyenngoc.gameserver.dto.UserLeaderboardDTO;
import com.tuyenngoc.gameserver.dto.json.EquipmentChestJson;
import com.tuyenngoc.gameserver.server.EquipmentManager;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import com.tuyenngoc.gameserver.server.UserXpManager;
import com.tuyenngoc.gameserver.util.GsonUtil;
import com.tuyenngoc.gameserver.util.Utils;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class RankingDAO {
    private final HikariCPManager hikariCPManager;

    public RankingDAO(HikariCPManager hikariCPManager) {
        this.hikariCPManager = hikariCPManager;
    }

    private List<UserLeaderboardDTO> getTopFromQuery(String query, boolean applyBonus) {
        List<UserLeaderboardDTO> top = new ArrayList<>();
        try (Connection connection = hikariCPManager.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery(query)) {
            byte index = 1;
            Gson gson = GsonUtil.getInstance();
            while (resultSet.next()) {
                UserLeaderboardDTO userLeaderboardDTO = new UserLeaderboardDTO();
                userLeaderboardDTO.setIndex(index);
                userLeaderboardDTO.setUserId(resultSet.getInt("user_id"));
                userLeaderboardDTO.setClanId(resultSet.getShort("clan_id"));
                userLeaderboardDTO.setActiveCharacter(resultSet.getByte("character_id"));

                int currentLevel = resultSet.getInt("level");
                int currentXp = resultSet.getInt("xp");

                userLeaderboardDTO.setLevel((byte) currentLevel);
                userLeaderboardDTO.setLevelPt(UserXpManager.calculateLevelPercent(currentXp, currentLevel));
                userLeaderboardDTO.setDetail(Utils.getStringNumber(resultSet.getInt("points")));

                if (applyBonus && index <= 3) {
                    userLeaderboardDTO.setUsername(GameString.createTopBonusMessage(resultSet.getString("username"), Utils.getStringNumber(GameConstants.TOP_BONUS[index - 1])));
                } else {
                    userLeaderboardDTO.setUsername(resultSet.getString("username"));
                }

                EquipmentChestJson[] equipmentData = gson.fromJson(resultSet.getString("equipment_chest"), EquipmentChestJson[].class);
                int[] data = gson.fromJson(resultSet.getString("data"), int[].class);
                userLeaderboardDTO.setData(EquipmentManager.getEquipmentIndexes(equipmentData, data, userLeaderboardDTO.getActiveCharacter()));

                top.add(userLeaderboardDTO);
                index++;
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return top;
    }

    public List<UserLeaderboardDTO> getTopCup() {
        // language=SQL
        String query = "SELECT " +
                "u.user_id, u.equipment_chest, u.cup as points, " +
                "uc.data, uc.character_id, uc.level, uc.xp, " +
                "cm.clan_id, " +
                "a.username " +
                "FROM users u " +
                "INNER JOIN accounts a ON u.account_id = a.account_id " +
                "INNER JOIN user_characters uc ON uc.user_character_id = u.active_user_character_id " +
                "LEFT JOIN clan_members cm ON u.user_id = cm.user_id " +
                "WHERE u.cup > 0 " +
                "ORDER BY u.cup DESC " +
                "LIMIT 100";
        return getTopFromQuery(query, true);
    }

    public List<UserLeaderboardDTO> getTopMasters() {
        // language=SQL
        String query = "SELECT " +
                "uc.data, uc.character_id, uc.level, uc.xp, uc.xp as points, " +
                "u.user_id, u.equipment_chest, " +
                "a.username, " +
                "cm.clan_id " +
                "FROM user_characters uc " +
                "INNER JOIN users u on uc.user_id = u.user_id " +
                "INNER JOIN accounts a ON u.account_id = a.account_id " +
                "LEFT JOIN clan_members cm on u.user_id = cm.user_id " +
                "WHERE uc.xp > 0 " +
                "ORDER BY uc.xp DESC " +
                "LIMIT 100";
        return getTopFromQuery(query, false);
    }

    public List<UserLeaderboardDTO> getTopRichestXu() {
        // language=SQL
        String query = "SELECT " +
                "u.user_id, u.equipment_chest, u.xu as points, " +
                "uc.data, uc.character_id, uc.level, uc.xp, " +
                "cm.clan_id, " +
                "a.username " +
                "FROM users u " +
                "INNER JOIN accounts a ON u.account_id = a.account_id " +
                "INNER JOIN user_characters uc ON uc.user_character_id = u.active_user_character_id " +
                "LEFT JOIN clan_members cm ON u.user_id = cm.user_id " +
                "WHERE u.xu > 0 " +
                "ORDER BY u.xu DESC " +
                "LIMIT 100";
        return getTopFromQuery(query, false);
    }

    public List<UserLeaderboardDTO> getTopRichestLuong() {
        // language=SQL
        String query = "SELECT " +
                "u.user_id, u.equipment_chest, u.luong as points, " +
                "uc.data, uc.character_id, uc.level, uc.xp, " +
                "cm.clan_id, " +
                "a.username " +
                "FROM users u " +
                "INNER JOIN accounts a ON u.account_id = a.account_id " +
                "INNER JOIN user_characters uc ON uc.user_character_id = u.active_user_character_id " +
                "LEFT JOIN clan_members cm ON u.user_id = cm.user_id " +
                "WHERE u.luong > 0 " +
                "ORDER BY u.luong DESC " +
                "LIMIT 100";
        return getTopFromQuery(query, false);
    }

    public List<UserLeaderboardDTO> getWeeklyTopCup() {
        // language=SQL
        String query = "SELECT " +
                "u.user_id, " +
                "u.equipment_chest, " +
                "SUM(t.amount) AS points, " +
                "uc.data, " +
                "uc.character_id, " +
                "uc.level, " +
                "uc.xp, " +
                "cm.clan_id, " +
                "a.username " +
                "FROM transactions t " +
                "INNER JOIN users u ON t.user_id = u.user_id " +
                "INNER JOIN accounts a ON u.account_id = a.account_id " +
                "INNER JOIN user_characters uc ON uc.user_character_id = u.active_user_character_id " +
                "LEFT JOIN clan_members cm ON u.user_id = cm.user_id " +
                "WHERE t.transaction_type = 'CUP' AND t.transaction_date >= DATE_SUB(CURDATE(), INTERVAL WEEKDAY(CURDATE()) DAY) " +
                "GROUP BY u.user_id, u.equipment_chest, uc.data, uc.character_id, uc.level, uc.xp, cm.clan_id, a.username " +
                "HAVING SUM(t.amount) > 0 " +
                "ORDER BY points DESC " +
                "LIMIT 100;";
        return getTopFromQuery(query, false);
    }

    public List<UserLeaderboardDTO> getWeeklyTopRichest() {
        // language=SQL
        String query = "SELECT " +
                "u.user_id, " +
                "u.equipment_chest, " +
                "SUM(t.amount) AS points, " +
                "uc.data, " +
                "uc.character_id, " +
                "uc.level, " +
                "uc.xp, " +
                "cm.clan_id, " +
                "a.username " +
                "FROM transactions t " +
                "INNER JOIN users u ON t.user_id = u.user_id " +
                "INNER JOIN accounts a ON u.account_id = a.account_id " +
                "INNER JOIN user_characters uc ON uc.user_character_id = u.active_user_character_id " +
                "LEFT JOIN clan_members cm ON u.user_id = cm.user_id " +
                "WHERE t.transaction_type = 'XU' AND t.transaction_date >= DATE_SUB(CURDATE(), INTERVAL WEEKDAY(CURDATE()) DAY) " +
                "GROUP BY u.user_id, u.equipment_chest, uc.data, uc.character_id, uc.level, uc.xp, cm.clan_id, a.username " +
                "HAVING SUM(t.amount) > 0 " +
                "ORDER BY points DESC " +
                "LIMIT 100;";
        return getTopFromQuery(query, false);
    }
}
