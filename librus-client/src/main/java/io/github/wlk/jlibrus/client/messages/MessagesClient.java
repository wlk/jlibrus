package io.github.wlk.jlibrus.client.messages;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import io.github.wlk.jlibrus.client.Identifiers;
import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.client.http.HttpResult;
import io.github.wlk.jlibrus.client.parse.Json;
import io.github.wlk.jlibrus.client.session.SynergiaSession;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * The messages module ("Wiadomości"). It has its own session, opened from a Synergia session via
 * {@code /wiadomosci3}, which expires independently and much more often; reads recover automatically, a send is
 * attempted exactly once after a read has proved the session works.
 */
public final class MessagesClient {

    private static final String API = "/api";
    /** Recipient groups that are not school staff (parent councils, own contact groups, Librus support). */
    private static final Set<String> SKIPPED_GROUPS = Set.of("parentsCouncil", "schoolParentsCouncil", "customGroups",
            "contactsGroups", "sadmin");
    private static final System.Logger LOG = System.getLogger(MessagesClient.class.getName());

    private final SynergiaSession session;
    private final MessagesSessionOpener opener;
    private final ObjectMapper json;

    public MessagesClient(SynergiaSession session, ObjectMapper json) {
        this.session = session;
        this.opener = new MessagesSessionOpener(session);
        this.json = json;
    }

    public MessagePage list(Mailbox mailbox, int page, int limit) {
        int safePage = Math.max(1, page);
        int safeLimit = Math.clamp(limit, 1, 50);
        JsonNode root = read("/" + mailbox.path() + "/messages?page=" + safePage + "&limit=" + safeLimit);
        return MessageParser.page(root, mailbox, safePage, safeLimit);
    }

    /** Opens one message. <strong>Librus marks it read.</strong> */
    public Message open(Mailbox mailbox, String messageId) {
        return open(mailbox, messageId, MessagesClient::nothing);
    }

    /**
     * Opens one message, like {@link #open(Mailbox, String)}. {@code afterRequest} runs once the request for it has
     * gone out, whatever Librus answers, because Librus may have marked it read. It does not run when the call fails
     * before that (a bad id, the login, opening the messages session) or Librus cannot be reached. A failure of the
     * hook never replaces how the open ended: after a failed open it is added to that failure as suppressed, and after
     * a successful one it is logged as a warning and the message is returned.
     */
    public Message open(Mailbox mailbox, String messageId, Runnable afterRequest) {
        Objects.requireNonNull(afterRequest, "afterRequest");
        requireNumeric(messageId);
        return MessageParser.message(read("/" + mailbox.path() + "/messages/" + messageId, afterRequest), mailbox);
    }

    public Map<String, Integer> unreadCounts() {
        return MessageParser.unreadCounts(read("/inbox/unreadMessagesCount"));
    }

    public List<RecipientGroup> recipientGroups() {
        return MessageParser.groups(read("/receivers/types?includeClass=true"));
    }

    public List<Recipient> recipients(RecipientGroup group) {
        return MessageParser.recipients(read(recipientsPath(group)), group);
    }

    /** Lists every recipient of every offered staff group, each person once; groups this account may not read are skipped. */
    public List<Recipient> allRecipients() {
        Map<String, Recipient> firstByAccount = recipientGroups().stream()
                .filter(group -> !SKIPPED_GROUPS.contains(group.id()))
                .flatMap(group -> MessageParser.recipients(Json.orMissing(() -> read(recipientsPath(group))), group).stream())
                .collect(Collectors.toMap(Recipient::accountId, recipient -> recipient, (first, later) -> first,
                        LinkedHashMap::new));
        return List.copyOf(firstByAccount.values());
    }

    private static String recipientsPath(RecipientGroup group) {
        if (!Identifiers.isGroupId(group.id())) {
            throw new IllegalArgumentException("Invalid recipient group id");
        }
        return "/receivers/groups/school-employees?receiverType=" + group.id();
    }

    /** Download link of an attachment (does not mark the message read). */
    public String attachmentLink(String attachmentId, String messageId) {
        requireNumeric(attachmentId);
        requireNumeric(messageId);
        JsonNode root = read("/attachments/" + attachmentId + "/messages/" + messageId);
        String link = root.path("data").path("downloadLink").asText("");
        if (!link.startsWith("https://") && !link.startsWith("http://")) {
            throw new LibrusException.ProtocolError("Librus returned no attachment link");
        }
        return link;
    }

    /**
     * Sends a message once. Never retried: on an unclear answer the message may have been sent, so the
     * caller should check the outbox before trying again.
     */
    public SentMessage send(OutgoingMessage message) {
        return send(message, MessagesClient::nothing);
    }

    /**
     * Sends a message once, like {@link #send(OutgoingMessage)}. {@code afterRequest} runs once the message has been
     * posted, whatever Librus answers, because Librus may have stored it. It does not run when the call fails before
     * that (the login, opening the messages session, the read that proves the session works) or Librus cannot be
     * reached. A failure of the hook never replaces how the send ended, so neither a sent message nor "check the
     * outbox" is hidden: after a failed send it is added to that failure as suppressed, and after a successful one it
     * is logged as a warning and the {@link SentMessage} is returned.
     */
    public SentMessage send(OutgoingMessage message, Runnable afterRequest) {
        Objects.requireNonNull(afterRequest, "afterRequest");
        return session.exclusive(() -> sendOnce(message, afterRequest));
    }

    private SentMessage sendOnce(OutgoingMessage message, Runnable afterRequest) {
        read("/me");
        String path = message.replyToId() == null ? "/messages" : "/messages/reply";
        String body = body(message);
        return acting(() -> sent(session.http().postJson(uri(path), body)), afterRequest);
    }

    private SentMessage sent(HttpResult result) {
        if (result.isClientError()) {
            throw new LibrusException.ProtocolError("Librus refused the message (HTTP " + result.status()
                    + "); it was not sent");
        }
        if (!result.isSuccess()) {
            throw new LibrusException.ServiceUnavailable("Librus answered HTTP " + result.status()
                    + "; the message may have been sent - check the outbox");
        }
        JsonNode root = Json.parse(json, result.body(), e -> new LibrusException.ProtocolError(
                "Librus gave an unreadable answer; the message may have been sent - check the outbox", e));
        if (MessageParser.reportsFailure(root)) {
            throw new LibrusException.ProtocolError("Librus reported an error; check the outbox before retrying");
        }
        return MessageParser.sent(root);
    }

    String body(OutgoingMessage message) {
        ObjectNode root = json.createObjectNode();
        ArrayNode receivers = root.putObject("receivers").putArray("schoolReceivers");
        message.recipientIds().forEach(id -> receivers.addObject().put("accountId", id));
        root.put("topic", MessageText.encodeTopic(message.topic()));
        root.put("content", MessageText.encodeBody(message.text()));
        root.putNull("storageId");
        root.put("category", "normal");
        if (message.replyToId() != null) {
            root.put("originalMessageId", message.replyToId());
        }
        return root.toString();
    }

    private JsonNode read(String path) {
        return read(path, MessagesClient::nothing);
    }

    private JsonNode read(String path, Runnable afterRequest) {
        return session.exclusive(() -> readWithRecovery(path, afterRequest));
    }

    private JsonNode readWithRecovery(String path, Runnable afterRequest) {
        session.ensureLoggedIn();
        opener.ensureOpen();
        return acting(() -> classify(path, fetch(path)), afterRequest);
    }

    /** Asks for the path; a refusal reopens the messages session, and if need be logs in again, before asking again. */
    private HttpResult fetch(String path) {
        HttpResult result = get(path);
        if (needsNewSession(result)) {
            result = reopenAndRetry(path);
        }
        if (result == null || needsNewSession(result)) {
            session.relogin();
            opener.reopen();
            result = get(path);
        }
        return result;
    }

    /**
     * Runs a request that may act on Librus, then {@code afterRequest}, whatever Librus answered, but not when
     * Librus was never reached. A failure of the hook cannot hide how the request ended: it is added to the request's
     * failure as suppressed, or logged when the request succeeded.
     */
    private static <T> T acting(Supplier<T> request, Runnable afterRequest) {
        T result;
        try {
            result = request.get();
        } catch (LibrusException.Unreachable e) {
            throw e;
        } catch (RuntimeException e) {
            runAfterFailure(afterRequest, e);
            throw e;
        }
        runAfterSuccess(afterRequest);
        return result;
    }

    private static void runAfterSuccess(Runnable afterRequest) {
        try {
            afterRequest.run();
        } catch (RuntimeException e) {
            LOG.log(System.Logger.Level.WARNING, "The afterRequest hook failed after Librus answered; the answer is returned", e);
        }
    }

    private static void runAfterFailure(Runnable afterRequest, RuntimeException failure) {
        try {
            afterRequest.run();
        } catch (RuntimeException e) {
            failure.addSuppressed(e);
        }
    }

    /** A "no access" page right after the messages session died usually means Synergia died too. */
    private HttpResult reopenAndRetry(String path) {
        try {
            opener.reopen();
            return get(path);
        } catch (LibrusException.ModuleUnavailable e) {
            return null;
        }
    }

    private HttpResult get(String path) {
        return session.http().getJson(uri(path));
    }

    private URI uri(String path) {
        return session.endpoints().messagesPath(API + path);
    }

    /** The module refused the session (a 4xx other than "not found" or "slow down") or showed a page instead of JSON. */
    static boolean needsNewSession(HttpResult result) {
        return isRefusal(result) || isPageInsteadOfJson(result);
    }

    private static boolean isRefusal(HttpResult result) {
        return result.isClientError() && result.status() != 404 && result.status() != 429;
    }

    /** A blank success is fine: some calls answer without a body. */
    private static boolean isPageInsteadOfJson(HttpResult result) {
        return result.isSuccess() && !result.body().isBlank() && !result.looksLikeJson();
    }

    private JsonNode classify(String path, HttpResult result) {
        if (result.isSuccess()) {
            return parse(result.body());
        }
        throw failure(path, result.status());
    }

    static LibrusException failure(String path, int status) {
        if (status == 404) {
            return new LibrusException.ModuleUnavailable("Messages resource not available: " + path);
        }
        if (status >= 500 || status == 429) {
            return new LibrusException.ServiceUnavailable("Messages module unavailable (HTTP " + status + ")");
        }
        return new LibrusException.SessionExpired("Messages module keeps rejecting the session");
    }

    /** A blank answer (some successful calls return no body) parses as missing, which every parser reads as empty. */
    private JsonNode parse(String body) {
        return Json.parse(json, body, e -> new LibrusException.ProtocolError("Malformed JSON from the messages module", e));
    }

    /** The hook of the calls that do not take one. */
    private static void nothing() {
        // nothing to do once the request has gone out
    }

    private static void requireNumeric(String id) {
        if (!Identifiers.isNumericId(id)) {
            throw new IllegalArgumentException("Message and attachment ids are numeric");
        }
    }
}
