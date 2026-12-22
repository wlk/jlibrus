package io.github.wlk.jlibrus.client;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.wlk.jlibrus.client.model.DescriptiveGrade;
import io.github.wlk.jlibrus.client.parse.ExtraParser;
import io.github.wlk.jlibrus.client.parse.Json;
import io.github.wlk.jlibrus.client.session.Gateway;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

/**
 * Reads both descriptive grading systems. The classic one needs the school-wide skill list (large), so it is
 * fetched only when there are grades; the newer one is a POST keyed by the child's identifier, looked up once.
 */
final class DescriptiveGradesReader {

    private final Gateway gateway;
    private final AtomicReference<Optional<String>> studentIdentifier = new AtomicReference<>();

    DescriptiveGradesReader(Gateway gateway) {
        this.gateway = gateway;
    }

    List<DescriptiveGrade> read() {
        return Stream.concat(classicDescriptiveGrades().stream(), partialGrades().stream()).toList();
    }

    private List<DescriptiveGrade> classicDescriptiveGrades() {
        JsonNode grades = gateway.getOrMissing("DescriptiveGrades");
        if (grades.path("Grades").isEmpty()) {
            return List.of();
        }
        Map<Long, String> skills =
                ExtraParser.namesById(gateway.getOrMissing("DescriptiveGrades/Skills"), "Skills", "Name");
        Map<Long, String> comments =
                ExtraParser.namesById(gateway.getOrMissing("DescriptiveGrades/Comments"), "Comments", "Text");
        return ExtraParser.descriptiveGrades(grades, skills, comments);
    }

    private List<DescriptiveGrade> partialGrades() {
        Optional<String> student = studentIdentifier();
        if (student.isEmpty()) {
            return List.of();
        }
        JsonNode root = Json.orMissing(() ->
                gateway.postForJson("Auth/DescriptiveGradingSystem/PartialGrades/Student/" + student.get()));
        if (root.path("data").isEmpty()) {
            return List.of();
        }
        return ExtraParser.partialGrades(root, ExtraParser.subjectsByLid(gateway.getOrMissing("Auth/Subjects")));
    }

    /**
     * The child's identifier used by the newer services, empty when Librus has none. An answered lookup is kept for
     * the life of the account; a refused one is made again on the next read, because Librus may refuse one request
     * of a module that works (a proxy, a rate limiter, a deploy).
     */
    private Optional<String> studentIdentifier() {
        Optional<String> cached = studentIdentifier.get();
        if (cached != null) {
            return cached;
        }
        JsonNode tokenInfo = gateway.getOrMissing("Auth/TokenInfo");
        String user = tokenInfo.path("UserIdentifier").asText("");
        if (!Identifiers.isSafeId(user)) {
            return keptWhenAnswered(tokenInfo, Optional.empty());
        }
        JsonNode userInfo = gateway.getOrMissing("Auth/UserInfo/" + user);
        return keptWhenAnswered(userInfo,
                ExtraParser.studentIdentifier(userInfo).or(() -> Optional.of(user)).filter(Identifiers::isSafeId));
    }

    /** {@code found}, remembered for later reads unless the lookup behind it was refused. */
    private Optional<String> keptWhenAnswered(JsonNode answer, Optional<String> found) {
        if (!answer.isMissingNode()) {
            studentIdentifier.set(found);
        }
        return found;
    }
}
