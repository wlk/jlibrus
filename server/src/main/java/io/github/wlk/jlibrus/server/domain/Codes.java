package io.github.wlk.jlibrus.server.domain;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;

/** Choices of the web app named by a code: the constant's name in lower case, read in any case and around blanks. */
public final class Codes {

    private Codes() {
    }

    static String of(Enum<?> constant) {
        return constant.name().toLowerCase(Locale.ROOT);
    }

    /** The constant of a code, or nothing for an unknown one. */
    static <E extends Enum<E>> Optional<E> decode(Class<E> type, String raw) {
        String code = raw.trim().toLowerCase(Locale.ROOT);
        return Arrays.stream(type.getEnumConstants()).filter(constant -> of(constant).equals(code)).findFirst();
    }

    /** The constant of a code; a missing or unknown code is refused, naming the choice ({@code what}). */
    public static <E extends Enum<E>> E parse(Class<E> type, String what, String raw) {
        if (raw == null) {
            throw new IllegalArgumentException(what + " is required");
        }
        return decode(type, raw).orElseThrow(() ->
                new IllegalArgumentException("Unknown " + what.toLowerCase(Locale.ROOT) + ": " + raw));
    }
}
