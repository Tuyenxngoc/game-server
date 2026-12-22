package com.tuyenngoc.gameserver.dao;

import com.google.gson.Gson;
import com.tuyenngoc.gameserver.dto.json.SpecialItemChestJson;
import com.tuyenngoc.gameserver.entity.FabricateItem;
import com.tuyenngoc.gameserver.entity.SpecialItem;
import com.tuyenngoc.gameserver.entity.SpecialItemChest;
import com.tuyenngoc.gameserver.server.FabricateItemManager;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import com.tuyenngoc.gameserver.server.SpecialItemManager;
import com.tuyenngoc.gameserver.util.GsonUtil;
import lombok.extern.slf4j.Slf4j;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

@Slf4j
public class FabricateItemDAO {
    private final HikariCPManager hikariCPManager;

    public FabricateItemDAO(HikariCPManager hikariCPManager) {
        this.hikariCPManager = hikariCPManager;
    }

    public void loadAll() {
        try (Connection connection = hikariCPManager.getConnection();
             Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery("SELECT * FROM `fabricate_items`")) {
                Gson gson = GsonUtil.getInstance();
                FabricateItemManager.clear();
                Set<String> columns = extractColumnNames(resultSet.getMetaData());

                while (resultSet.next()) {
                    FabricateItem fabricateItem = new FabricateItem();
                    fabricateItem.setId(resultSet.getInt("fabricate_item_id"));
                    fabricateItem.setXuRequire(resultSet.getInt("xu_require"));
                    fabricateItem.setLuongRequire(resultSet.getInt("luong_require"));
                    fabricateItem.setRewardXu(resultSet.getInt("reward_xu"));
                    fabricateItem.setRewardLuong(resultSet.getInt("reward_luong"));
                    fabricateItem.setRewardCup(resultSet.getInt("reward_cup"));
                    fabricateItem.setRewardExp(resultSet.getInt("reward_exp"));
                    fabricateItem.setConfirmationMessage(resultSet.getString("confirmation_message"));
                    fabricateItem.setCompletionMessage(resultSet.getString("completion_message"));

                    if (columns.contains("is_active") && resultSet.getObject("is_active") != null) {
                        fabricateItem.setActive(resultSet.getBoolean("is_active"));
                    }
                    if (columns.contains("start_time")) {
                        Timestamp startTs = resultSet.getTimestamp("start_time");
                        if (startTs != null) {
                            fabricateItem.setStartTime(startTs.toLocalDateTime());
                        }
                    }
                    if (columns.contains("end_time")) {
                        Timestamp endTs = resultSet.getTimestamp("end_time");
                        if (endTs != null) {
                            fabricateItem.setEndTime(endTs.toLocalDateTime());
                        }
                    }
                    if (columns.contains("success_rate") && resultSet.getObject("success_rate") != null) {
                        int rate = resultSet.getInt("success_rate");
                        fabricateItem.setSuccessRate(Math.max(1, Math.min(100, rate)));
                    }
                    if (columns.contains("allow_batch") && resultSet.getObject("allow_batch") != null) {
                        fabricateItem.setAllowBatch(resultSet.getBoolean("allow_batch"));
                    }
                    if (columns.contains("daily_limit") && resultSet.getObject("daily_limit") != null) {
                        fabricateItem.setDailyLimit(Math.max(0, resultSet.getInt("daily_limit")));
                    }
                    if (columns.contains("global_limit") && resultSet.getObject("global_limit") != null) {
                        fabricateItem.setGlobalLimit(Math.max(0, resultSet.getInt("global_limit")));
                    }

                    String itemRequireJson = resultSet.getString("item_require");
                    SpecialItemChestJson[] itemRequires = (itemRequireJson == null || itemRequireJson.isBlank())
                            ? null
                            : gson.fromJson(itemRequireJson, SpecialItemChestJson[].class);
                    if (itemRequires == null || itemRequires.length == 0) {
                        log.warn("Skipping fabricate_item {} because item_require is empty", fabricateItem.getId());
                        continue;
                    }

                    boolean validRecipe = true;
                    Set<Byte> seenRequireIds = new HashSet<>();
                    for (SpecialItemChestJson specialItemChestJson : itemRequires) {
                        if (specialItemChestJson == null || specialItemChestJson.getQuantity() <= 0) {
                            validRecipe = false;
                            break;
                        }
                        SpecialItem specialItem = SpecialItemManager.getSpecialItemById(specialItemChestJson.getId());
                        if (specialItem == null || !seenRequireIds.add(specialItem.getId())) {
                            validRecipe = false;
                            break;
                        }
                        fabricateItem.getItemRequire().add(new SpecialItemChest(specialItemChestJson.getQuantity(), specialItem));
                    }
                    if (!validRecipe || fabricateItem.getItemRequire().isEmpty()) {
                        log.warn("Skipping fabricate_item {} due to invalid or duplicate item_require entries", fabricateItem.getId());
                        continue;
                    }

                    String rewardItemJson = resultSet.getString("reward_item");
                    if (rewardItemJson != null && !rewardItemJson.isBlank()) {
                        SpecialItemChestJson[] rewardItems = gson.fromJson(rewardItemJson, SpecialItemChestJson[].class);
                        if (rewardItems != null) {
                            for (SpecialItemChestJson specialItemChestJson : rewardItems) {
                                if (specialItemChestJson == null || specialItemChestJson.getQuantity() <= 0) {
                                    continue;
                                }
                                SpecialItem specialItem = SpecialItemManager.getSpecialItemById(specialItemChestJson.getId());
                                if (specialItem == null) {
                                    log.warn("Fabricate item {} references unknown reward item id {}", fabricateItem.getId(), specialItemChestJson.getId());
                                    continue;
                                }
                                fabricateItem.getRewardItem().add(new SpecialItemChest(specialItemChestJson.getQuantity(), specialItem));
                            }
                        }
                    }

                    FabricateItemManager.register(fabricateItem);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    private Set<String> extractColumnNames(ResultSetMetaData metaData) throws SQLException {
        int count = metaData.getColumnCount();
        Set<String> columns = new HashSet<>(count * 2);
        for (int i = 1; i <= count; i++) {
            columns.add(metaData.getColumnLabel(i).toLowerCase(Locale.ROOT));
        }
        return columns;
    }
}
