package com.markushennig.homeguard.app.dashboard;

import com.markushennig.homeguard.app.alert.Views;
import io.quarkus.qute.TemplateData;
import java.util.List;

/** What the dashboard templates show. */
public final class DashboardViews {

    private DashboardViews() {
    }

    /** @param score 0–100, or null without a posture result */
    @TemplateData
    public record AreaScore(String area, Integer score, long openFindings) {
    }

    @TemplateData
    public record Row(long id, String severity, String title, String asset, String since, boolean acknowledged) {
    }

    @TemplateData
    public record Overview(List<AreaScore> areas, List<Row> findings, List<Views.FailedCheck> failed, int checks) {
    }

    /**
     * @param snapshot   hash of the state shown; actions apply to exactly this state
     * @param acceptable the finding comes from a comparison with a baseline that can be accepted
     */
    @TemplateData
    public record Detail(Views.FindingView finding, String status, String resolved, boolean active,
            boolean acknowledged, boolean acceptable, String snapshot) {
    }
}
