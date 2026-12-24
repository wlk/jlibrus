package io.github.wlk.jlibrus.server.domain.student;

import io.github.wlk.jlibrus.server.domain.student.DirectoryGap.Kind;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

class DirectoryReloadTest {

    private static final Instant NOON = Instant.parse("2026-11-23T12:00:00Z");
    private static final DirectoryGap GONE = new DirectoryGap(Kind.PERSON, 77);
    private static final DirectoryGap NEW = new DirectoryGap(Kind.GRADE_CATEGORY, 77);

    private final DirectoryReload last = new DirectoryReload(NOON, Set.of(GONE));

    @Test
    void firstGapIsWorthAReload() {
        assertThat(DirectoryReload.NONE.anotherMayHelp(Set.of(GONE), NOON)).isTrue();
    }

    @Test
    void withoutGapsNothingIsReloaded() {
        assertThat(DirectoryReload.NONE.anotherMayHelp(Set.of(), NOON)).isFalse();
        assertThat(last.anotherMayHelp(Set.of(), NOON.plus(Duration.ofDays(1)))).isFalse();
    }

    @Test
    void gapTheLastReloadLeftOpenWaitsAnHour() {
        assertThat(last.anotherMayHelp(Set.of(GONE), NOON.plusSeconds(1))).isFalse();
        assertThat(last.anotherMayHelp(Set.of(GONE), NOON.plus(DirectoryReload.RETRY))).isFalse();
        assertThat(last.anotherMayHelp(Set.of(GONE), NOON.plus(DirectoryReload.RETRY).plusMillis(1))).isTrue();
    }

    /** An entry is written once, so a name that a reload can bring must not wait for one that no reload brings. */
    @Test
    void newGapDoesNotWaitForAnOldOne() {
        assertThat(last.anotherMayHelp(Set.of(GONE, NEW), NOON.plusSeconds(1))).isTrue();
        assertThat(last.anotherMayHelp(Set.of(NEW), NOON.plusSeconds(1))).isTrue();
    }
}
