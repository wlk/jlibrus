package io.github.wlk.jlibrus.server.domain;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DashboardLayoutTest {

    @Test
    void everyChildTogetherUntilChosen() {
        assertThat(DashboardLayout.DEFAULT).isEqualTo(DashboardLayout.COMBINED);
    }

    @Test
    void parsesTheCodesTheWebAppSendsIgnoringCaseAndBlanks() {
        assertThat(DashboardLayout.parse("per_child")).isEqualTo(DashboardLayout.PER_CHILD);
        assertThat(DashboardLayout.parse(" COMBINED ")).isEqualTo(DashboardLayout.COMBINED);
    }

    @Test
    void refusesAnyOtherLayout() {
        assertThatThrownBy(() -> DashboardLayout.parse("split")).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Unknown dashboard layout: split");
        assertThatThrownBy(() -> DashboardLayout.parse(null)).isInstanceOf(IllegalArgumentException.class)
                .hasMessage("Dashboard layout is required");
    }

    @Test
    void decodesAStoredValueOrNothing() {
        assertThat(DashboardLayout.decode("combined")).contains(DashboardLayout.COMBINED);
        assertThat(DashboardLayout.decode("per-child")).isEmpty();
    }

    @Test
    void codeIsWhatTheWebAppUses() {
        assertThat(DashboardLayout.COMBINED.code()).isEqualTo("combined");
        assertThat(DashboardLayout.PER_CHILD.code()).isEqualTo("per_child");
    }
}
