package com.markushennig.homeguard.app.alert;

import com.markushennig.homeguard.app.persistence.FindingEntity;
import com.markushennig.homeguard.core.alert.Alert;
import jakarta.enterprise.context.ApplicationScoped;

/** Builds alert texts. */
@ApplicationScoped
public class AlertComposer {

    public Alert immediate(FindingEntity finding) {
        String subject = "[" + finding.severity + "] " + finding.title;
        String text = finding.title + "\n\nCheck: " + finding.checkId + "\nAsset: " + finding.asset.name
                + "\nFirst seen: " + finding.firstSeen
                + (finding.fixHint == null ? "" : "\n\nFix: " + finding.fixHint)
                + "\n\nDetails: " + finding.details;
        return new Alert(Alert.Kind.IMMEDIATE, finding.severity, subject, text, null);
    }
}
