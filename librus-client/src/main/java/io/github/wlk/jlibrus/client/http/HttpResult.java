package io.github.wlk.jlibrus.client.http;

import io.github.wlk.jlibrus.client.LibrusException;

import java.net.URI;
import java.net.http.HttpHeaders;
import java.util.Optional;

/** Raw HTTP answer: status, headers, body and the address that produced it. */
public record HttpResult(URI uri, int status, HttpHeaders headers, String body) {

    public boolean isRedirect() {
        return status >= 300 && status < 400 && location().isPresent();
    }

    public boolean isSuccess() {
        return status >= 200 && status < 300;
    }

    /** A 4xx: Librus understood the request and refused it. */
    public boolean isClientError() {
        return status >= 400 && status < 500;
    }

    /**
     * {@code Location} header resolved against the request address.
     *
     * @throws LibrusException.ProtocolError when the header is not an address
     */
    public Optional<URI> location() {
        return headers.firstValue("Location").map(String::trim).filter(s -> !s.isEmpty()).map(this::resolve);
    }

    /**
     * An address Librus sent, resolved against the request address.
     *
     * @throws LibrusException.ProtocolError when it is not an address with a path ({@code mailto:} has none). The
     *                                       failure does not quote it: a login redirect can carry a one-time code.
     */
    public URI resolve(String reference) {
        return resolved(reference)
                .orElseThrow(() -> new LibrusException.ProtocolError("Librus sent an address that cannot be read"));
    }

    private Optional<URI> resolved(String reference) {
        try {
            return Optional.of(uri.resolve(reference)).filter(address -> !address.isOpaque());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    public boolean looksLikeJson() {
        String trimmed = body.stripLeading();
        return trimmed.startsWith("{") || trimmed.startsWith("[");
    }
}
