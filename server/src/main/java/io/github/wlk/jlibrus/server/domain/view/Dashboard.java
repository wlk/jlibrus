package io.github.wlk.jlibrus.server.domain.view;

import io.github.wlk.jlibrus.client.model.LuckyNumber;
import io.github.wlk.jlibrus.server.domain.TimelineEntry;

import java.time.LocalDate;
import java.util.List;

/**
 * The home screen of one child.
 *
 * @param lessonsDay     the day {@code lessons} are of: today while it has lessons ahead, else the next school day
 * @param luckyNumber    today's or the next one; null when none is published
 * @param unreadMessages null when unknown or when the messages module is switched off
 */
public record Dashboard(ChildView child, LocalDate today, LocalDate lessonsDay, List<RecordViews.LessonView> lessons,
                        List<RecordViews.AgendaView> upcoming, LuckyNumber luckyNumber, Integer unreadMessages,
                        List<TimelineEntry> recent) {
}
