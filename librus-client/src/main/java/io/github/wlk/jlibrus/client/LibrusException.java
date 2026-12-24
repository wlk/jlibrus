package io.github.wlk.jlibrus.client;

/** Base of every failure reported by the client. Unchecked; subclasses say what the caller can do. */
public class LibrusException extends RuntimeException {

    public LibrusException(String message) {
        super(message);
    }

    public LibrusException(String message, Throwable cause) {
        super(message, cause);
    }

    /** Librus rejected the login or password. Retrying with the same credentials will not help. */
    public static final class InvalidCredentials extends LibrusException {
        public InvalidCredentials(String message) {
            super(message);
        }
    }

    /** Librus wants a captcha / device confirmation; log in once in a browser and retry later. */
    public static final class CaptchaRequired extends LibrusException {
        public CaptchaRequired(String message) {
            super(message);
        }
    }

    /** Maintenance, outage, or an unexpected non-JSON page. Retry later. */
    public static class ServiceUnavailable extends LibrusException {
        public ServiceUnavailable(String message) {
            super(message);
        }

        public ServiceUnavailable(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /**
     * Librus could not be reached at all: the connection failed or timed out before any request was sent, so Librus
     * cannot have acted on it. Retry later.
     */
    public static final class Unreachable extends ServiceUnavailable {
        public Unreachable(String message, Throwable cause) {
            super(message, cause);
        }
    }

    /** This account or school has no access to the requested module (refused with 401, 403 or 404, or a "no access" page). */
    public static final class ModuleUnavailable extends LibrusException {
        public ModuleUnavailable(String message) {
            super(message);
        }
    }

    /** The session could not be renewed even with a fresh password login. */
    public static final class SessionExpired extends LibrusException {
        public SessionExpired(String message) {
            super(message);
        }
    }

    /** Librus answered with something the client does not understand. */
    public static final class ProtocolError extends LibrusException {
        public ProtocolError(String message) {
            super(message);
        }

        public ProtocolError(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
