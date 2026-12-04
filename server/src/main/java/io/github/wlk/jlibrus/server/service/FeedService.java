package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.server.config.AppContext;
import io.github.wlk.jlibrus.server.domain.CalendarFeed;
import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.SecretTokens;
import io.github.wlk.jlibrus.server.domain.agenda.AgendaItem;
import io.github.wlk.jlibrus.server.domain.agenda.FeedSources;
import io.github.wlk.jlibrus.server.domain.agenda.FeedSources.Failed;
import io.github.wlk.jlibrus.server.domain.agenda.FeedSources.Read;
import io.github.wlk.jlibrus.server.domain.agenda.FeedSources.Source;
import io.github.wlk.jlibrus.server.domain.ical.CalendarItem;
import io.github.wlk.jlibrus.server.domain.ical.ICalendarWriter;
import io.github.wlk.jlibrus.server.persistence.CalendarFeedRepository;
import io.quarkus.runtime.Startup;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;
import jakarta.ws.rs.NotFoundException;
import org.eclipse.microprofile.config.inject.ConfigProperty;
import org.jboss.logging.Logger;

import java.time.Duration;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/** iCalendar feeds: CRUD, token rotation and rendering for the public, token-protected URL. */
@ApplicationScoped
public class FeedService {

    private static final Logger LOG = Logger.getLogger(FeedService.class);
    static final int DAYS_BACK = 30;
    static final int DAYS_AHEAD = 180;
    /** The only failure text a public (token-only) feed request ever sees. */
    static final String UNAVAILABLE = "Calendar temporarily unavailable";

    private final CalendarFeedRepository feeds;
    private final ChildService childService;
    private final AppContext context;
    private final LoginRejections rejections;
    private final Duration leaveOutAfter;
    private final Map<String, Drawn> lastGood = new ConcurrentHashMap<>();

    /** A calendar and the feed it was drawn for; it stands in only for a feed that still draws the same. */
    private record Drawn(CalendarFeed feed, String ics) {
    }

    @Inject
    public FeedService(CalendarFeedRepository feeds, ChildService childService, AppContext context,
                       LoginRejections rejections,
                       @ConfigProperty(name = "feed.leave-out-after", defaultValue = "PT24H") Duration leaveOutAfter) {
        this.feeds = feeds;
        this.childService = childService;
        this.context = context;
        this.rejections = rejections;
        this.leaveOutAfter = leaveOutAfter;
    }

    /** First start: one feed with every child and every calendar type except daily lessons. */
    @Startup
    void createDefault() {
        if (feeds.findAll().isEmpty()) {
            Set<EntryType> types = EnumSet.copyOf(EntryType.calendarTypes());
            types.remove(EntryType.LESSON);
            feeds.save(new CalendarFeed(UUID.randomUUID().toString(), "Librus", SecretTokens.newToken(), Set.of(), types,
                    context.clock().instant()));
            LOG.info("Created default calendar feed");
        }
    }

    public List<CalendarFeed> list() {
        return feeds.findAll();
    }

    public CalendarFeed create(String name, Set<String> childIds, Set<EntryType> types) {
        return feeds.save(new CalendarFeed(UUID.randomUUID().toString(), name, SecretTokens.newToken(), childIds,
                calendarOnly(types), context.clock().instant()));
    }

    public CalendarFeed update(String id, String name, Set<String> childIds, Set<EntryType> types) {
        CalendarFeed current = get(id);
        // a saved feed starts without a last good copy, also when it is saved back to an earlier selection
        lastGood.remove(id);
        Set<EntryType> kept = context.modules().keepingHidden(types, current.types());
        return feeds.save(new CalendarFeed(id, name, current.token(), childIds, calendarOnly(kept), current.createdAt()));
    }

    /** Invalidates the old URL immediately; subscribers must use the new one. */
    public CalendarFeed resetToken(String id) {
        return feeds.save(get(id).withToken(SecretTokens.newToken()));
    }

    public void delete(String id) {
        lastGood.remove(id);
        if (!feeds.delete(id)) {
            throw new NotFoundException("Unknown feed");
        }
    }

    public CalendarFeed get(String id) {
        return feeds.findById(id).orElseThrow(() -> new NotFoundException("Unknown feed"));
    }

    /**
     * The .ics text of the feed with this token, or empty when the token is unknown. When Librus cannot be read
     * the last good rendering is served; without one the call fails - calendar apps must never receive an empty
     * calendar, which would make them delete every event.
     */
    public Optional<String> render(String token) {
        if (!SecretTokens.looksValid(token)) {
            return Optional.empty();
        }
        return feeds.findByToken(token).filter(f -> SecretTokens.matches(f.token(), token)).map(this::renderOrLastGood);
    }

    private String renderOrLastGood(CalendarFeed feed) {
        try {
            String ics = render(feed);
            lastGood.put(feed.id(), new Drawn(feed, ics));
            return ics;
        } catch (LibrusException e) {
            String previous = Optional.ofNullable(lastGood.get(feed.id()))
                    .filter(drawn -> feed.drawsLike(drawn.feed())).map(Drawn::ics).orElse(null);
            if (previous == null) {
                // the feed URL is public (token only): details stay in the log, never in the answer
                LOG.warnf("Feed %s unavailable: %s", feed.id(), e.getMessage());
                throw new LibrusException.ServiceUnavailable(UNAVAILABLE, e);
            }
            LOG.warnf("Feed %s served from last good copy: %s", feed.id(), e.getMessage());
            return previous;
        }
    }

    /** Draws the feed from the children {@link FeedSources#usable} allows; otherwise fails like Librus did. */
    private String render(CalendarFeed feed) {
        List<Source> sources = childService.ids().stream().filter(feed::includesChild).map(this::source).toList();
        List<Read> usable = FeedSources.usable(sources)
                .orElseThrow(() -> new LibrusException.ServiceUnavailable("children failing: " + failing(sources)));
        boolean several = sources.size() > 1;
        List<CalendarItem> items = usable.stream().flatMap(read -> read.items().stream()
                        .filter(i -> feed.types().contains(i.type()))
                        .map(i -> toCalendarItem(i, several ? read.name() : null)))
                .toList();
        return new ICalendarWriter(context.zone(), context.clock()::instant).write(feed.name(), items);
    }

    /**
     * One included child's name and agenda. The name is read with the agenda: a child whose name cannot be read
     * fails like one whose agenda cannot, so a public feed never shows a child by its login. An agenda read while
     * Librus refused one of its modules is not used either (see {@link FeedSources#incomplete}).
     */
    private Source source(String childId) {
        LocalDate from = context.today().minusDays(DAYS_BACK);
        LocalDate to = context.today().plusDays(DAYS_AHEAD);
        try {
            Read read = new Read(childId, childService.child(childId).name(), childService.agenda(childId, from, to));
            return childService.calendarIncomplete(childId, from, to) ? FeedSources.incomplete(childId) : read;
        } catch (LibrusException e) {
            LOG.warnf("Calendar feeds cannot read %s: %s", childId, e.getMessage());
            return FeedSources.failed(childId, e, rejectedFor(childId), leaveOutAfter);
        } catch (RuntimeException e) {
            LOG.errorf(e, "Calendar feeds cannot read %s: unexpected error", childId);
            return FeedSources.unexpected(childId, e);
        }
    }

    /** How long syncs have seen the login rejected; unknown counts as not at all, which keeps the child in. */
    private Duration rejectedFor(String childId) {
        try {
            return rejections.rejectedFor(childId, context.clock().instant());
        } catch (RuntimeException e) {
            LOG.errorf(e, "Cannot read whether the login of %s was rejected", childId);
            return Duration.ZERO;
        }
    }

    /** Which children failed, for the server log only (see {@link #renderOrLastGood}). */
    private static String failing(List<Source> sources) {
        return sources.stream().filter(Failed.class::isInstance).map(Failed.class::cast)
                .map(failed -> failed.childId() + " (" + failed.reason() + ")").collect(Collectors.joining(", "));
    }

    static CalendarItem toCalendarItem(AgendaItem item, String childName) {
        String summary = childName == null ? item.title() : childName + ": " + item.title();
        return new CalendarItem(item.uid(), summary, item.detail(), item.location(), item.type().name(), item.when());
    }

    private static Set<EntryType> calendarOnly(Set<EntryType> types) {
        Set<EntryType> result = EnumSet.noneOf(EntryType.class);
        types.stream().filter(EntryType::isCalendar).forEach(result::add);
        if (result.isEmpty()) {
            throw new IllegalArgumentException("Choose at least one calendar entry type");
        }
        return result;
    }
}
