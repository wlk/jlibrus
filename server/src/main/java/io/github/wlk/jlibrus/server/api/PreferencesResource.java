package io.github.wlk.jlibrus.server.api;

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

/** Web app choices shared by every device (the language). */
@Path("/api/preferences")
@Authenticated
@Produces(MediaType.APPLICATION_JSON)
public class PreferencesResource {

    /** The preferences as the web app reads and sends them; {@code language} is {@code pl} or {@code en}. */
    public record Preferences(String language) {
        static Preferences of(Language language) {
            return new Preferences(language.code());
        }
    }

    @Inject
    PreferenceService preferences;

    @GET
    public Preferences get() {
        return Preferences.of(preferences.language());
    }

    @PUT
    @Consumes(MediaType.APPLICATION_JSON)
    public Preferences put(Preferences request) {
        if (request == null) {
            throw new IllegalArgumentException("Request body is required");
        }
        return Preferences.of(preferences.chooseLanguage(Language.parse(request.language())));
    }
}
