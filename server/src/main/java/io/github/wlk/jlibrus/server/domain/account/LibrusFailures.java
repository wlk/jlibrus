package io.github.wlk.jlibrus.server.domain.account;

import io.github.wlk.jlibrus.client.LibrusException;

/** How the server reads a failure Librus reported. */
public final class LibrusFailures {

    private LibrusFailures() {
    }

    /**
     * Whether retrying later may help: an outage, an expired session, an answer the client did not understand. A
     * rejected login (see {@link RejectedLogin#isRejection}) and a module the account has no access to stay until
     * someone acts.
     */
    public static boolean isTransient(LibrusException failure) {
        return !(RejectedLogin.isRejection(failure) || failure instanceof LibrusException.ModuleUnavailable);
    }
}
