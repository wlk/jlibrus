package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.server.domain.Language;
import io.github.wlk.jlibrus.server.persistence.SettingRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.util.Optional;

/** Choices of the web app kept in the database, so every device shows the same. */
@ApplicationScoped
public class PreferenceService {

    private static final Logger LOG = Logger.getLogger(PreferenceService.class);
    static final String LANGUAGE_KEY = "ui.language";

    private final SettingRepository settings;

    @Inject
    public PreferenceService(SettingRepository settings) {
        this.settings = settings;
    }

    /** The chosen language, {@link Language#DEFAULT} until one is; an unreadable stored one is ignored (warning). */
    public Language language() {
        Optional<String> stored = settings.get(LANGUAGE_KEY);
        return stored.flatMap(Language::decode).orElseGet(() -> {
            stored.ifPresent(value -> LOG.warnf("Ignoring unreadable stored language '%s'; showing %s",
                    value, Language.DEFAULT.code()));
            return Language.DEFAULT;
        });
    }

    /** Stores the language for every device and returns it. */
    public Language chooseLanguage(Language language) {
        settings.put(LANGUAGE_KEY, language.code());
        return language;
    }
}
