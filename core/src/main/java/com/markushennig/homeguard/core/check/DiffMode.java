package com.markushennig.homeguard.core.check;

/** Which snapshot changes raise a finding. ADDITIONS_ONLY silently accepts pure removals, e.g. expired certificates. */
public enum DiffMode {
    ANY, ADDITIONS_ONLY
}
