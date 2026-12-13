package com.teamobi.mobiarmy2.network.handler;

import com.teamobi.mobiarmy2.app.ApplicationContext;
import com.teamobi.mobiarmy2.entity.User;
import com.teamobi.mobiarmy2.fight.FightWait;
import com.teamobi.mobiarmy2.fight.IFightManager;
import com.teamobi.mobiarmy2.network.Message;
import com.teamobi.mobiarmy2.network.MessageSender;
import com.teamobi.mobiarmy2.network.Session;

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
