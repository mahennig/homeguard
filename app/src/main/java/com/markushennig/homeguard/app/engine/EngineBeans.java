package com.markushennig.homeguard.app.engine;

import com.markushennig.homeguard.core.engine.CheckRunner;
import com.markushennig.homeguard.core.http.HttpFetcher;
import jakarta.enterprise.inject.Disposes;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import java.time.Clock;
import java.time.Duration;
import org.eclipse.microprofile.config.inject.ConfigProperty;

/** Shared infrastructure for checks and channels. */
@Singleton
public class EngineBeans {

    @Produces
    @Singleton
    Clock clock() {
        return Clock.systemUTC();
    }

    /** Rate limits per host follow the providers' published limits (CLAUDE.md rule 6). */
    @Produces
    @Singleton
    HttpFetcher httpFetcher(Clock clock) {
        return HttpFetcher.builder()
                .clock(clock)
                .rateLimit("crt.sh", Duration.ofSeconds(5))
                .rateLimit("rdap.org", Duration.ofSeconds(2))
                // 5000 requests/h with a token; the gh.* checks need one or two per repository within 60 s
                .rateLimit("api.github.com", Duration.ofMillis(200))
                .rateLimit("haveibeenpwned.com", Duration.ofSeconds(7))
                .build();
    }

    @Produces
    @Singleton
    CheckRunner checkRunner(Clock clock,
            @ConfigProperty(name = "homeguard.engine.timeout", defaultValue = "60s") Duration timeout) {
        return new CheckRunner(timeout, clock);
    }

    void closeRunner(@Disposes CheckRunner runner) {
        runner.close();
    }
}
