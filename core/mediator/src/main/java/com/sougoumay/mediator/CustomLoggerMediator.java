package com.sougoumay.esb.mediator;

import org.apache.synapse.MessageContext;
import org.apache.synapse.mediators.AbstractMediator;

public class CustomLoggerMediator extends AbstractMediator {

    @Override
    public boolean mediate(MessageContext synCtx) {
        String logMessage = (String) synCtx.getProperty("logMessage");

        log.info("=== [SOCLE CORE LOG] === " + logMessage);

        synCtx.setProperty("mediatorProcessed", true);

        return true;
    }
}