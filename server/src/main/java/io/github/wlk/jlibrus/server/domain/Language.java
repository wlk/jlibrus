package io.github.wlk.jlibrus.server.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** A language the web app is shown in; chosen once in settings, the same on every device. Polish until chosen. */
public enum Language {
    PL,
    EN;

    /** Shown until a language is chosen. */
    public static final Language DEFAULT = PL;

    /** The code the web app uses ({@code pl}, {@code en}). */
    public String code() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** Parses a code in any case; anything but a known language is refused. */
    public static Language parse(String raw) {
        if (raw == null) {
            throw new IllegalArgumentException("Language is required");
        }
        return decode(raw).orElseThrow(() -> new IllegalArgumentException("Unknown language: " + raw));
    }

    /** The language of a code in any case, or nothing for an unknown one. */
    public static Optional<Language> decode(String raw) {
        String code = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(values()).filter(language -> language.code().equals(code)).findFirst();
    }
}
