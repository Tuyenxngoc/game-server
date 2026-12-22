package com.tuyenngoc.gameserver.service;

import com.tuyenngoc.gameserver.dao.UserCharacterDAO;
import com.tuyenngoc.gameserver.dao.UserDAO;
import com.tuyenngoc.gameserver.dto.UserCharacterDTO;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.server.HikariCPManager;
import lombok.extern.slf4j.Slf4j;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;

/**
 * Centralized persistence service for {@link User} and their owned {@link UserCharacterDTO} rows.
 * <p>
 * Supports both standalone transactions ({@link #saveUser(User)}, {@link #saveIfDirty(User)}) and
 * participating in an existing SQL transaction ({@link #saveUser(Connection, User)}) so economy
 * operations (clan contributions, character purchases, gift codes) commit atomically.
 */
@Slf4j
public class UserPersistenceService {
    private final HikariCPManager hikariCPManager;
    private final UserDAO userDAO;
    private final UserCharacterDAO userCharacterDAO;

    public UserPersistenceService(HikariCPManager hikariCPManager,
                                  UserDAO userDAO,
                                  UserCharacterDAO userCharacterDAO) {
        this.hikariCPManager = hikariCPManager;
        this.userDAO = userDAO;
        this.userCharacterDAO = userCharacterDAO;
    }

    public void saveUser(Connection connection, User user) throws SQLException {
        if (user == null || user.isBot()) {
            return;
        }
        synchronized (user) {
            userDAO.update(connection, user);

            List<UserCharacterDTO> userCharacterDTOs = buildCharacterDTOs(user);
            if (!userCharacterDTOs.isEmpty()) {
                userCharacterDAO.updateAll(connection, userCharacterDTOs);
            }
        }
    }

    public boolean saveUser(User user) {
        if (user == null || user.isBot()) {
            return false;
        }
        long versionBeforeSave = user.getMutationVersion();
        boolean success = hikariCPManager.transaction(connection -> saveUser(connection, user));
        if (success) {
            user.markSaved(versionBeforeSave);
        } else {
            log.error("Failed to save user data for userId={}", user.getUserId());
        }
        return success;
    }

    public boolean saveIfDirty(User user) {
        if (user == null || user.isBot() || !user.isLogged() || !user.isDirty()) {
            return false;
        }
        return saveUser(user);
    }

    private List<UserCharacterDTO> buildCharacterDTOs(User user) {
        List<UserCharacterDTO> result = new ArrayList<>();
        boolean[] owned = user.getOwnedCharacters();
        if (owned == null) {
            return result;
        }
        for (byte i = 0; i < owned.length; i++) {
            if (owned[i]) {
                UserCharacterDTO dto = new UserCharacterDTO();
                dto.setCharacterId(i);
                dto.setUserId(user.getUserId());
                dto.setLevel(user.getLevels()[i]);
                dto.setXp(user.getXps()[i]);
                dto.setPoints(user.getPoints()[i]);
                dto.setAdditionalPoints(user.getAddedPoints()[i]);
                dto.setData(user.getEquipData()[i]);
                result.add(dto);
            }
        }
        return result;
    }
}
