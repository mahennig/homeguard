package com.markushennig.homeguard.app.dashboard;

import io.quarkus.qute.Location;
import io.quarkus.qute.Template;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.FormParam;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.HeaderParam;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.PathParam;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import jakarta.ws.rs.core.Response;

/**
 * Server-rendered dashboard without JavaScript. It has no login: the VPN decides who reaches it (ARCHITECTURE.md).
 * Actions therefore only accept requests from the dashboard's own pages, so that another website open in the same
 * browser cannot accept a baseline.
 */
@Path("/")
@Produces(MediaType.TEXT_HTML + ";charset=UTF-8")
public class DashboardResource {

    private static final String CSP = "default-src 'none'; style-src 'self'; form-action 'self'; "
            + "frame-ancestors 'none'; base-uri 'none'";

    @Inject
    DashboardService service;
    @Location("dashboard/overview.html")
    Template overview;
    @Location("dashboard/finding.html")
    Template finding;
    @Location("dashboard/message.html")
    Template message;

    @GET
    public Response overview() {
        return page(200, overview.data("overview", service.overview()).render());
    }

    @GET
    @Path("findings/{id:\\d{1,18}}")
    public Response finding(@PathParam("id") long id) {
        return service.detail(id).map(d -> page(200, finding.data("detail", d).render()))
                .orElseGet(() -> message(404, "Finding not found", "There is no finding with this number.", "/"));
    }

    @POST
    @Path("findings/{id:\\d{1,18}}/{action:acknowledge|accept|close}")
    @Consumes(MediaType.APPLICATION_FORM_URLENCODED)
    public Response act(@PathParam("id") long id, @PathParam("action") String action,
            @FormParam("snapshot") String snapshot, @HeaderParam("Sec-Fetch-Site") String fetchSite) {
        // Sent by every current browser over HTTPS and to localhost, and not changeable by a website.
        // Unlike a comparison of Origin and Host it does not depend on what the reverse proxy forwards.
        if (!"same-origin".equals(fetchSite)) {
            return message(403, "Not allowed", "Actions are only possible from the dashboard itself, opened over HTTPS.",
                    "/findings/" + id);
        }
        var result = service.apply(id, DashboardService.Action.valueOf(action.toUpperCase(java.util.Locale.ROOT)), snapshot);
        return switch (result) {
            // a relative header: behind the TLS proxy an absolute URI would point to http
            case DONE -> secured(Response.status(Response.Status.SEE_OTHER).header("Location", "/findings/" + id)).build();
            case NOT_FOUND -> message(404, "Finding not found", "There is no finding with this number.", "/");
            case CONFLICT -> message(409, "Nothing was changed",
                    "The finding is closed or has changed since you opened it. Look at the current state first.",
                    "/findings/" + id);
        };
    }

    private Response message(int status, String title, String text, String back) {
        return page(status, message.data("title", title).data("text", text).data("back", back).render());
    }

    private static Response page(int status, String html) {
        return secured(Response.status(status).entity(html)).build();
    }

    private static Response.ResponseBuilder secured(Response.ResponseBuilder response) {
        return response.header("Content-Security-Policy", CSP).header("X-Content-Type-Options", "nosniff")
                .header("Referrer-Policy", "no-referrer").header("Cache-Control", "no-store");
    }
}
