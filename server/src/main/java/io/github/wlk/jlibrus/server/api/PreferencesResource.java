package io.github.wlk.jlibrus.server.api;

import io.github.wlk.jlibrus.server.domain.DashboardLayout;
import io.github.wlk.jlibrus.server.domain.Language;
import io.github.wlk.jlibrus.server.service.PreferenceService;
import io.quarkus.security.Authenticated;
import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.PUT;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import java.util.Optional;

/** Web app choices shared by every device: the language and the dashboard layout. */
@Path("/api/preferences")
@Authenticated
@Produces(MediaType.APPLICATION_JSON)
public class PreferencesResource {

    /**
     * The preferences as the web app reads and sends them: {@code language} is {@code pl} or {@code en},
     * {@code dashboard} is {@code combined} or {@code per_child}. A PUT changes only what it sends.
     */
    public record Preferences(String language, String dashboard) {
    }

    @Inject
    PreferenceService preferences;

    @GET
    public Preferences get() {
        return new Preferences(preferences.language().code(), preferences.dashboard().code());
    }

    /** Both are read before either is stored, so a request with one unknown value changes nothing. */
    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    public Preferences put(Preferences request) {
        if (request == null || (request.language() == null && request.dashboard() == null)) {
            throw new IllegalArgumentException("A language or a dashboard layout is required");
        }
        Optional<Language> language = Optional.ofNullable(request.language()).map(Language::parse);
        Optional<DashboardLayout> dashboard = Optional.ofNullable(request.dashboard()).map(DashboardLayout::parse);
        language.ifPresent(preferences::chooseLanguage);
        dashboard.ifPresent(preferences::chooseDashboard);
        return get();
    }
}
