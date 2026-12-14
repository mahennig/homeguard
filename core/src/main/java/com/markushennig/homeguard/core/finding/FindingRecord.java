package com.markushennig.homeguard.core.finding;

import com.markushennig.homeguard.core.check.Severity;
import java.time.Instant;
import tools.jackson.databind.JsonNode;

/** Store-independent view of a finding, see ARCHITECTURE.md. */
public class FindingRecord {

    public Long id;
    public String checkId;
    public String assetKey;
    public Severity severity;
    public String title;
    public JsonNode details;
    public String fixHint;
    public FindingStatus status;
    public String snapshotHash;
    public Instant firstSeen;
    public Instant lastSeen;
    public Instant notifiedAt;
    public Instant resolvedAt;
}
