package com.tuyenngoc.gameserver.network.handler;

import com.tuyenngoc.gameserver.app.ApplicationContext;
import com.tuyenngoc.gameserver.entity.User;
import com.tuyenngoc.gameserver.fight.FightWait;
import com.tuyenngoc.gameserver.fight.IFightManager;
import com.tuyenngoc.gameserver.network.Message;
import com.tuyenngoc.gameserver.network.MessageSender;
import com.tuyenngoc.gameserver.network.Session;

public abstract class BaseMessageHandler {
    protected final MessageSender messageSender;

    protected BaseMessageHandler() {
        this(ApplicationContext.getInstance().getBean(MessageSender.class));
    }

    protected BaseMessageHandler(MessageSender messageSender) {
        this.messageSender = messageSender;
    }

    protected void sendMessage(Session session, Message ms) {
        messageSender.sendTo(session, ms);
    }

    protected User us(Session session) {
        return session != null ? session.getUser() : null;
    }

    protected FightWait fw(Session session) {
        User user = us(session);
        return user != null ? user.getFightWait() : null;
    }

    protected IFightManager fm(Session session) {
        FightWait fightWait = fw(session);
        return fightWait != null ? fightWait.getFightManager() : null;
    }
}
