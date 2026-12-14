package com.markushennig.homeguard.core.alert;

import com.markushennig.homeguard.core.check.Severity;

/** A configured channel instance, e.g. one SMTP account and recipient. */
public interface AlertChannel {

    /** Channel type as used in the inventory, e.g. {@code mail}. */
    String type();

    /** Alerts below this severity are not sent through this channel. Digests and reports always are. */
    Severity minSeverity();

    /** Sends the alert. Exceptions must not contain credentials. */
    void send(Alert alert) throws Exception;
}
