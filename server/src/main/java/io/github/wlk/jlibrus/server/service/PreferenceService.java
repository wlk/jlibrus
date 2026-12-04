package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.server.domain.DashboardLayout;
import io.github.wlk.jlibrus.server.domain.Language;
import io.github.wlk.jlibrus.server.persistence.SettingRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.Optional;
import java.util.function.Function;

/** Choices of the web app kept in the database, so every device shows the same. */
@ApplicationScoped
public class PreferenceService {

    private static final Logger LOG = Logger.getLogger(PreferenceService.class);
    static final String LANGUAGE_KEY = "ui.language";
    static final String DASHBOARD_KEY = "ui.dashboard";

    private final SettingRepository settings;

    @Inject
    public PreferenceService(SettingRepository settings) {
        this.settings = settings;
    }

    /** The chosen language, {@link Language#DEFAULT} until one is; an unreadable stored one is ignored (warning). */
    public Language language() {
        return stored(LANGUAGE_KEY, Language::decode, Language.DEFAULT);
    }

    /** Stores the language for every device and returns it. */
    public Language chooseLanguage(Language language) {
        settings.put(LANGUAGE_KEY, language.code());
        return language;
    }

    /** The chosen dashboard layout, {@link DashboardLayout#DEFAULT} until one is; an unreadable one is ignored. */
    public DashboardLayout dashboard() {
        return stored(DASHBOARD_KEY, DashboardLayout::decode, DashboardLayout.DEFAULT);
    }

    /** Stores the dashboard layout for every device and returns it. */
    public DashboardLayout chooseDashboard(DashboardLayout layout) {
        settings.put(DASHBOARD_KEY, layout.code());
        return layout;
    }

    private <T> T stored(String key, Function<String, Optional<T>> decode, T fallback) {
        Optional<String> stored = settings.get(key);
        return stored.flatMap(decode).orElseGet(() -> {
            stored.ifPresent(value -> LOG.warnf("Ignoring unreadable stored %s '%s'; showing %s", key, value, fallback));
            return fallback;
        });
    }
}
