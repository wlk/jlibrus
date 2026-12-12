package io.github.wlk.jlibrus.server.domain.account;

import io.github.wlk.jlibrus.client.LibrusException;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class LibrusFailuresTest {

    @Test
    void outageExpiredSessionAndUnreadableAnswerMayGoAwayByThemselves() {
        assertThat(LibrusFailures.isTransient(new LibrusException.ServiceUnavailable("down"))).isTrue();
        assertThat(LibrusFailures.isTransient(new LibrusException.SessionExpired("expired"))).isTrue();
        assertThat(LibrusFailures.isTransient(new LibrusException.ProtocolError("not JSON"))).isTrue();
        assertThat(LibrusFailures.isTransient(new LibrusException("anything else"))).isTrue();
    }

    @Test
    void rejectedLoginAndModuleWithoutAccessDoNotGoAwayByRetrying() {
        assertThat(LibrusFailures.isTransient(new LibrusException.InvalidCredentials("wrong password"))).isFalse();
        assertThat(LibrusFailures.isTransient(new LibrusException.CaptchaRequired("captcha"))).isFalse();
        assertThat(LibrusFailures.isTransient(new LibrusException.ModuleUnavailable("403"))).isFalse();
    }
}
