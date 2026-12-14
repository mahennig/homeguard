package com.markushennig.homeguard.app.finding;

/** Fired after commit when a finding must be routed to the alert channels. */
public record FindingAlert(long findingId) {
}
