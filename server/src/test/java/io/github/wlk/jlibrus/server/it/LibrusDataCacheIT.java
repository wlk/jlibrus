package io.github.wlk.jlibrus.server.it;

import io.github.wlk.jlibrus.client.model.TimetableEntry;
import io.github.wlk.jlibrus.server.domain.student.Directory;
import io.github.wlk.jlibrus.server.domain.student.StudentRecords;
import io.github.wlk.jlibrus.server.librus.Children;
import io.github.wlk.jlibrus.server.librus.LibrusData;
import io.github.wlk.jlibrus.server.service.ChildService;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Cached data is forgotten for one child at a time; the other children keep their copy. */
@QuarkusTest
@QuarkusTestResource(MockLibrusResource.class)
class LibrusDataCacheIT {

    @Inject
    LibrusData data;

    @Inject
    Children children;

    @Inject
    ChildService childService;

    @AfterEach
    void clear() {
        data.forgetEverything();
    }

    @Test
    void forgettingTheDirectoryReloadsOnlyThatChild() {
        List<String> ids = children.ids();
        assertThat(ids).hasSizeGreaterThanOrEqualTo(2);
        String first = ids.get(0);
        String second = ids.get(1);
        Directory firstBefore = data.directory(first);
        Directory secondBefore = data.directory(second);
        assertThat(data.directory(first)).isSameAs(firstBefore);

        data.forgetDirectory(first);

        assertThat(data.directory(first)).isNotSameAs(firstBefore);
        assertThat(data.directory(second)).isSameAs(secondBefore);
    }

    @Test
    void markingAnAnnouncementReadReloadsOnlyThatChildsRecords() {
        String first = children.ids().get(0);
        String second = children.ids().get(1);
        LocalDate monday = LocalDate.of(2026, 11, 23);
        StudentRecords firstBefore = data.records(first);
        StudentRecords secondBefore = data.records(second);
        List<TimetableEntry> weekBefore = data.timetable(first, monday);

        childService.markAnnouncementRead(first, firstBefore.announcements().getFirst().id());

        assertThat(data.records(first)).isNotSameAs(firstBefore);
        assertThat(data.records(second)).isSameAs(secondBefore);
        assertThat(data.timetable(first, monday)).isSameAs(weekBefore);
    }
}
