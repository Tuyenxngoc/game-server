package com.teamobi.mobiarmy2.app;

import com.teamobi.mobiarmy2.config.HikariCPConfig;
import com.teamobi.mobiarmy2.config.ServerConfig;
import com.teamobi.mobiarmy2.dao.*;
import com.teamobi.mobiarmy2.network.MessageRouter;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.network.handler.*;
import com.teamobi.mobiarmy2.server.DailyMissionManager;
import com.teamobi.mobiarmy2.server.ExchangeLimitManager;
import com.teamobi.mobiarmy2.server.HikariCPManager;
import com.teamobi.mobiarmy2.server.RoomManager;
import com.teamobi.mobiarmy2.server.ServerManager;
import com.teamobi.mobiarmy2.service.*;

public class BeanRegistry {
    public static void registerBeans() {
        ApplicationContext context = ApplicationContext.getInstance();

        context.registerBean(ServerConfig.class, new ServerConfig());
        DailyMissionManager.DAILY_MISSION_COUNT = context.getBean(ServerConfig.class).getDailyMissionCount();
        context.registerBean(HikariCPConfig.class, new HikariCPConfig());

        context.registerBean(HikariCPManager.class, new HikariCPManager(context.getBean(HikariCPConfig.class)));

        context.registerBean(AccountDAO.class, new AccountDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(CaptionLevelDAO.class, new CaptionLevelDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(CharacterDAO.class, new CharacterDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(ClanDAO.class, new ClanDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(ClanShopDAO.class, new ClanShopDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(EquipmentDAO.class, new EquipmentDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(ExperienceLevelDAO.class, new ExperienceLevelDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(FabricateItemDAO.class, new FabricateItemDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(FightItemDAO.class, new FightItemDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(FormulaDAO.class, new FormulaDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(GiftCodeDAO.class, new GiftCodeDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(MapDAO.class, new MapDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(MissionDAO.class, new MissionDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(DailyMissionDAO.class, new DailyMissionDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(PaymentDAO.class, new PaymentDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(RankingDAO.class, new RankingDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(SpecialItemDAO.class, new SpecialItemDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(UserCharacterDAO.class, new UserCharacterDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(UserDAO.class, new UserDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(UserGiftCodeDAO.class, new UserGiftCodeDAO(context.getBean(HikariCPManager.class)));
        context.registerBean(UserMailDAO.class, new UserMailDAO(context.getBean(HikariCPManager.class)));

        context.registerBean(GameDataService.class, new GameDataService(
                context.getBean(MapDAO.class),
                context.getBean(CharacterDAO.class),
                context.getBean(EquipmentDAO.class),
                context.getBean(CaptionLevelDAO.class),
                context.getBean(FightItemDAO.class),
                context.getBean(ClanShopDAO.class),
                context.getBean(SpecialItemDAO.class),
                context.getBean(FormulaDAO.class),
                context.getBean(PaymentDAO.class),
                context.getBean(MissionDAO.class),
                context.getBean(DailyMissionDAO.class),
                context.getBean(ExperienceLevelDAO.class),
                context.getBean(FabricateItemDAO.class)
        ));
        context.registerBean(LeaderboardService.class, new LeaderboardService(
                context.getBean(RankingDAO.class),
                context.getBean(UserMailDAO.class)));
        context.registerBean(UserPersistenceService.class, new UserPersistenceService(
                context.getBean(HikariCPManager.class),
                context.getBean(UserDAO.class),
                context.getBean(UserCharacterDAO.class)));
        context.registerBean(ClanService.class, new ClanService(
                context.getBean(ClanDAO.class),
                context.getBean(HikariCPManager.class),
                context.getBean(UserPersistenceService.class)));
        context.registerBean(LoginRateLimiterService.class, new LoginRateLimiterService());
        context.registerBean(ConnectionBlockerService.class, new ConnectionBlockerService());

        context.registerBean(ExchangeLimitManager.class, new ExchangeLimitManager());
        context.registerBean(RoomManager.class, new RoomManager(context.getBean(ServerConfig.class)));
        context.registerBean(ServerManager.class, new ServerManager(
                context.getBean(ServerConfig.class),
                context.getBean(GameDataService.class),
                context.getBean(LeaderboardService.class),
                context.getBean(RoomManager.class),
                context.getBean(ExchangeLimitManager.class),
                context.getBean(HikariCPManager.class)));
        context.registerBean(UserAutoSaveService.class, new UserAutoSaveService(
                context.getBean(ServerManager.class),
                context.getBean(UserPersistenceService.class)));
        context.getBean(ServerManager.class).setUserAutoSaveService(context.getBean(UserAutoSaveService.class));
        context.registerBean(MessageSender.class, new MessageSender(context.getBean(ServerManager.class)));
        context.registerBean(MaintenanceService.class, new MaintenanceService(
                context.getBean(ServerManager.class),
                context.getBean(MessageSender.class)));

        // Stateless singleton message handlers & router
        AuthMessageHandler authMessageHandler = new AuthMessageHandler(
                context.getBean(LoginRateLimiterService.class),
                context.getBean(UserDAO.class),
                context.getBean(AccountDAO.class),
                context.getBean(UserCharacterDAO.class),
                context.getBean(UserMailDAO.class),
                context.getBean(ServerConfig.class),
                context.getBean(ServerManager.class),
                context.getBean(HikariCPManager.class),
                context.getBean(UserPersistenceService.class));
        ClanMessageHandler clanMessageHandler = new ClanMessageHandler(context.getBean(ClanService.class));
        FriendMessageHandler friendMessageHandler = new FriendMessageHandler(
                context.getBean(UserDAO.class),
                context.getBean(ServerManager.class));
        ShopMessageHandler shopMessageHandler = new ShopMessageHandler(
                context.getBean(UserCharacterDAO.class),
                context.getBean(HikariCPManager.class),
                context.getBean(UserPersistenceService.class));
        ResourceMessageHandler resourceMessageHandler = new ResourceMessageHandler(context.getBean(ServerConfig.class));
        MissionMessageHandler missionMessageHandler = new MissionMessageHandler();
        FormulaMessageHandler formulaMessageHandler = new FormulaMessageHandler();
        RoomMessageHandler roomMessageHandler = new RoomMessageHandler(context.getBean(RoomManager.class));
        FightWaitMessageHandler fightWaitMessageHandler = new FightWaitMessageHandler(
                context.getBean(UserDAO.class),
                context.getBean(ServerManager.class));
        FightManagerMessageHandler fightManagerMessageHandler = new FightManagerMessageHandler(context.getBean(ServerManager.class));
        InventoryMessageHandler inventoryMessageHandler = new InventoryMessageHandler(
                context.getBean(ServerConfig.class),
                context.getBean(ExchangeLimitManager.class));
        LeaderboardMessageHandler leaderboardMessageHandler = new LeaderboardMessageHandler(context.getBean(LeaderboardService.class));
        SpinMessageHandler spinMessageHandler = new SpinMessageHandler();
        PaymentMessageHandler paymentMessageHandler = new PaymentMessageHandler(
                context.getBean(GiftCodeDAO.class),
                context.getBean(UserGiftCodeDAO.class),
                context.getBean(HikariCPManager.class),
                context.getBean(UserPersistenceService.class));
        CharacterMessageHandler characterMessageHandler = new CharacterMessageHandler();

        context.registerBean(AuthMessageHandler.class, authMessageHandler);
        context.registerBean(ClanMessageHandler.class, clanMessageHandler);
        context.registerBean(FriendMessageHandler.class, friendMessageHandler);
        context.registerBean(ShopMessageHandler.class, shopMessageHandler);
        context.registerBean(ResourceMessageHandler.class, resourceMessageHandler);
        context.registerBean(MissionMessageHandler.class, missionMessageHandler);
        context.registerBean(FormulaMessageHandler.class, formulaMessageHandler);
        context.registerBean(RoomMessageHandler.class, roomMessageHandler);
        context.registerBean(FightWaitMessageHandler.class, fightWaitMessageHandler);
        context.registerBean(FightManagerMessageHandler.class, fightManagerMessageHandler);
        context.registerBean(InventoryMessageHandler.class, inventoryMessageHandler);
        context.registerBean(LeaderboardMessageHandler.class, leaderboardMessageHandler);
        context.registerBean(SpinMessageHandler.class, spinMessageHandler);
        context.registerBean(PaymentMessageHandler.class, paymentMessageHandler);
        context.registerBean(CharacterMessageHandler.class, characterMessageHandler);

        context.registerBean(MessageRouter.class, new MessageRouter(
                authMessageHandler,
                clanMessageHandler,
                friendMessageHandler,
                shopMessageHandler,
                resourceMessageHandler,
                missionMessageHandler,
                formulaMessageHandler,
                roomMessageHandler,
                fightWaitMessageHandler,
                fightManagerMessageHandler,
                inventoryMessageHandler,
                leaderboardMessageHandler,
                spinMessageHandler,
                paymentMessageHandler,
                characterMessageHandler));
    }
}