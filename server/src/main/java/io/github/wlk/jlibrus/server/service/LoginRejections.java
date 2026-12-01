package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.server.domain.account.RejectedLogin;
import io.github.wlk.jlibrus.server.persistence.SettingRepository;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.eclipse.microprofile.config.inject.ConfigProperty;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;

/**
 * Per child, the run of syncs that found its Librus login rejected ({@link RejectedLogin}). Kept in the database so
 * a restart does not start it over. Only {@link SyncService} records, one child at a time.
 */
@ApplicationScoped
public class LoginRejections {

    /** Syncs this many intervals apart (some skipped or slow) still continue a run; a longer gap is downtime. */
    static final int GAP_IN_SYNC_INTERVALS = 4;

    private final SettingRepository settings;
    private final Duration maxGap;

    @Inject
    public LoginRejections(SettingRepository settings,
                           @ConfigProperty(name = "sync.interval", defaultValue = "15m") Duration syncInterval) {
        this.settings = settings;
        this.maxGap = syncInterval.multipliedBy(GAP_IN_SYNC_INTERVALS);
    }

    /** The child's current run of rejected logins, if its latest syncs were all rejected at login. */
    public Optional<RejectedLogin> of(String childId) {
        return settings.get(key(childId)).flatMap(RejectedLogin::decode);
    }

    /** How long syncs have seen the child's login rejected, as of {@code now} (see {@link RejectedLogin#lengthAsOf}). */
    public Duration rejectedFor(String childId, Instant now) {
        return of(childId).map(run -> run.lengthAsOf(now, maxGap)).orElse(Duration.ZERO);
    }

    /** Records a sync of the child at {@code now} that found its login {@code rejected} or not. */
    void record(String childId, boolean rejected, Instant now) {
        RejectedLogin.after(of(childId), rejected, now, maxGap).ifPresentOrElse(
                run -> settings.put(key(childId), run.encode()), () -> settings.remove(key(childId)));
    }

    private static String key(String childId) {
        return "login." + childId + ".rejected";
    }
}
