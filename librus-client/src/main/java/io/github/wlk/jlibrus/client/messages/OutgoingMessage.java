package io.github.wlk.jlibrus.client.messages;

import io.github.wlk.jlibrus.client.Identifiers;

import java.util.List;
import java.util.Objects;

/**
 * A message to send, validated on construction.
 *
 * @param recipientIds account ids from {@link Recipient#accountId()} or {@link Message#senderAccountId()}
 * @param replyToId    number of the message being answered (at most 18 digits, like a {@link Message#id()}), or
 *                     {@code null} for a new thread; {@link #reply} reads it from a {@link Message#id()}
 */
public record OutgoingMessage(List<String> recipientIds, String topic, String text, Long replyToId) {

    public static final int MAX_RECIPIENTS = 50;
    public static final int MAX_TOPIC_LENGTH = 200;
    public static final int MAX_TEXT_LENGTH = 10_000;

    public OutgoingMessage {
        recipientIds = recipients(recipientIds);
        topic = bounded(topic, MAX_TOPIC_LENGTH, "Topic");
        text = bounded(text, MAX_TEXT_LENGTH, "Text");
        if (replyToId != null) {
            requireMessageId(replyToId.toString());
        }
    }

    /** Recipient ids, stripped and without repeats; a null or blank entry names nobody and is left out. */
    private static List<String> recipients(List<String> raw) {
        Objects.requireNonNull(raw, "recipientIds");
        List<String> ids = raw.stream().filter(Objects::nonNull).map(String::strip).filter(s -> !s.isEmpty())
                .distinct().toList();
        if (ids.isEmpty() || ids.size() > MAX_RECIPIENTS) {
            throw new IllegalArgumentException("A message needs 1-" + MAX_RECIPIENTS + " recipients");
        }
        if (!ids.stream().allMatch(Identifiers::isNumericId)) {
            throw new IllegalArgumentException("Recipient ids must be numeric");
        }
        return ids;
    }

    private static String bounded(String raw, int max, String label) {
        String value = raw == null ? "" : raw.strip();
        if (value.isEmpty() || value.length() > max) {
            throw new IllegalArgumentException(label + " must be 1-" + max + " characters");
        }
        return value;
    }

    public static OutgoingMessage newThread(List<String> recipientIds, String topic, String text) {
        return new OutgoingMessage(recipientIds, topic, text, null);
    }

    /**
     * A reply to the message whose {@link Message#id()} is {@code replyToId}; Librus takes that id as a number.
     * Recipients, topic and text are checked first, as for a new thread, and the id after them.
     */
    public static OutgoingMessage reply(List<String> recipientIds, String topic, String text, String replyToId) {
        OutgoingMessage thread = newThread(recipientIds, topic, text);
        return new OutgoingMessage(thread.recipientIds(), thread.topic(), thread.text(), messageNumber(replyToId));
    }

    /**
     * The number of a message id.
     *
     * @throws IllegalArgumentException unless {@link #requireMessageId} accepts the id
     */
    private static long messageNumber(String id) throws IllegalArgumentException {
        requireMessageId(id);
        return Long.parseLong(id);
    }

    /**
     * The one rule for the message a reply answers, whether its id arrives as text or as a number: a message id as
     * {@link Identifiers#isNumericId} accepts it (1-18 ASCII digits, which always fit a long).
     */
    private static void requireMessageId(String id) {
        if (!Identifiers.isNumericId(id)) {
            throw new IllegalArgumentException("replyToId must be numeric");
        }
    }
}
