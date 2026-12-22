package com.teamobi.mobiarmy2.network.handler;

import com.teamobi.mobiarmy2.app.ApplicationContext;
import com.teamobi.mobiarmy2.config.ServerConfig;
import com.teamobi.mobiarmy2.constant.AccountStatus;
import com.teamobi.mobiarmy2.constant.Cmd;
import com.teamobi.mobiarmy2.dao.AccountDAO;
import com.teamobi.mobiarmy2.dao.UserCharacterDAO;
import com.teamobi.mobiarmy2.dao.UserDAO;
import com.teamobi.mobiarmy2.dto.AccountDTO;
import com.teamobi.mobiarmy2.dto.UserCharacterDTO;
import com.teamobi.mobiarmy2.dto.UserDTO;
import com.teamobi.mobiarmy2.entity.Character;
import com.teamobi.mobiarmy2.network.Message;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.network.Session;
import com.teamobi.mobiarmy2.server.CharacterManager;
import com.teamobi.mobiarmy2.server.ServerManager;
import com.teamobi.mobiarmy2.service.LoginRateLimiterService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AuthLoginStaleDataTest {
    private static final int USER_ID = 42;

    private final List<Character> originalCharacters = new ArrayList<>(CharacterManager.CHARACTERS);
    private final List<Byte> sentCommands = new ArrayList<>();

    /** Current state of the user's row; {@code null} simulates a failed read. */
    private Integer xuInDatabase = 5_000;
    private Runnable beforeClaim = () -> {
    };

    @BeforeEach
    void setUp() {
        CharacterManager.CHARACTERS.clear();
        CharacterManager.CHARACTERS.add(new Character());
        ApplicationContext.getInstance().registerBean(MessageSender.class, new MessageSender(null) {
            @Override
            public void sendTo(Session session, Message ms) {
                sentCommands.add(ms.getCommand());
            }
        });
    }

    @AfterEach
    void tearDown() {
        CharacterManager.CHARACTERS.clear();
        CharacterManager.CHARACTERS.addAll(originalCharacters);
    }

    @Test
    void loginUsesDataSavedByPreviousSessionJustBeforeOwnershipWasClaimed() {
        // Phiên cũ nhận quà, lưu DB và nhả userId đúng lúc phiên mới đang đăng nhập
        beforeClaim = () -> xuInDatabase = 35_000;
        Session session = new Session(2L, null, null, 8);

        assertThrows(LoginDataLoaded.class, () -> handler(serverManager()).handleLogin(session, loginMessage()));

        assertEquals(35_000, session.getUser().getXu());
    }

    @Test
    void loginFailsAndReleasesOwnershipWhenReloadFails() throws IOException {
        beforeClaim = () -> xuInDatabase = null;
        ServerManager serverManager = serverManager();
        Session session = new Session(2L, null, null, 8);

        handler(serverManager).handleLogin(session, loginMessage());

        assertEquals(List.of(Cmd.LOGIN_FAIL), sentCommands);
        assertFalse(session.isUserLoggedIn());
        assertEquals(0, serverManager.getUserCount());
    }

    private ServerManager serverManager() {
        return new ServerManager(null, null, null, null, null) {
            @Override
            public Long tryClaimUser(int userId, long sessionId) {
                beforeClaim.run();
                return super.tryClaimUser(userId, sessionId);
            }
        };
    }

    private AuthMessageHandler handler(ServerManager serverManager) {
        AccountDAO accountDAO = new AccountDAO(null) {
            @Override
            public AccountDTO findByUsernameAndPassword(String username, String password) {
                AccountDTO account = new AccountDTO();
                account.setAccountId("acc");
                account.setStatus(AccountStatus.ACTIVE);
                return account;
            }
        };
        UserDAO userDAO = new UserDAO(null) {
            @Override
            public UserDTO findByAccountId(String accountId) {
                if (xuInDatabase == null) {
                    return null;
                }
                UserDTO user = new UserDTO();
                user.setUserId(USER_ID);
                user.setXu(xuInDatabase);
                user.setDailyRewardTime(LocalDateTime.now());
                return user;
            }

            @Override
            public void setOnline(int userId, boolean online) {
            }
        };
        UserCharacterDAO userCharacterDAO = new UserCharacterDAO(null) {
            @Override
            public List<UserCharacterDTO> findAllByUserId(int userId) {
                UserCharacterDTO character = new UserCharacterDTO();
                character.setLevel(1);
                character.setData(new int[0]);
                return List.of(character);
            }
        };
        return new AuthMessageHandler(new LoginRateLimiterService(), userDAO, accountDAO, userCharacterDAO,
                null, new ServerConfig(), serverManager, null, null) {
            // Dừng ở đây vì các gói tin phía sau cần toàn bộ dữ liệu game tĩnh, không liên quan đến race
            @Override
            public void sendLoginSuccess(Session session) {
                throw new LoginDataLoaded();
            }
        };
    }

    private static Message loginMessage() throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeUTF("tester");
        out.writeUTF("secret");
        out.writeUTF("1.0");
        return new Message(Cmd.LOGIN, bytes.toByteArray());
    }

    private static final class LoginDataLoaded extends RuntimeException {
    }
}
