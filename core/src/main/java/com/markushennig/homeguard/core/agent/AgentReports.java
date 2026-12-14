package com.markushennig.homeguard.core.agent;

import java.util.Optional;

/** Access to the reports of the PC agents. */
public interface AgentReports {

    Optional<AgentReport> latest(String device);
}
