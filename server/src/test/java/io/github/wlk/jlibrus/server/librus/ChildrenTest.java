package io.github.wlk.jlibrus.server.librus;

import jakarta.ws.rs.NotFoundException;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChildrenTest {

    private final Children children = new Children(List.of(
            new AccountSettings(1, "9999999u", "p", "Zosia"),
            new AccountSettings(2, "1111111u", "p", null),
            new AccountSettings(3, "5555555u", "p", "Ala")), new OfflineSettings());

    @Test
    void childrenKeepTheirConfigurationOrder() {
        assertThat(children.ids()).containsExactly("9999999u", "1111111u", "5555555u");
    }

    @Test
    void labelIsOptionalAndAnUnknownChildIsNotFound() {
        assertThat(children.label("9999999u")).contains("Zosia");
        assertThat(children.label("1111111u")).isEmpty();
        assertThat(children.label("0000000u")).isEmpty();
        assertThat(children.account("5555555u")).isNotNull();
        assertThatThrownBy(() -> children.account("0000000u")).isInstanceOf(NotFoundException.class);
    }

    @Test
    void aRequestedChildIsTheConfiguredOneAndAnUnknownChildIsNotFound() {
        String requested = new String("1111111u".toCharArray());

        assertThat(children.known(requested)).isEqualTo("1111111u").isSameAs(children.ids().get(1));
        assertThatThrownBy(() -> children.known("0000000u")).isInstanceOf(NotFoundException.class)
                .hasMessage("Unknown child");
    }

    @Test
    void noAccountsConfiguredMeansNoChildren() {
        assertThat(new Children(List.of(), new OfflineSettings()).ids()).isEmpty();
    }

    /** Points every Librus host at a closed local port; nothing here talks to Librus. */
    private static final class OfflineSettings implements LibrusSettings {

        @Override
        public Optional<String> endpointOverride() {
            return Optional.of("http://127.0.0.1:9");
        }

        @Override
        public Optional<String> userAgent() {
            return Optional.of("jlibrus-test");
        }

        @Override
        public Duration requestTimeout() {
            return Duration.ofSeconds(1);
        }

        @Override
        public String timezone() {
            return "Europe/Warsaw";
        }

        @Override
        public double gradePlus() {
            return 0.5;
        }

        @Override
        public double gradeMinus() {
            return 0.25;
        }
    }
}
