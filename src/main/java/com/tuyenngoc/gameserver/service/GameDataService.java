package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.constant.GameConstants;
import com.tuyenngoc.gameserver.dao.*;
import com.tuyenngoc.gameserver.entity.ArmyMap;
import com.tuyenngoc.gameserver.entity.Caption;
import com.tuyenngoc.gameserver.entity.Character;
import com.tuyenngoc.gameserver.entity.Equipment;
import com.tuyenngoc.gameserver.server.CaptionManager;
import com.tuyenngoc.gameserver.server.CharacterManager;
import com.tuyenngoc.gameserver.server.EquipmentManager;
import com.tuyenngoc.gameserver.server.MapManager;
import com.tuyenngoc.gameserver.server.RoomManager;
import com.tuyenngoc.gameserver.util.TeamImageOutput;
import com.tuyenngoc.gameserver.util.Utils;
import lombok.extern.slf4j.Slf4j;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

@Slf4j
public class GameDataService {
    private final MapDAO mapDAO;
    private final CharacterDAO characterDAO;
    private final EquipmentDAO equipmentDAO;
    private final SpecialItemDAO specialItemDAO;
    private final FormulaDAO formulaDAO;
    private final MissionDAO missionDAO;
    private final DailyMissionDAO dailyMissionDAO;
    private final FabricateItemDAO fabricateItemDAO;

    public GameDataService(MapDAO mapDAO, CharacterDAO characterDAO, EquipmentDAO equipmentDAO, SpecialItemDAO specialItemDAO, FormulaDAO formulaDAO, MissionDAO missionDAO, DailyMissionDAO dailyMissionDAO, FabricateItemDAO fabricateItemDAO) {
        this.mapDAO = mapDAO;
        this.characterDAO = characterDAO;
        this.equipmentDAO = equipmentDAO;
        this.specialItemDAO = specialItemDAO;
        this.formulaDAO = formulaDAO;
        this.missionDAO = missionDAO;
        this.dailyMissionDAO = dailyMissionDAO;
        this.fabricateItemDAO = fabricateItemDAO;
    }

    public void setCacheMaps() {
        List<ArmyMap> orderedMaps = getOrderedMapsForCache();

        try (ByteArrayOutputStream bas = new ByteArrayOutputStream();
             DataOutputStream ds = new DataOutputStream(bas)) {
            ds.writeByte(orderedMaps.size());

            for (ArmyMap armyMap : orderedMaps) {
                ds.writeByte(armyMap.getId());
                ds.writeShort(armyMap.getData().length);
                ds.write(armyMap.getData());
                ds.writeShort(armyMap.getBg());
                ds.writeShort(armyMap.getMapAddY());
                ds.writeShort(armyMap.getBullEffShower());
                ds.writeShort(armyMap.getInWaterAddY());
                ds.writeShort(armyMap.getCl2AddY());
                ds.writeUTF(armyMap.getName());
                ds.writeUTF(armyMap.getFileName());
            }

            byte[] ab = bas.toByteArray();
            Utils.saveFile(GameConstants.MAP_CACHE_NAME, ab);
        } catch (IOException e) {
            log.error(e.getMessage());
        }
    }

    /**
     * Sắp xếp toàn bộ map PvP đứng trước nhóm map Boss (mỗi nhóm tăng dần theo mapId)
     * để danh sách tên map {@code MM.mapName[curMapIndex + length]} trên client khớp đúng thứ tự icon.
     */
    public static List<ArmyMap> getOrderedMapsForCache() {
        Set<Byte> bossIds = new HashSet<>();
        for (byte id : RoomManager.BOSS_ROOM_MAP_ID) {
            bossIds.add(id);
        }
        List<ArmyMap> ordered = new ArrayList<>(MapManager.ARMY_MAPS.values());
        ordered.sort(Comparator
                .comparingInt((ArmyMap m) -> bossIds.contains(m.getId()) ? 1 : 0)
                .thenComparingInt(ArmyMap::getId));
        return ordered;
    }

    public void setCacheEquipments() {
        try (ByteArrayOutputStream bas = new ByteArrayOutputStream();
             DataOutputStream ds = new DataOutputStream(bas)) {
            ds.writeByte(CharacterManager.CHARACTERS.size());

            for (Character character : CharacterManager.CHARACTERS) {
                Map<Byte, List<Short>> equipmentByCharacter = new TreeMap<>(EquipmentManager.getEquipmentByCharacterId(character.getId()));

                ds.writeByte(character.getId());
                ds.writeShort(character.getDamage());
                ds.writeByte(equipmentByCharacter.size());

                for (Map.Entry<Byte, List<Short>> entry : equipmentByCharacter.entrySet()) {
                    Byte equipType = entry.getKey();
                    List<Short> equipmentIds = entry.getValue();

                    ds.writeByte(equipType);
                    ds.writeByte(equipmentIds.size());

                    for (Short equipmentId : equipmentIds) {
                        Equipment equipment = EquipmentManager.getEquipment(equipmentId);

                        ds.writeShort(equipment.getEquipIndex());
                        if (equipType == 0) {
                            ds.writeByte(equipment.getBulletId());
                        }
                        ds.writeShort(equipment.getIconIndex());
                        ds.writeByte(equipment.getLevelRequirement());

                        for (int j = 0; j < 6; j++) {
                            ds.writeShort(equipment.getBigImageCutX()[j]);
                            ds.writeShort(equipment.getBigImageCutY()[j]);
                            ds.writeByte(equipment.getBigImageSizeX()[j]);
                            ds.writeByte(equipment.getBigImageSizeY()[j]);
                            ds.writeByte(equipment.getBigImageAlignX()[j]);
                            ds.writeByte(equipment.getBigImageAlignY()[j]);
                        }

                        for (int j = 0; j < 5; j++) {
                            ds.writeByte(equipment.getAddPoints()[j]);
                            ds.writeByte(equipment.getAddPercents()[j]);
                        }
                    }
                }
            }

            byte[] bytes = Utils.getFile(GameConstants.ITEM_SPECIAL_PATH);
            if (bytes == null) {
                System.exit(1);
            }
            ds.writeShort(bytes.length);
            ds.write(bytes);
            for (int i = 0; i < CharacterManager.CHARACTERS.size(); i++) {
                bytes = Utils.getFile(String.format(GameConstants.BULLET_IMAGE_PATH, i));
                if (bytes == null) {
                    System.exit(1);
                }
                ds.writeShort(bytes.length);
                ds.write(bytes);
            }

            byte[] data = bas.toByteArray();
            Utils.saveFile(GameConstants.EQUIP_CACHE_NAME, data);
        } catch (IOException e) {
            log.error(e.getMessage());
        }
    }

    public void setCacheCaptionLevels() {
        try (ByteArrayOutputStream bas = new ByteArrayOutputStream();
             DataOutputStream ds = new DataOutputStream(bas)) {
            int size = CaptionManager.CAPTIONS.size();
            ds.writeByte(size);
            for (int i = size - 1; i >= 0; i--) {
                Caption caption = CaptionManager.CAPTIONS.get(i);
                ds.writeUTF(caption.getCaption());
                ds.writeByte(caption.getLevel());
            }
            byte[] data = bas.toByteArray();
            Utils.saveFile(GameConstants.LEVEL_CACHE_NAME, data);
        } catch (IOException e) {
            log.error(e.getMessage());
        }
    }

    public void setCachePlayerImages() {
        try {
            TeamImageOutput tio = new TeamImageOutput();
            File playerDir = new File(GameConstants.PLAYER_PATH);
            if (!playerDir.exists()) {
                throw new IOException("Folder player not found!");
            }
            File[] playerFiles = playerDir.listFiles();
            if (playerFiles == null) {
                System.exit(1);
            }
            for (File f : playerFiles) {
                tio.addFile(f.getName(), f.getPath());
            }
            byte[] data = tio.output();
            Utils.saveFile(GameConstants.PLAYER_CACHE_NAME, data);
        } catch (IOException e) {
            log.error(e.getMessage());
        }
    }

    public void setCacheMapIcons() {
        try {
            TeamImageOutput tio = new TeamImageOutput();
            File mapDir = new File(GameConstants.MAP_LOGO_PATH);
            if (!mapDir.exists()) {
                throw new IOException("Folder map icon not found!");
            }
            File[] mapFiles = mapDir.listFiles();
            if (mapFiles == null) {
                System.exit(1);
            }
            for (File f : mapFiles) {
                tio.addFile(f.getName(), f.getPath());
            }
            byte[] data = tio.output();
            Utils.saveFile(GameConstants.ICON_CACHE_NAME, data);
        } catch (IOException e) {
            log.error(e.getMessage());
        }
    }

    public void loadServerData() {
        mapDAO.loadAll();
        MapManager.preloadBricks();
        characterDAO.loadAll();
        equipmentDAO.loadAll();
        specialItemDAO.loadAll();
        formulaDAO.loadAll();
        missionDAO.loadAll();
        dailyMissionDAO.loadAll();
        fabricateItemDAO.loadAll();
    }

    public void setCache() {
        setCacheMaps();
        setCacheEquipments();
        setCacheCaptionLevels();
        setCachePlayerImages();
        setCacheMapIcons();
    }
}
