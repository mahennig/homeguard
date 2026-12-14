package com.markushennig.homeguard.core.finding;

/** Who accepted a baseline: a person, a change correlation (e.g. a deploy), or the hub itself (first run, pure removals). */
public enum AcceptedBy {
    USER, CORRELATION, SYSTEM
}
