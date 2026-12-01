package io.github.wlk.jlibrus.server.domain.agenda;

import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.server.domain.agenda.FeedSources.Failed;
import io.github.wlk.jlibrus.server.domain.agenda.FeedSources.Read;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FeedSourcesTest {

    private static final Duration DAY = Duration.ofDays(1);
    private static final Duration WEEK = Duration.ofDays(7);
    private static final Read OLA = new Read("1234567u", "Ola", List.of());
    private static final Read JAN = new Read("7654321u", "Janek", List.of());
    private static final Failed ZOSIA_FOR_GOOD = new Failed("1111111u", false, "wrong password");
    private static final Failed JAN_FOR_NOW = new Failed("7654321u", true, "maintenance");

    @Test
    void everyChildReadIsDrawn() {
        assertThat(FeedSources.usable(List.of(OLA, JAN))).contains(List.of(OLA, JAN));
    }

    @Test
    void childFailingForGoodIsLeftOutWhileAnotherIsRead() {
        assertThat(FeedSources.usable(List.of(OLA, ZOSIA_FOR_GOOD))).contains(List.of(OLA));
    }

    @Test
    void temporaryFailureStopsTheWholeFeedSoNoEventsAreDeleted() {
        assertThat(FeedSources.usable(List.of(OLA, JAN_FOR_NOW))).isEmpty();
        assertThat(FeedSources.usable(List.of(JAN_FOR_NOW, ZOSIA_FOR_GOOD))).isEmpty();
    }

    @Test
    void feedWhoseEveryChildFailsForGoodIsNotDrawnEmpty() {
        assertThat(FeedSources.usable(List.of(ZOSIA_FOR_GOOD))).isEmpty();
    }

    @Test
    void onlyARejectedLoginOrCaptchaThatPersistedLeavesAChildOut() {
        assertThat(FeedSources.failed("x", new LibrusException.InvalidCredentials("wrong"), DAY, DAY))
                .isEqualTo(new Failed("x", false, "wrong"));
        assertThat(FeedSources.failed("x", new LibrusException.CaptchaRequired("captcha"), DAY, DAY).temporary())
                .isFalse();
        assertThat(FeedSources.failed("x", new LibrusException.ModuleUnavailable("403"), WEEK, DAY).temporary())
                .isTrue();
        assertThat(FeedSources.failed("x", new LibrusException.ServiceUnavailable("down"), WEEK, DAY).temporary())
                .isTrue();
    }

    @Test
    void rejectedLoginIsTemporaryUntilItPersisted() {
        Duration almostADay = DAY.minusSeconds(1);

        assertThat(FeedSources.failed("x", new LibrusException.InvalidCredentials("too many attempts"), almostADay, DAY)
                .temporary()).isTrue();
        assertThat(FeedSources.failed("x", new LibrusException.CaptchaRequired("captcha"), Duration.ZERO, DAY)
                .temporary()).isTrue();
    }

    @Test
    void agendaReadWhileAModuleWasRefusedStopsTheWholeFeed() {
        Failed incomplete = FeedSources.incomplete("x");

        assertThat(incomplete.childId()).isEqualTo("x");
        assertThat(incomplete.temporary()).isTrue();
        assertThat(FeedSources.usable(List.of(OLA, incomplete))).isEmpty();
    }

    @Test
    void unexpectedErrorIsTemporaryAndNamesOnlyItsKind() {
        assertThat(FeedSources.unexpected("x", new NumberFormatException("For input string: \"secret\"")))
                .isEqualTo(new Failed("x", true, "unexpected NumberFormatException"));
    }

    @Test
    void feedWithoutChildrenIsDrawnEmpty() {
        assertThat(FeedSources.usable(List.of())).contains(List.of());
    }
}
