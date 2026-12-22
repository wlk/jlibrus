package io.github.wlk.jlibrus.mock.fixtures;

import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.wlk.jlibrus.mock.MockLibrus;
import io.github.wlk.jlibrus.mock.MockState;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

/** Messages-module data: a few received messages relative to today, recipient groups and staff. */
public final class MessageFixtures {

    /** A received message of the fictional inbox. */
    public record Received(String id, long senderId, String topic, String text, LocalDateTime sentAt,
                           boolean attachment) {
    }

    private final LocalDate today;

    public MessageFixtures(LocalDate today) {
        this.today = today;
    }

    public List<Received> inbox() {
        return List.of(
                new Received("7003", 1001, "Zebranie z rodzicami",
                        "Szanowni Państwo,\nzapraszam na zebranie w przyszłym tygodniu o 17:00.\nPozdrawiam\nAnna Nowak",
                        today.atTime(7, 45), true),
                new Received("7002", 1005, "Wycieczka do muzeum",
                        "Proszę o zgody na wycieczkę do piątku.", today.minusDays(2).atTime(16, 20), false),
                new Received("7001", 1011, "Ubezpieczenie uczniów",
                        "Przypominamy o opłacie ubezpieczenia.", today.minusDays(9).atTime(9, 0), false));
    }

    public Optional<Received> find(String id) {
        return inbox().stream().filter(m -> m.id().equals(id)).findFirst();
    }

    public ObjectNode inboxPage(int page, int limit, Predicate<String> isRead) {
        List<Received> all = inbox();
        ArrayNode data = Nodes.array();
        all.stream().skip((long) (page - 1) * limit).limit(limit).forEach(m -> {
            SchoolFixtures.Staff sender = SchoolFixtures.staff(m.senderId());
            ObjectNode item = data.addObject().put("messageId", m.id())
                    .put("senderFirstName", sender.first()).put("senderLastName", sender.last())
                    .put("senderName", sender.first() + " " + sender.last())
                    .put("topic", m.topic()).put("content", base64(m.text()))
                    .put("sendDate", Nodes.timestamp(m.sentAt())).put("isAnyFileAttached", m.attachment());
            if (isRead.test(m.id())) {
                item.put("readDate", Nodes.timestamp(m.sentAt().plusHours(1)));
            } else {
                item.putNull("readDate");
            }
            item.putArray("tags");
        });
        return Nodes.root("data", data).put("total", all.size());
    }

    public ObjectNode detail(Received m, LocalDateTime readAt) {
        SchoolFixtures.Staff sender = SchoolFixtures.staff(m.senderId());
        String wrapped = "<Message><Content><![CDATA[" + m.text().replace("\n", "<br>") + "]]></Content></Message>";
        ObjectNode data = Nodes.object().put("messageId", m.id()).put("senderId", String.valueOf(m.senderId()))
                .put("senderFirstName", sender.first()).put("senderLastName", sender.last())
                .put("senderName", sender.first() + " " + sender.last()).put("topic", m.topic())
                .put("Message", base64(wrapped)).put("sendDate", Nodes.timestamp(m.sentAt()))
                .put("readDate", Nodes.timestamp(readAt)).put("noReply", m.senderId() == 1011 ? 1 : 0);
        ArrayNode attachments = data.putArray("attachments");
        if (m.attachment()) {
            attachments.addObject().put("id", "55").put("filename", "plan-zebrania.pdf");
        }
        data.putArray("receivers");
        return Nodes.root("data", data);
    }

    public static ObjectNode receiverTypes() {
        ArrayNode list = Nodes.array();
        list.addObject().put("id", "tutors").put("name", "Wychowawcy");
        list.addObject().put("id", "teachers").put("name", "Nauczyciele");
        list.addObject().put("id", "secretary").put("name", "Sekretariat");
        list.addObject().put("id", "parentsCouncil").put("name", "Rada rodziców");
        return Nodes.root("data", Nodes.root("list", list));
    }

    public static ObjectNode receivers(String group) {
        ArrayNode receivers = Nodes.array();
        List<SchoolFixtures.Staff> staff = switch (group) {
            case "tutors" -> List.of(SchoolFixtures.staff(1001));
            case "secretary" -> List.of(SchoolFixtures.staff(1011));
            case "teachers" -> SchoolFixtures.STAFF.stream().filter(s -> s.id() != 1011).toList();
            default -> List.of();
        };
        staff.forEach(s -> receivers.addObject().put("accountId", String.valueOf(s.id()))
                .put("label", s.last() + " " + s.first()));
        return Nodes.root("receivers", receivers);
    }

    /**
     * One page of the outbox: the messages the account sent through the mock, newest first like the inbox, so a new
     * message is on the first page; {@code total} counts all of them.
     */
    public static ObjectNode outboxPage(List<MockState.SentRecord> sent, int page, int limit) {
        ArrayNode data = Nodes.array();
        sent.reversed().stream().skip((long) (page - 1) * limit).limit(limit)
                .forEach(s -> data.addObject().put("messageId", String.valueOf(s.id()))
                        .put("receiverName", s.recipients().toString())
                        .put("topic", s.topic()).put("content", base64(s.text()))
                        .put("sendDate", sendDate(s))
                        .putNull("readDate").put("isAnyFileAttached", false));
        return Nodes.root("data", data).put("total", sent.size());
    }

    public static ObjectNode sentDetail(MockState.SentRecord s) {
        ObjectNode data = Nodes.object().put("messageId", String.valueOf(s.id())).put("topic", s.topic())
                .put("Message", base64(s.text())).put("sendDate", sendDate(s))
                .put("noReply", 0);
        data.putArray("attachments");
        ArrayNode receivers = data.putArray("receivers");
        s.recipients().forEach(r -> receivers.addObject().put("receiverId", r).put("name", "Odbiorca " + r).put("readed", ""));
        return Nodes.root("data", data);
    }

    private static String sendDate(MockState.SentRecord s) {
        return Nodes.timestamp(LocalDateTime.ofInstant(s.at(), MockLibrus.ZONE));
    }

    static String base64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }
}
