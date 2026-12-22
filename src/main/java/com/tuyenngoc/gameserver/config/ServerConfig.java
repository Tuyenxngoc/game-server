package com.tuyenngoc.gameserver.config;

import com.google.gson.Gson;
import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.util.GsonUtil;
import lombok.Getter;
import lombok.Setter;

import java.io.FileInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Properties;

@Getter
@Setter
public class ServerConfig {
    private final Properties configMap;
    private boolean debug;
    private short port;
    private byte equipVersion2;
    private byte iconVersion2;
    private byte levelCVersion2;
    private byte valuesVersion2;
    private byte playerVersion2;
    private int maxClients;
    private String messageLogin;
    private String[] message;
    private String addInfo;
    private String addInfoUrl;
    private String regTeamUrl;
    private String downloadTitle;
    private String downloadInfo;
    private String downloadUrl;
    private LocalDateTime tetStartTime;
    private LocalDateTime tetEndTime;
    private boolean isTet;
    private byte areasPerRoom;
    private int newbieRoomCount;
    private int intermediateRoomCount;
    private int vipRoomCount;
    private int arenaRoomCount;
    private int freedomRoomCount;
    private int clanRoomCount;
    private int autoSaveIntervalSeconds;
    private int dailyMissionCount;

    public ServerConfig() {
        configMap = new Properties();
        try (FileInputStream fis = new FileInputStream(GameConstants.CONFIG_BASE_URL + "/server.properties");
             InputStreamReader isr = new InputStreamReader(fis, StandardCharsets.UTF_8)
        ) {
            configMap.load(isr);
            initConfig();
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

    private void initConfig() {
        Gson gson = GsonUtil.getInstance();
        try {
            debug = Boolean.parseBoolean(configMap.getProperty("debug", "false"));
            port = Short.parseShort(configMap.getProperty("port", "8122"));

            equipVersion2 = Byte.parseByte(configMap.getProperty("equip_version_2", "1"));
            iconVersion2 = Byte.parseByte(configMap.getProperty("icon_version_2", "1"));
            levelCVersion2 = Byte.parseByte(configMap.getProperty("levelc_version_2", "1"));
            valuesVersion2 = Byte.parseByte(configMap.getProperty("values_version_2", "1"));
            playerVersion2 = Byte.parseByte(configMap.getProperty("player_version_2", "1"));

            maxClients = Integer.parseInt(configMap.getProperty("max_clients", "1000"));

            messageLogin = configMap.getProperty("message_login", "");
            message = gson.fromJson(configMap.getProperty("message", "[]"), String[].class);

            addInfo = configMap.getProperty("add_info", "");
            addInfoUrl = configMap.getProperty("add_info_url", "");
            regTeamUrl = configMap.getProperty("reg_team_url", "");
            downloadTitle = configMap.getProperty("download_title", "");
            downloadInfo = configMap.getProperty("download_info", "");
            downloadUrl = configMap.getProperty("download_url", "");

            tetStartTime = LocalDateTime.parse(configMap.getProperty("tet.start"), DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            tetEndTime = LocalDateTime.parse(configMap.getProperty("tet.end"), DateTimeFormatter.ISO_LOCAL_DATE_TIME);
            LocalDateTime now = LocalDateTime.now();
            isTet = !now.isBefore(tetStartTime) && !now.isAfter(tetEndTime);

            areasPerRoom = (byte) Math.max(1, Byte.parseByte(configMap.getProperty("room.areas_per_room", "10")));
            newbieRoomCount = Math.max(1, Integer.parseInt(configMap.getProperty("room.newbie.count", "2")));
            intermediateRoomCount = Math.max(1, Integer.parseInt(configMap.getProperty("room.intermediate.count", "1")));
            vipRoomCount = Math.max(1, Integer.parseInt(configMap.getProperty("room.vip.count", "1")));
            arenaRoomCount = Math.max(1, Integer.parseInt(configMap.getProperty("room.arena.count", "1")));
            freedomRoomCount = Math.max(1, Integer.parseInt(configMap.getProperty("room.freedom.count", "1")));
            clanRoomCount = Math.max(1, Integer.parseInt(configMap.getProperty("room.clan.count", "1")));
            autoSaveIntervalSeconds = Math.max(0, Integer.parseInt(configMap.getProperty("autosave.interval_seconds", "300")));
            dailyMissionCount = Math.max(0, Integer.parseInt(configMap.getProperty("daily_mission.count", "5")));
        } catch (Exception e) {
            e.printStackTrace();
            System.exit(1);
        }
    }

}