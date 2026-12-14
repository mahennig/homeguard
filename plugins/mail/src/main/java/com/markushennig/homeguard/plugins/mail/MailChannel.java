package com.markushennig.homeguard.plugins.mail;

import com.markushennig.homeguard.core.alert.Alert;
import com.markushennig.homeguard.core.alert.AlertChannel;
import com.markushennig.homeguard.core.check.Severity;
import com.markushennig.homeguard.core.inventory.Inventory;
import com.markushennig.homeguard.core.secret.SecretResolver;
import jakarta.mail.Authenticator;
import jakarta.mail.Message;
import jakarta.mail.MessagingException;
import jakarta.mail.PasswordAuthentication;
import jakarta.mail.Session;
import jakarta.mail.Transport;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeBodyPart;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import java.nio.charset.StandardCharsets;
import java.util.Date;
import java.util.Properties;

/**
 * Sends alerts by SMTP. The subject is {@code <prefix><alert subject>}, e.g. {@code [homeguard][CRITICAL] ...}, so
 * mail filters can match it. STARTTLS is required unless disabled in the inventory; connection and read timeouts
 * apply. The password is resolved per send and never logged.
 */
public class MailChannel implements AlertChannel {

    static final int TIMEOUT_MS = 30_000;

    private final Inventory.Channel config;
    private final SecretResolver secrets;

    public MailChannel(Inventory.Channel config, SecretResolver secrets) {
        this.config = config;
        this.secrets = secrets;
    }

    @Override
    public String type() {
        return "mail";
    }

    @Override
    public Severity minSeverity() {
        return config.minSeverity();
    }

    @Override
    public void send(Alert alert) throws MessagingException {
        Inventory.Smtp smtp = config.smtp();
        Properties props = new Properties();
        props.put("mail.smtp.host", smtp.host());
        props.put("mail.smtp.port", String.valueOf(smtp.port()));
        props.put("mail.smtp.auth", "true");
        props.put("mail.smtp.connectiontimeout", String.valueOf(TIMEOUT_MS));
        props.put("mail.smtp.timeout", String.valueOf(TIMEOUT_MS));
        props.put("mail.smtp.writetimeout", String.valueOf(TIMEOUT_MS));
        if (smtp.port() == 465) {
            props.put("mail.smtp.ssl.enable", "true");
            props.put("mail.smtp.ssl.checkserveridentity", "true");
        } else if (smtp.starttls()) {
            props.put("mail.smtp.starttls.enable", "true");
            props.put("mail.smtp.starttls.required", "true");
            props.put("mail.smtp.ssl.checkserveridentity", "true");
        }
        String password = secrets.resolve(smtp.password());
        Session session = Session.getInstance(props, new Authenticator() {
            @Override
            protected PasswordAuthentication getPasswordAuthentication() {
                return new PasswordAuthentication(smtp.username(), password);
            }
        });

        MimeMessage message = new MimeMessage(session);
        message.setFrom(new InternetAddress(smtp.username()));
        message.setRecipients(Message.RecipientType.TO, InternetAddress.parse(config.to()));
        message.setSubject(config.subjectPrefix() + alert.subject(), StandardCharsets.UTF_8.name());
        message.setSentDate(new Date());
        message.setHeader("X-Homeguard-Severity", alert.severity().name());
        message.setHeader("X-Homeguard-Kind", alert.kind().name());
        if (alert.html() == null) {
            message.setText(alert.text(), StandardCharsets.UTF_8.name());
        } else {
            MimeBodyPart text = new MimeBodyPart();
            text.setText(alert.text(), StandardCharsets.UTF_8.name());
            MimeBodyPart html = new MimeBodyPart();
            html.setContent(alert.html(), "text/html; charset=UTF-8");
            message.setContent(new MimeMultipart("alternative", text, html));
        }
        Transport.send(message);
    }
}
