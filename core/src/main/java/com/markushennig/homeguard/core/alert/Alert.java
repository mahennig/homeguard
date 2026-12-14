package com.markushennig.homeguard.core.alert;

import com.markushennig.homeguard.core.check.Severity;
import java.util.Objects;

/**
 * A message for the alert channels.
 *
 * @param kind     immediate alert, daily digest or weekly report
 * @param severity highest severity contained; channels filter on it
 * @param subject  subject without channel prefix, e.g. {@code [CRITICAL] dns.records changed on example.com}
 * @param text     plain text body
 * @param html     HTML body, may be null
 */
public record Alert(Kind kind, Severity severity, String subject, String text, String html) {

    public enum Kind {
        IMMEDIATE, DAILY_DIGEST, WEEKLY_REPORT
    }

    public Alert {
        Objects.requireNonNull(kind);
        Objects.requireNonNull(severity);
        Objects.requireNonNull(subject);
        Objects.requireNonNull(text);
    }
}
