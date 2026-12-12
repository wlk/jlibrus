package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.client.LibrusException;
import org.jboss.logging.Logger;

import java.util.function.Function;
import java.util.function.Supplier;

/**
 * The one way a service falls back when a read of Librus data fails. A {@link LibrusException} is Librus failing (an
 * outage, a rejected login, a refused module): expected, so one WARN line with its message. Any other exception is a
 * fault of the server (a bug, an answer it cannot read): ERROR with the stack trace. Neither escapes; each caller
 * names what it read, the logger to log under and what each kind of failure gives instead.
 */
final class LibrusFallback {

    private LibrusFallback() {
    }

    static <T> T read(Logger log, String what, Supplier<T> read, Function<LibrusException, T> librusFailed,
                      Function<RuntimeException, T> unexpected) {
        try {
            return read.get();
        } catch (LibrusException e) {
            log.warnf("%s: %s", what, e.getMessage());
            return librusFailed.apply(e);
        } catch (RuntimeException e) {
            log.errorf(e, "%s: unexpected error", what);
            return unexpected.apply(e);
        }
    }
}
