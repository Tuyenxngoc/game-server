package com.tuyenngoc.gameserver.dao;

import com.google.gson.Gson;
import com.tuyenngoc.gameserver.dto.json.SpecialItemChestJson;
import com.tuyenngoc.gameserver.entity.Formula;
import com.tuyenngoc.gameserver.entity.SpecialItem;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import com.tuyenngoc.gameserver.server.EquipmentManager;
import com.tuyenngoc.gameserver.server.FormulaManager;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import com.tuyenngoc.gameserver.util.GsonUtil;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

public class FormulaDAO {
    private final HikariCPManager hikariCPManager;

    public FormulaDAO(HikariCPManager hikariCPManager) {
        this.hikariCPManager = hikariCPManager;
    }

    public void loadAll() {
        try (Connection connection = hikariCPManager.getConnection();
             Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery("SELECT * FROM formula_details fd INNER JOIN formulas f on fd.formula_id = f.formula_id ORDER BY f.material_id, fd.character_id, f.level")) {
                Gson gson = GsonUtil.getInstance();
                FormulaManager.FORMULAS.clear();

                while (resultSet.next()) {
                    Formula formula = new Formula();
                    formula.setMaterial(SpecialItemManager.getSpecialItemById(resultSet.getByte("f.material_id")));
                    formula.setLevel(resultSet.getByte("f.level"));
                    formula.setLevelRequired(resultSet.getByte("f.level_required"));
                    formula.setEquipType(resultSet.getByte("f.equip_type"));
                    formula.setCharacterId(resultSet.getByte("fd.character_id"));
                    formula.setDetails(gson.fromJson(resultSet.getString("f.details"), String[].class));
                    formula.setAddPointsMax(gson.fromJson(resultSet.getString("f.add_points_max"), byte[].class));
                    formula.setAddPointsMin(gson.fromJson(resultSet.getString("f.add_points_min"), byte[].class));
                    formula.setAddPercentsMax(gson.fromJson(resultSet.getString("f.add_percents_max"), byte[].class));
                    formula.setAddPercentsMin(gson.fromJson(resultSet.getString("f.add_percents_min"), byte[].class));
                    formula.setRequiredEquip(EquipmentManager.getEquipment(resultSet.getShort("fd.required_equip_id")));
                    formula.setResultEquip(EquipmentManager.getEquipment(resultSet.getShort("fd.result_equip_id")));
                    SpecialItemChestJson[] json = gson.fromJson(resultSet.getString("fd.required_items"), SpecialItemChestJson[].class);
                    for (SpecialItemChestJson itemChestJson : json) {
                        SpecialItem specialItem = SpecialItemManager.getSpecialItemById(itemChestJson.getId());
                        if (specialItem != null) {
                            formula.getRequiredItems().add(new SpecialItemChest(itemChestJson.getQuantity(), specialItem));
                        }
                    }

                    FormulaManager.addFormula(formula);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
            System.exit(1);
        }
    }
}
