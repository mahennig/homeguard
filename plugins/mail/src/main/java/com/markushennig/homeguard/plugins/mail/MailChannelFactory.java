package com.markushennig.homeguard.plugins.mail;

import com.markushennig.homeguard.core.alert.AlertChannel;
import com.markushennig.homeguard.core.alert.AlertChannelFactory;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretResolver;
import jakarta.enterprise.context.ApplicationScoped;

/** Channel type {@code mail}: SMTP through the separate alert account (ADR-5). */
@ApplicationScoped
public class MailChannelFactory implements AlertChannelFactory {

    @Override
    public String type() {
        return "mail";
    }

    @Override
    public AlertChannel create(Inventory.Channel config, SecretResolver secrets) {
        return new MailChannel(config, secrets);
    }
}
