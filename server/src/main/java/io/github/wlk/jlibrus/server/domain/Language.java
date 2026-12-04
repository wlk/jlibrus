package io.github.wlk.jlibrus.server.domain;

import java.util.Optional;

/** A language the web app is shown in; chosen once in settings, the same on every device. Polish until chosen. */
public enum Language {
    PL,
    EN;

    /** Shown until a language is chosen. */
    public static final Language DEFAULT = PL;

    /** The code the web app uses ({@code pl}, {@code en}). */
    public String code() {
        return Codes.of(this);
    }

    /** Parses a code in any case; anything but a known language is refused. */
    public static Language parse(String raw) {
        return Codes.parse(Language.class, "Language", raw);
    }

    /** The language of a code in any case, or nothing for an unknown one. */
    public static Optional<Language> decode(String raw) {
        return Codes.decode(Language.class, raw);
    }
}
