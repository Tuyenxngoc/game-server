package com.tuyenngoc.gameserver.dao;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.entity.ArmyMap;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import com.tuyenngoc.gameserver.server.MapManager;
import com.tuyenngoc.gameserver.util.Utils;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class MapDAO {
    private final HikariCPManager hikariCPManager;

    public MapDAO(HikariCPManager hikariCPManager) {
        this.hikariCPManager = hikariCPManager;
    }

    public void loadAll() {
        try (Connection connection = hikariCPManager.getConnection();
             Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery("SELECT * FROM `maps`")) {
                MapManager.ARMY_MAPS.clear();

                while (resultSet.next()) {
                    ArmyMap armyMap = new ArmyMap();
                    armyMap.setId(resultSet.getByte("map_id"));
                    armyMap.setName(resultSet.getString("name"));
                    armyMap.setFileName(resultSet.getString("file"));
                    byte[] dataMap = Utils.getFile(GameConstants.MAP_PATH + "/" + armyMap.getFileName());
                    if (dataMap == null) {
                        System.exit(1);
                    }
                    armyMap.setData(dataMap);
                    armyMap.setBg(resultSet.getShort("background"));
                    armyMap.setMapAddY(resultSet.getShort("map_add_y"));
                    armyMap.setBullEffShower(resultSet.getShort("bullet_effect_shower"));
                    armyMap.setInWaterAddY(resultSet.getShort("in_water_add_y"));
                    armyMap.setCl2AddY(resultSet.getShort("cl2_add_y"));

                    MapManager.addMap(armyMap);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
            System.exit(1);
        }
    }
}
