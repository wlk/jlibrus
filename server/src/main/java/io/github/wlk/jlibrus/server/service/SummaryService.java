package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.server.config.AppContext;
import io.github.wlk.jlibrus.server.domain.Subscription;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import io.github.wlk.jlibrus.server.domain.account.LibrusFailures;
import io.github.wlk.jlibrus.server.domain.agenda.AgendaItem;
import io.github.wlk.jlibrus.server.domain.summary.Frequency;
import io.github.wlk.jlibrus.server.domain.summary.Summary;
import io.github.wlk.jlibrus.server.domain.summary.SummaryBuilder;
import io.github.wlk.jlibrus.server.domain.summary.SummaryRenderer;
import io.github.wlk.jlibrus.server.domain.summary.SummaryRun;
import io.github.wlk.jlibrus.server.domain.summary.SummaryWindow;
import io.github.wlk.jlibrus.server.persistence.DispatchRepository;
import io.github.wlk.jlibrus.server.persistence.SettingRepository;
import io.github.wlk.jlibrus.server.persistence.SubscriptionRepository;
import io.github.wlk.jlibrus.server.persistence.TimelineRepository;
import io.quarkus.mailer.Mail;
import io.quarkus.mailer.Mailer;
import io.quarkus.scheduler.Scheduled;
import io.quarkus.scheduler.ScheduledExecution;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import org.jboss.logging.Logger;

import java.time.Instant;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Builds and mails daily/weekly/monthly summaries.
 * <ul>
 *   <li>Each (subscription, frequency, period) is claimed in the database before sending, so a repeated tick or a
 *   restart does not mail twice. A failed send releases the claim, so a send that fails after the mail server
 *   accepted the message is mailed again by the retry. A claim that is neither sent nor released (the server
 *   stopped between the two, or the release itself failed) is not retried: that subscriber misses the period.</li>
 *   <li>A run is stored before it sends anything, and a run that is not finished is attempted again every
 *   {@code summary.retry-interval} (see {@link SummaryRun}), also after a restart: while Librus data is incomplete
 *   it sends nothing and each retry moves it to the retry instant within its period, so it includes what the
 *   outage held back; once it delivered, its window is fixed and only subscribers whose delivery failed are
 *   mailed, with the data the others got. After {@link SummaryRun#MAX_ATTEMPTS} it sends what it has and
 *   stops.</li>
 *   <li>"New" starts where the previous run of the same frequency ended. That end moves as soon as a run serves
 *   its first subscriber, so the next run never repeats its entries, even when it starts before a retry
 *   finished. A run that serves nobody although subscribers want it (everyone was already served for its
 *   period) leaves the end where it was, so its entries go to the next run; with no subscribers at all the end
 *   moves, so a later subscriber is not sent what came before.</li>
 * </ul>
 */
@ApplicationScoped
public class SummaryService {

    private static final Logger LOG = Logger.getLogger(SummaryService.class);

    private final SubscriptionRepository subscriptions;
    private final DispatchRepository dispatches;
    private final TimelineRepository timeline;
    private final SettingRepository settings;
    private final ChildService childService;
    private final SyncService sync;
    private final Mailer mailer;
    private final AppContext context;
    /** Data a run sent with, kept for its retries; read and written only under this object's lock. */
    private final Map<Frequency, Gathered> sentWith = new EnumMap<>(Frequency.class);

    private enum Delivery { SENT, NOTHING_NEW, FAILED }

    private record Deliveries(int sent, int failed) {
    }

    private record Gathered(SummaryRun run, Context data) {
    }

    @Inject
    public SummaryService(SubscriptionRepository subscriptions, DispatchRepository dispatches, TimelineRepository timeline,
                          SettingRepository settings, ChildService childService, SyncService sync, Mailer mailer,
                          AppContext context) {
        this.subscriptions = subscriptions;
        this.dispatches = dispatches;
        this.timeline = timeline;
        this.settings = settings;
        this.childService = childService;
        this.sync = sync;
        this.mailer = mailer;
        this.context = context;
    }

    @Scheduled(cron = "${summary.daily-cron:0 0 18 * * ?}", timeZone = "${librus.timezone:Europe/Warsaw}")
    void daily(ScheduledExecution execution) {
        sendDue(Frequency.DAILY, execution.getScheduledFireTime(), false);
    }

    @Scheduled(cron = "${summary.weekly-cron:0 0 18 ? * SUN}", timeZone = "${librus.timezone:Europe/Warsaw}")
    void weekly(ScheduledExecution execution) {
        sendDue(Frequency.WEEKLY, execution.getScheduledFireTime(), false);
    }

    @Scheduled(cron = "${summary.monthly-cron:0 0 18 L * ?}", timeZone = "${librus.timezone:Europe/Warsaw}")
    void monthly(ScheduledExecution execution) {
        sendDue(Frequency.MONTHLY, execution.getScheduledFireTime(), false);
    }

    /** Attempts every stored, unfinished run once more; one frequency failing does not hold up the others. */
    @Scheduled(every = "${summary.retry-interval:30m}", delayed = "5m",
            concurrentExecution = Scheduled.ConcurrentExecution.SKIP)
    public void retryPending() {
        for (Frequency frequency : Frequency.values()) {
            try {
                retry(frequency);
            } catch (RuntimeException e) {
                LOG.errorf(e, "%s summary retry failed", frequency);
            }
        }
    }

    /**
     * A run that has not delivered syncs first and then moves to the instant after that sync, so its window
     * holds what the sync just noticed (typically what an outage held back).
     */
    private synchronized void retry(Frequency frequency) {
        pending(frequency).ifPresent(run -> {
            if (run.delivered()) {
                attempt(run.retried(), this::syncDegraded);
                return;
            }
            boolean degraded = syncDegraded();
            attempt(run.retriedAt(context.clock().instant(), context.zone()), () -> degraded);
        });
    }

    /**
     * Syncs; a sync that could not run at all leaves the data incomplete as well, so the attempt is counted and the
     * run still ends. Another sync running is expected; anything else is a fault and is logged with its stack trace.
     */
    private boolean syncDegraded() {
        return LibrusFallback.read(LOG, "Sync for summaries could not run",
                () -> sync.syncAll().stream().anyMatch(SyncService.Result::transientFailure), e -> true, e -> true);
    }

    /** Sends the summary of {@code frequency} now, in a single attempt; returns how many were mailed. */
    public int sendDue(Frequency frequency) {
        return sendDue(frequency, context.clock().instant(), true);
    }

    /**
     * Starts the run of {@code frequency} fired {@code at}, replacing an unfinished earlier one. With
     * {@code singleAttempt} (a manual run) it sends whatever data is available and is not retried.
     */
    public synchronized int sendDue(Frequency frequency, Instant at, boolean singleAttempt) {
        pending(frequency).ifPresent(this::logSuperseded);
        Instant until = until(frequency).orElse(null);
        return attempt(singleAttempt
                ? SummaryRun.once(frequency, at, context.zone(), until)
                : SummaryRun.scheduled(frequency, at, context.zone(), until), this::syncDegraded);
    }

    /** Stores the run, then attempts it; a last attempt that throws ends the run instead of leaving it stored. */
    private int attempt(SummaryRun run, BooleanSupplier syncDegraded) {
        settings.put(runKey(run.frequency()), run.encode());
        try {
            return attemptStored(run, syncDegraded);
        } catch (RuntimeException e) {
            if (run.afterError() == SummaryRun.Outcome.INCOMPLETE) {
                LOG.errorf("%s summaries for %s: attempt %d failed (%s); giving up, this period is not mailed",
                        run.frequency(), run.window(context.zone()).periodKey(), run.attempt(), e.getMessage());
                forget(run.frequency());
            }
            throw e;
        }
    }

    private int attemptStored(SummaryRun run, BooleanSupplier syncDegraded) {
        SummaryWindow window = run.window(context.zone());
        Context data = dataFor(run, window, syncDegraded);
        if (run.postponedBy(data.degraded())) {
            LOG.warnf("%s summaries for %s postponed: Librus data incomplete, will retry", run.frequency(),
                    window.periodKey());
            return 0;
        }
        SummaryRun delivering = run.delivering();
        settings.put(runKey(run.frequency()), delivering.encode());
        Deliveries deliveries = deliverDue(run.frequency(), window, data);
        finish(delivering, window, data, deliveries);
        return deliveries.sent();
    }

    private void finish(SummaryRun run, SummaryWindow window, Context data, Deliveries deliveries) {
        Frequency frequency = run.frequency();
        switch (run.afterDelivery(deliveries.failed())) {
            case RETRY -> {
                sentWith.put(frequency, new Gathered(run, data));
                LOG.warnf("%s summaries for %s: %d sent, %d failed (attempt %d); will retry", frequency,
                        window.periodKey(), deliveries.sent(), deliveries.failed(), run.attempt());
                return;
            }
            case INCOMPLETE -> LOG.errorf("%s summaries for %s: %d sent, %d failed on the last attempt; "
                    + "those subscribers miss this period", frequency, window.periodKey(), deliveries.sent(),
                    deliveries.failed());
            case DONE -> LOG.infof("%s summaries for %s: %d sent", frequency, window.periodKey(), deliveries.sent());
        }
        forget(frequency);
    }

    private void forget(Frequency frequency) {
        settings.remove(runKey(frequency));
        sentWith.remove(frequency);
    }

    private void logSuperseded(SummaryRun earlier) {
        LOG.warnf("%s summaries for %s replaced by a new run (attempts made: %d); subscribers it had not reached "
                        + "are mailed only by the new run", earlier.frequency(), earlier.window(context.zone()).periodKey(),
                earlier.attempt());
    }

    /** A retry of a run that already sent reuses its data, so every subscriber gets the same summary. */
    private Context dataFor(SummaryRun run, SummaryWindow window, BooleanSupplier syncDegraded) {
        Gathered gathered = sentWith.get(run.frequency());
        if (gathered != null && gathered.run().isSameRunAs(run)) {
            return gathered.data();
        }
        boolean degraded = syncDegraded.getAsBoolean();
        Context data = gather(window);
        return degraded ? data.asDegraded() : data;
    }

    private Optional<SummaryRun> pending(Frequency frequency) {
        return readable(runKey(frequency), value -> SummaryRun.decode(frequency, value),
                "an unfinished run, if there was one, is not retried");
    }

    private Optional<Instant> until(Frequency frequency) {
        return readable(untilKey(frequency), SummaryRun::decodeInstant,
                "the next summary covers one period only, so entries noticed before it may never be mailed");
    }

    /** A stored value that cannot be read is dropped and reads as absent, so it cannot stop a frequency for good. */
    private <T> Optional<T> readable(String key, Function<String, Optional<T>> decode, String consequence) {
        Optional<String> stored = settings.get(key);
        Optional<T> value = stored.flatMap(decode);
        if (stored.isPresent() && value.isEmpty()) {
            LOG.warnf("Dropping unreadable stored setting %s (%s): %s", key, consequence, stored.get());
            settings.remove(key);
        }
        return value;
    }

    /** Advances for the first claimed subscriber; if that fails the claim is given back, so a retry serves them. */
    private void advanceOrRelease(Subscription claimed, Frequency frequency, SummaryWindow window) {
        try {
            advanceUntil(frequency, window);
        } catch (RuntimeException e) {
            releaseAfter(e, claimed, frequency, window);
            throw e;
        }
    }

    /** A release that fails as well (same database) must not replace the error that caused it. */
    private void releaseAfter(RuntimeException cause, Subscription claimed, Frequency frequency, SummaryWindow window) {
        try {
            dispatches.release(claimed.id(), frequency, window.periodKey());
        } catch (RuntimeException releaseFailure) {
            LOG.errorf(releaseFailure, "Claim of subscription %s for %s could not be given back; it misses this period",
                    claimed.id(), window.periodKey());
            cause.addSuppressed(releaseFailure);
        }
    }

    /** Moves the end of "new" to the end of this window, once it is certain that someone is served with it. */
    private void advanceUntil(Frequency frequency, SummaryWindow window) {
        settings.put(untilKey(frequency), window.advance(until(frequency).orElse(null)).toString());
    }

    private Deliveries deliverDue(Frequency frequency, SummaryWindow window, Context data) {
        int sent = 0;
        int failed = 0;
        List<Subscription> wanting = subscriptions.findWanting(frequency);
        boolean advanced = wanting.isEmpty();
        if (advanced) {
            // nobody to serve: nothing is held back for anyone, so a later subscriber starts from here
            advanceUntil(frequency, window);
        }
        for (Subscription subscription : wanting) {
            if (dispatches.claim(subscription.id(), frequency, window.periodKey(), context.clock().instant())) {
                if (!advanced) {
                    advanceOrRelease(subscription, frequency, window);
                    advanced = true;
                }
                Delivery delivery = deliver(subscription, frequency, window, data);
                sent += delivery == Delivery.SENT ? 1 : 0;
                failed += delivery == Delivery.FAILED ? 1 : 0;
            }
        }
        return new Deliveries(sent, failed);
    }

    private static String untilKey(Frequency frequency) {
        return settingKey(frequency, "until");
    }

    private static String runKey(Frequency frequency) {
        return settingKey(frequency, "run");
    }

    private static String settingKey(Frequency frequency, String name) {
        return "summary." + frequency.name().toLowerCase(Locale.ROOT) + "." + name;
    }

    private Delivery deliver(Subscription subscription, Frequency frequency, SummaryWindow window, Context data) {
        try {
            Summary summary = build(subscription, frequency, window, data);
            if (summary.isEmpty()) {
                return Delivery.NOTHING_NEW;
            }
            send(subscription, summary);
            return Delivery.SENT;
        } catch (RuntimeException e) {
            dispatches.release(subscription.id(), frequency, window.periodKey());
            LOG.errorf(e, "Summary to subscription %s failed", subscription.id());
            return Delivery.FAILED;
        }
    }

    /** Sends the summary right now, ignoring the once-per-period rule (the "send now" button). */
    public Summary sendNow(Subscription subscription, Frequency frequency) {
        Summary summary = preview(subscription, frequency);
        send(subscription, summary);
        return summary;
    }

    public Summary preview(Subscription subscription, Frequency frequency) {
        SummaryWindow window = SummaryWindow.of(frequency, context.now());
        return build(subscription, frequency, window, gather(window));
    }

    /** The data a run sends with, kept unchanged for its retries; {@code names} keeps the children's order. */
    private record Context(Map<String, String> names, List<TimelineEntry> news, Map<String, List<AgendaItem>> agendas,
                           boolean degraded) {
        Context {
            names = Collections.unmodifiableMap(new LinkedHashMap<>(names));
            news = List.copyOf(news);
            agendas = Map.copyOf(agendas);
        }

        Context asDegraded() {
            return new Context(names, news, agendas, true);
        }
    }

    /** One child's agenda for a summary; {@code degraded} when it may miss items that a later read would find. */
    private record AgendaRead(String childId, List<AgendaItem> items, boolean degraded) {
    }

    private Context gather(SummaryWindow window) {
        Map<String, String> names = childService.names();
        List<TimelineEntry> news = timeline.findNoticed(window.newSince(), window.newUntil()).stream()
                .filter(e -> context.modules().shows(e.type())).toList();
        List<AgendaRead> reads = names.keySet().stream().map(id -> agenda(id, window)).toList();
        Map<String, List<AgendaItem>> agendas = reads.stream()
                .collect(Collectors.toUnmodifiableMap(AgendaRead::childId, AgendaRead::items));
        return new Context(names, news, agendas, reads.stream().anyMatch(AgendaRead::degraded));
    }

    /** A child whose agenda cannot be read gets none; the data is degraded unless the failure lasts. */
    private AgendaRead agenda(String id, SummaryWindow window) {
        return LibrusFallback.read(LOG, "Agenda of " + id + " unavailable for summary",
                () -> new AgendaRead(id, childService.agenda(id, window.upcomingFrom(), window.upcomingTo()), false),
                e -> new AgendaRead(id, List.of(), LibrusFailures.isTransient(e)),
                e -> new AgendaRead(id, List.of(), true));
    }

    private Summary build(Subscription subscription, Frequency frequency, SummaryWindow window, Context data) {
        return SummaryBuilder.build(subscription, frequency, window, context.locale(), data.names(), data.news(),
                data.agendas());
    }

    private void send(Subscription subscription, Summary summary) {
        mailer.send(Mail.withHtml(subscription.email().value(), SummaryRenderer.subject(summary), SummaryRenderer.html(summary))
                .setText(SummaryRenderer.text(summary)));
    }
}
