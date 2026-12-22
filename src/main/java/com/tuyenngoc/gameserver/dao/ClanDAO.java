package com.tuyenngoc.gameserver.dao;

import com.google.gson.Gson;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.dto.ClanDTO;
import com.tuyenngoc.gameserver.dto.ClanInfoDTO;
import com.tuyenngoc.gameserver.dto.ClanItemDTO;
import com.tuyenngoc.gameserver.dto.ClanMemDTO;
import com.tuyenngoc.gameserver.dto.json.ClanItemJson;
import com.tuyenngoc.gameserver.dto.json.EquipmentChestJson;
import com.tuyenngoc.gameserver.entity.ClanItemShop;
import com.tuyenngoc.gameserver.server.*;
import com.tuyenngoc.gameserver.util.GsonUtil;
import com.tuyenngoc.gameserver.util.Utils;

import java.sql.*;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

public class ClanDAO {
    private final HikariCPManager hikariCPManager;

    public ClanDAO(HikariCPManager hikariCPManager) {
        this.hikariCPManager = hikariCPManager;
    }

    public short getClanIcon(short clanId) {
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT icon FROM clans WHERE clan_id = ?")) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getShort("icon");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return 0;
    }

    public record ClanPurchaseSnapshot(int masterId, int level, int xu, int luong, ClanItemJson[] items) {
    }

    public Integer getMembersOfClan(short clanId) {
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT COUNT(*) AS member_count FROM clan_members cm WHERE cm.clan_id = ?")) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getInt("member_count");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    public int getXu(short clanId) {
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT xu FROM clans WHERE clan_id = ?")) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getInt("xu");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return 0;
    }

    public int getLuong(short clanId) {
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT luong FROM clans WHERE clan_id = ?")) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getInt("luong");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return 0;
    }

    public int getXp(Connection connection, short clanId) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("SELECT xp FROM clans WHERE clan_id = ?")) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                return resultSet.next() ? resultSet.getInt("xp") : 0;
            }
        }
    }

    public int getLevel(short clanId) {
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT level FROM clans WHERE clan_id = ?")) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return resultSet.getInt("level");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return 1;
    }

    public void updateXu(short clanId, int xu) {
        // language=SQL
        String sql = "UPDATE clans SET xu = xu + ? WHERE clan_id = ?";
        hikariCPManager.update(sql, xu, clanId);
    }

    public void updateXu(Connection connection, short clanId, int xu) throws SQLException {
        // language=SQL
        String sql = "UPDATE clans SET xu = xu + ? WHERE clan_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, xu);
            statement.setShort(2, clanId);
            statement.executeUpdate();
        }
    }

    public void updateLuong(short clanId, int luong) {
        // language=SQL
        String sql = "UPDATE clans SET luong = luong + ? WHERE clan_id = ?";
        hikariCPManager.update(sql, luong, clanId);
    }

    public void updateLuong(Connection connection, short clanId, int luong) throws SQLException {
        // language=SQL
        String sql = "UPDATE clans SET luong = luong + ? WHERE clan_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, luong);
            statement.setShort(2, clanId);
            statement.executeUpdate();
        }
    }

    public void gopClanContribute(String txtContribute, int userId, int xu, int luong) {
        // language=SQL
        String sql = "UPDATE `clan_members` SET " +
                "`contribute_count` = `contribute_count` + 1, " +
                "`contribute_time` = ?, " +
                "`contribute_text` = ?, " +
                "`xu` = `xu` + ?, " +
                "`luong` = `luong` + ? " +
                "WHERE `user_id` = ?";
        hikariCPManager.update(sql, LocalDateTime.now(), txtContribute, xu, luong, userId);
    }

    public void gopClanContribute(Connection connection, String txtContribute, int userId, int xu, int luong) throws SQLException {
        // language=SQL
        String sql = "UPDATE `clan_members` SET " +
                "`contribute_count` = `contribute_count` + 1, " +
                "`contribute_time` = ?, " +
                "`contribute_text` = ?, " +
                "`xu` = `xu` + ?, " +
                "`luong` = `luong` + ? " +
                "WHERE `user_id` = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, LocalDateTime.now());
            statement.setString(2, txtContribute);
            statement.setInt(3, xu);
            statement.setInt(4, luong);
            statement.setInt(5, userId);
            statement.executeUpdate();
        }
    }

    public void recordClanPurchaseLog(Connection connection, String txtContribute, int userId) throws SQLException {
        // language=SQL
        String sql = "UPDATE `clan_members` SET " +
                "`contribute_time` = ?, " +
                "`contribute_text` = ? " +
                "WHERE `user_id` = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setObject(1, LocalDateTime.now());
            statement.setString(2, txtContribute);
            statement.setInt(3, userId);
            statement.executeUpdate();
        }
    }

    public ClanPurchaseSnapshot getClanPurchaseSnapshotForUpdate(Connection connection, short clanId) throws SQLException {
        // language=SQL
        String sql = "SELECT master_id, level, xu, luong, item FROM clans WHERE clan_id = ? FOR UPDATE";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    ClanItemJson[] items = parseClanItems(resultSet.getString("item"));
                    return new ClanPurchaseSnapshot(
                            resultSet.getInt("master_id"),
                            resultSet.getInt("level"),
                            resultSet.getInt("xu"),
                            resultSet.getInt("luong"),
                            items
                    );
                }
            }
        }
        return null;
    }

    public int[] getClanMoney(short clanId) {
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT xu, luong FROM clans WHERE clan_id = ?")) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return new int[]{resultSet.getInt("xu"), resultSet.getInt("luong")};
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return new int[]{0, 0};
    }

    public void updateClanItems(Connection connection, short clanId, ClanItemJson[] items) throws SQLException {
        // language=SQL
        String sql = "UPDATE clans SET item = ? WHERE clan_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, GsonUtil.getInstance().toJson(items));
            statement.setShort(2, clanId);
            statement.executeUpdate();
        }
    }

    private ClanItemJson[] parseClanItems(String json) {
        if (json == null || json.isBlank()) {
            return new ClanItemJson[0];
        }
        ClanItemJson[] parsed = GsonUtil.getInstance().fromJson(json, ClanItemJson[].class);
        return parsed != null ? parsed : new ClanItemJson[0];
    }

    public ClanInfoDTO getClanInfo(short clanId) {
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT " +
                             "c.clan_id, c.name, c.member_max, c.xu, c.luong, c.xp, c.level, c.description, c.created_date, c.item, " +
                             "a.username, " +
                             "(SELECT COUNT(*) FROM clan_members cm WHERE cm.clan_id = c.clan_id) AS member_count, " +
                             "COALESCE((SELECT SUM(um.cup) FROM clan_members cm INNER JOIN users um ON cm.user_id = um.user_id WHERE cm.clan_id = c.clan_id), 0) AS total_cup " +
                             "FROM clans c " +
                             "INNER JOIN users u ON c.master_id = u.user_id " +
                             "INNER JOIN accounts a ON u.account_id = a.account_id " +
                             "WHERE c.clan_id = ?")
        ) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    ClanInfoDTO clanInfoDTO = new ClanInfoDTO();
                    clanInfoDTO.setClanId(resultSet.getShort("clan_id"));
                    clanInfoDTO.setName(resultSet.getString("name"));
                    clanInfoDTO.setMemberCount(resultSet.getByte("member_count"));
                    clanInfoDTO.setMaxMemberCount(resultSet.getByte("member_max"));
                    clanInfoDTO.setMasterName(resultSet.getString("username"));
                    clanInfoDTO.setXu(resultSet.getInt("xu"));
                    clanInfoDTO.setLuong(resultSet.getInt("luong"));
                    clanInfoDTO.setCup((int) Math.max(0L, Math.min(Integer.MAX_VALUE, resultSet.getLong("total_cup"))));

                    int xp = resultSet.getInt("xp");
                    int level = resultSet.getInt("level");

                    clanInfoDTO.setExp(xp);
                    clanInfoDTO.setLevel((byte) level);
                    clanInfoDTO.setXpUpLevel(ClanXpManager.getNextLevelRequiredXp(level));
                    clanInfoDTO.setLevelPercentage(ClanXpManager.calculateLevelPercent(xp, level));

                    clanInfoDTO.setDescription(resultSet.getString("description"));

                    Timestamp createdDate = resultSet.getTimestamp("created_date");
                    String formattedDate = Utils.formatLocalDateTime(createdDate.toLocalDateTime());
                    clanInfoDTO.setCreatedDate(formattedDate);

                    ClanItemJson[] clanItemJsonArray = parseClanItems(resultSet.getString("item"));
                    LocalDateTime currentDate = LocalDateTime.now();

                    List<ClanItemDTO> filteredItems = Arrays.stream(clanItemJsonArray)
                            .filter(item -> item != null && item.getTime() != null && !item.getTime().isBefore(currentDate))
                            .map(item -> {
                                ClanItemShop clanItemShop = ClanItemManager.getItemClanById(item.getId());
                                if (clanItemShop != null) {
                                    ClanItemDTO newClanItemDTO = new ClanItemDTO();
                                    newClanItemDTO.setName(clanItemShop.getName());
                                    newClanItemDTO.setTime((int) Duration.between(currentDate, item.getTime()).getSeconds());
                                    return newClanItemDTO;
                                }
                                return null;
                            })
                            .filter(Objects::nonNull)
                            .collect(Collectors.toList());

                    clanInfoDTO.setItems(filteredItems);

                    return clanInfoDTO;
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return null;
    }

    public List<ClanMemDTO> getClanMember(short clanId, byte page) {
        List<ClanMemDTO> entries = new ArrayList<>();
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT " +
                             "c.rights, c.clan_point, c.contribute_count, c.contribute_text, c.contribute_time, c.xu, c.luong, " +
                             "u.user_id, u.is_online, u.cup, u.equipment_chest, " +
                             "uc.character_id, uc.level, uc.xp, uc.data, " +
                             "a.username " +
                             "FROM clan_members c " +
                             "INNER JOIN users u on c.user_id = u.user_id " +
                             "INNER JOIN user_characters uc on u.active_user_character_id = uc.user_character_id " +
                             "INNER JOIN accounts a on u.account_id = a.account_id " +
                             "WHERE c.clan_id = ? " +
                             "ORDER BY c.rights DESC " +
                             "LIMIT 10 OFFSET ?")) {
            statement.setShort(1, clanId);
            statement.setInt(2, page * 10);

            try (ResultSet resultSet = statement.executeQuery()) {
                byte index = 0;
                Gson gson = GsonUtil.getInstance();
                while (resultSet.next()) {
                    ClanMemDTO clanMemDTO = new ClanMemDTO();
                    clanMemDTO.setUserId(resultSet.getInt("user_id"));

                    byte rights = resultSet.getByte("rights");
                    int globalIndex = (page * 10) + index;
                    switch (rights) {
                        case 2 -> clanMemDTO.setUsername(resultSet.getString("username") + " (Đội trưởng)");
                        case 1 ->
                                clanMemDTO.setUsername(resultSet.getString("username") + " (Đội phó %d)".formatted(Math.max(1, globalIndex)));
                        default -> clanMemDTO.setUsername(resultSet.getString("username"));
                    }
                    clanMemDTO.setPoint(resultSet.getInt("clan_point"));
                    clanMemDTO.setActiveCharacter(resultSet.getByte("character_id"));
                    clanMemDTO.setOnline(resultSet.getByte("is_online"));

                    int currentLevel = resultSet.getInt("level");
                    int currentXp = resultSet.getInt("xp");

                    clanMemDTO.setLevel((byte) currentLevel);
                    clanMemDTO.setLevelPt(UserXpManager.calculateLevelPercent(currentXp, currentLevel));

                    clanMemDTO.setIndex((byte) ((page * 10) + index));
                    clanMemDTO.setCup(resultSet.getInt("cup"));

                    int[] data = gson.fromJson(resultSet.getString("data"), int[].class);
                    EquipmentChestJson[] equipmentChests = gson.fromJson(resultSet.getString("equipment_chest"), EquipmentChestJson[].class);
                    clanMemDTO.setDataEquip(EquipmentManager.getEquipmentIndexes(equipmentChests, data, clanMemDTO.getActiveCharacter()));

                    short contributeCount = resultSet.getShort("contribute_count");
                    Timestamp contributeTimestamp = resultSet.getTimestamp("contribute_time");
                    String contributionText = resultSet.getString("contribute_text");
                    if (contributeTimestamp != null && !Utils.isNullOrEmpty(contributionText)) {
                        LocalDateTime currentTime = LocalDateTime.now();
                        LocalDateTime contributionTime = contributeTimestamp.toLocalDateTime();
                        String formattedTime = Utils.getStringTimeBySecond(Duration.between(contributionTime, currentTime).getSeconds());
                        clanMemDTO.setContributeText(String.format("%s %s trước", contributionText, formattedTime));
                    } else {
                        clanMemDTO.setContributeText("Chưa đóng góp");
                    }

                    if (contributeCount > 0) {
                        int xuContribution = resultSet.getInt("xu");
                        int luongContribution = resultSet.getInt("luong");
                        clanMemDTO.setContributeCount("%d lần: %s xu và %s lượng".formatted(contributeCount, Utils.getStringNumber(xuContribution), Utils.getStringNumber(luongContribution)));
                    } else {
                        clanMemDTO.setContributeCount("");
                    }

                    entries.add(clanMemDTO);
                    index++;
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return entries;
    }

    public ClanItemJson[] getClanItems(short clanId) {
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement("SELECT item FROM clans WHERE clan_id = ?")) {
            statement.setShort(1, clanId);
            try (ResultSet resultSet = statement.executeQuery()) {
                if (resultSet.next()) {
                    return parseClanItems(resultSet.getString("item"));
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        return new ClanItemJson[0];
    }

    public void updateClanItems(short clanId, ClanItemJson[] items) {
        // language=SQL
        String sql = "UPDATE clans SET item = ? WHERE clan_id = ?";
        hikariCPManager.update(sql, GsonUtil.getInstance().toJson(items), clanId);
    }

    public short getCountClan() {
        try (Connection connection = hikariCPManager.getConnection();
             Statement statement = connection.createStatement()) {
            try (ResultSet resultSet = statement.executeQuery("SELECT COUNT(*) as `count` FROM clans")) {
                if (resultSet.next()) {
                    return resultSet.getShort("count");
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return 0;
    }

    public List<ClanDTO> getTopTeams(byte page) {
        List<ClanDTO> top = new ArrayList<>(10);
        try (Connection connection = hikariCPManager.getConnection();
             PreparedStatement statement = connection.prepareStatement(
                     "SELECT " +
                             "c.clan_id, c.name, c.member_max, c.xu, c.luong, c.xp, c.level, c.description, " +
                             "a.username, " +
                             "(SELECT COUNT(*) FROM clan_members cm WHERE cm.clan_id = c.clan_id) AS member_count, " +
                             "COALESCE((SELECT SUM(um.cup) FROM clan_members cm INNER JOIN users um ON cm.user_id = um.user_id WHERE cm.clan_id = c.clan_id), 0) AS total_cup " +
                             "FROM clans c " +
                             "INNER JOIN users u ON c.master_id = u.user_id " +
                             "INNER JOIN accounts a ON u.account_id = a.account_id " +
                             "ORDER BY c.xp DESC " +
                             "LIMIT 10 OFFSET ?")
        ) {
            statement.setInt(1, page * 10);

            try (ResultSet resultSet = statement.executeQuery()) {
                while (resultSet.next()) {
                    ClanDTO clanInfo = new ClanDTO();
                    clanInfo.setClanId(resultSet.getShort("clan_id"));
                    clanInfo.setName(resultSet.getString("name"));
                    clanInfo.setMemberCount(resultSet.getByte("member_count"));
                    clanInfo.setMaxMemberCount(resultSet.getByte("member_max"));
                    clanInfo.setMasterName(resultSet.getString("username"));
                    clanInfo.setXu(resultSet.getInt("xu"));
                    clanInfo.setLuong(resultSet.getInt("luong"));
                    clanInfo.setCup((int) Math.max(0L, Math.min(Integer.MAX_VALUE, resultSet.getLong("total_cup"))));

                    int xp = resultSet.getInt("xp");
                    int level = resultSet.getInt("level");

                    clanInfo.setLevel((byte) level);
                    clanInfo.setLevelPercentage(ClanXpManager.calculateLevelPercent(xp, level));
                    clanInfo.setDescription(resultSet.getString("description"));

                    top.add(clanInfo);
                }
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }
        return top;
    }

    /**
     * Adds XP earned by a member to both the clan total and the member's clan points.
     * Both values are capped at {@link GameConstants#MAX_XP}. No-op if the user is no longer a member.
     */
    public void addMemberXp(Connection connection, short clanId, int userId, int xpGain) throws SQLException {
        // JOIN clan_members để không cộng XP cho clan nếu user đã bị kick (ngoài web)
        // trong lúc XP còn nằm chờ trong buffer của ClanService.
        // language=SQL
        String sql = "UPDATE clans c " +
                "JOIN clan_members cm ON c.clan_id = cm.clan_id " +
                "SET c.xp = LEAST(c.xp + ?, ?), cm.clan_point = LEAST(cm.clan_point + ?, ?) " +
                "WHERE c.clan_id = ? AND cm.user_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, xpGain);
            statement.setInt(2, GameConstants.MAX_XP);
            statement.setInt(3, xpGain);
            statement.setInt(4, GameConstants.MAX_XP);
            statement.setShort(5, clanId);
            statement.setInt(6, userId);
            statement.executeUpdate();
        }
    }

    public void updateLevel(Connection connection, short clanId, int level) throws SQLException {
        // language=SQL
        String sql = "UPDATE clans SET level = ? WHERE clan_id = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setInt(1, level);
            statement.setShort(2, clanId);
            statement.executeUpdate();
        }
    }
}
