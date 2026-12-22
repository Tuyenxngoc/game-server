package com.tuyenngoc.gameserver.dao;

import com.tuyenngoc.gameserver.entity.DailyMission;
import com.tuyenngoc.gameserver.server.DailyMissionManager;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import lombok.extern.slf4j.Slf4j;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

@Slf4j
public class DailyMissionDAO {
    private final HikariCPManager hikariCPManager;

    public DailyMissionDAO(HikariCPManager hikariCPManager) {
        this.hikariCPManager = hikariCPManager;
    }

    public void loadAll() {
        try (Connection connection = hikariCPManager.getConnection();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery(
                     "SELECT * FROM `daily_missions` WHERE `is_active` = 1 ORDER BY `daily_mission_id`")) {
            DailyMissionManager.DAILY_MISSIONS.clear();

            while (rs.next()) {
                int rawId = rs.getInt("daily_mission_id");
                if (rawId < 1 || rawId > Byte.MAX_VALUE) {
                    log.warn("Skipping daily_mission_id={} outside valid byte range 1..127", rawId);
                    continue;
                }
                int requirement = rs.getInt("requirement");
                if (requirement <= 0) {
                    log.warn("Skipping daily_mission_id={} with non-positive requirement={}", rawId, requirement);
                    continue;
                }

                DailyMission mission = new DailyMission();
                mission.setId((byte) rawId);
                mission.setType(rs.getByte("mission_type"));
                mission.setName(rs.getString("mission_name"));
                mission.setRequirement(requirement);
                mission.setReward(rs.getString("reward_items"));
                mission.setRewardXu(rs.getInt("reward_xu"));
                mission.setRewardLuong(rs.getInt("reward_luong"));
                mission.setRewardXp(rs.getInt("reward_xp"));
                mission.setRewardCup(rs.getInt("reward_cup"));

                DailyMissionManager.addMission(mission);
            }
            log.info("Loaded {} active daily missions", DailyMissionManager.DAILY_MISSIONS.size());
        } catch (SQLException e) {
            log.error("Failed to load daily_missions (check DB migration): {}", e.getMessage());
        }
    }
}
