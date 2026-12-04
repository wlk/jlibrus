package io.github.wlk.jlibrus.server.persistence;

import io.github.wlk.jlibrus.server.domain.EntryType;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/** Remembers every entry ever seen so summaries can report what is new, independent of Librus caches. */
@ApplicationScoped
public class TimelineRepository {

    private static final String COLUMNS =
            "child_id, entry_key, entry_type, title, detail, subject, author, occurs_on, added_at, noticed_at";

    /**
     * One placeholder per {@link EntryType}, so the statement is a constant; a type that is not asked for gets
     * {@link #NO_TYPE} in its slot.
     */
    private static final int TYPE_SLOTS = 17;
    private static final String NO_TYPE = "";
    private static final String RECENT = "SELECT " + COLUMNS + " FROM timeline_entry WHERE child_id = ? AND entry_type IN "
            + "(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ORDER BY noticed_at DESC, entry_key LIMIT ?";

    private final Jdbc jdbc;

    @Inject
    public TimelineRepository(Jdbc jdbc) {
        this.jdbc = jdbc;
    }

    /** Keys of every entry recorded for the child; empty before its first sync. */
    public Set<String> knownKeys(String childId) {
        return Set.copyOf(jdbc.query("SELECT entry_key FROM timeline_entry WHERE child_id = ?",
                s -> s.setString(1, childId), row -> row.getString(1)));
    }

    /**
     * Inserts the entries and returns how many rows were added. Callers pass only unknown entries; a key that is
     * stored already keeps its row and original noticed time.
     */
    public int insertNew(List<TimelineEntry> entries) {
        return jdbc.batch("INSERT INTO timeline_entry (" + COLUMNS + ") VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                + "ON CONFLICT (child_id, entry_key) DO NOTHING", entries, (s, e) -> {
            s.setString(1, e.childId());
            s.setString(2, e.key());
            s.setString(3, e.type().name());
            s.setString(4, e.title());
            s.setString(5, e.detail());
            s.setString(6, e.subject());
            s.setString(7, e.author());
            Columns.setDate(s, 8, e.occursOn());
            Columns.setInstant(s, 9, e.addedAt());
            Columns.setInstant(s, 10, e.noticedAt());
        });
    }

    /** Entries of every child and type noticed in {@code [from, to)}, newest first. */
    public List<TimelineEntry> findNoticed(Instant from, Instant to) {
        return jdbc.query("SELECT " + COLUMNS + " FROM timeline_entry WHERE noticed_at >= ? AND noticed_at < ? "
                + "ORDER BY noticed_at DESC, entry_key", s -> {
            Columns.setInstant(s, 1, from);
            Columns.setInstant(s, 2, to);
        }, this::map);
    }

    /** The child's newest {@code limit} entries of the given types, newest first. */
    public List<TimelineEntry> findRecent(String childId, Set<EntryType> types, int limit) {
        EntryType[] all = EntryType.values();
        return jdbc.query(RECENT, s -> {
            s.setString(1, childId);
            for (int slot = 0; slot < TYPE_SLOTS; slot++) {
                s.setString(slot + 2, types.contains(all[slot]) ? all[slot].name() : NO_TYPE);
            }
            s.setInt(TYPE_SLOTS + 2, limit);
        }, this::map);
    }

    private TimelineEntry map(ResultSet row) throws SQLException {
        return new TimelineEntry(
                row.getString("child_id"),
                row.getString("entry_key"),
                EntryType.valueOf(row.getString("entry_type")),
                row.getString("title"),
                row.getString("detail"),
                row.getString("subject"),
                row.getString("author"),
                Columns.getDate(row, "occurs_on"),
                Columns.getInstant(row, "added_at"),
                Columns.getInstant(row, "noticed_at"));
    }
}
