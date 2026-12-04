package io.github.wlk.jlibrus.server.api;

import io.github.wlk.jlibrus.server.domain.view.FamilyDashboard;
import io.github.wlk.jlibrus.server.service.ChildService;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

/** The dashboard of every child together; one child's own is {@code /api/children/{id}/dashboard}. */
@Path("/api/dashboard")
@Authenticated
@Produces(MediaType.APPLICATION_JSON)
public class DashboardResource {

    @Inject
    ChildService children;

    @GET
    public FamilyDashboard family() {
        return children.family();
    }
}
