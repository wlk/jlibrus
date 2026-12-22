package io.github.wlk.jlibrus.mock;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.wlk.jlibrus.mock.fixtures.MessageFixtures;
import io.github.wlk.jlibrus.mock.http.MockExchange;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The messages module: its own session bootstrap plus the JSON API under {@code /api}. */
final class MessagesHandler {

    static final String SESSION_COOKIE = "WIADOMOSCI_SID";
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Pattern DETAIL = Pattern.compile("/api/(inbox|outbox)/messages/(\\d+)");
    private static final Pattern ATTACHMENT = Pattern.compile("/api/attachments/(\\d+)/messages/(\\d+)");
    private static final String NOT_FOUND = "{\"error\":\"not found\"}";

    /** One GET of the messages API by a signed-in account. */
    private record Get(MockExchange ex, MockState state, String login, MessageFixtures fixtures) {
        MockAccount account() {
            return state.account(login).orElseThrow();
        }

        boolean isRead(String messageId) {
            return state.isRead(login, messageId);
        }

        List<MockState.SentRecord> sent() {
            return state.sentMessages().stream().filter(s -> s.login().equals(login)).toList();
        }
    }

    /** GET answers by exact path; message details and attachment links are matched by pattern in route(). */
    private static final Map<String, Function<Get, String>> PAGES = Map.of(
            "/api/me", g -> "{\"accountId\":\"" + (50_000 + g.account().seed()) + "\"}",
            "/api/inbox/unreadMessagesCount", MessagesHandler::unreadCount,
            "/api/inbox/messages", g -> g.fixtures().inboxPage(page(g.ex()), limit(g.ex()), g::isRead).toString(),
            "/api/outbox/messages", g -> MessageFixtures.outboxPage(g.sent(), page(g.ex()), limit(g.ex())).toString(),
            "/api/receivers/types", g -> MessageFixtures.receiverTypes().toString(),
            "/api/receivers/groups/school-employees",
            g -> MessageFixtures.receivers(g.ex().query().getOrDefault("receiverType", "")).toString());

    private final MockState state;
    private final String base;

    MessagesHandler(MockState state, String base) {
        this.state = state;
        this.base = base;
    }

    void bootstrap(MockExchange ex) {
        Optional<MockAccount> account = ex.cookie("DZIENNIKSID").flatMap(state::synergiaLogin).flatMap(state::account);
        if (account.isEmpty()) {
            ex.html(200, "<html><img src=stop.png>Brak dostępu</html>");
            return;
        }
        if (!account.get().messagesEnabled()) {
            ex.html(200, "<html><h2 class=\"inside\">Brak dostępu</h2></html>");
            return;
        }
        ex.redirect(base + "/MultiDomainLogon?login=" + account.get().login());
    }

    void multiDomainLogon(MockExchange ex) {
        String login = ex.query().getOrDefault("login", "");
        if (state.account(login).isEmpty()) {
            ex.html(400, "<html>error</html>");
            return;
        }
        ex.setCookie(SESSION_COOKIE, state.newMessageSession(login), "Path=/; HttpOnly").redirect(base + "/messages-app");
    }

    void app(MockExchange ex) {
        ex.html(200, "<html><body>Wiadomości</body></html>");
    }

    void api(MockExchange ex) {
        Optional<String> login = ex.cookie(SESSION_COOKIE).flatMap(state::messageLogin);
        if (login.isEmpty()) {
            ex.json(401, "{\"error\":\"unauthorized\"}");
            return;
        }
        if ("POST".equals(ex.method())) {
            send(ex, login.get());
            return;
        }
        route(new Get(ex, state, login.get(), new MessageFixtures(state.today())));
    }

    private void route(Get get) {
        MockExchange ex = get.ex();
        String path = ex.path();
        Function<Get, String> page = PAGES.get(path);
        if (page != null) {
            ex.json(200, page.apply(get));
            return;
        }
        Matcher detail = DETAIL.matcher(path);
        if (detail.matches()) {
            detail(get, detail.group(1), detail.group(2));
            return;
        }
        Matcher attachment = ATTACHMENT.matcher(path);
        if (attachment.matches()) {
            ex.json(200, "{\"data\":{\"status\":\"ok\",\"downloadLink\":\"" + base + "/GetFile/" + attachment.group(1) + "\"}}");
            return;
        }
        ex.json(404, NOT_FOUND);
    }

    private static String unreadCount(Get get) {
        long unread = get.fixtures().inbox().stream().filter(m -> !get.isRead(m.id())).count();
        return "{\"data\":{\"inbox\":" + unread + ",\"notes\":0,\"alerts\":0,\"substitutions\":0}}";
    }

    private void detail(Get get, String mailbox, String id) {
        MockExchange ex = get.ex();
        if ("inbox".equals(mailbox)) {
            Optional<MessageFixtures.Received> message = get.fixtures().find(id);
            if (message.isEmpty()) {
                ex.json(404, NOT_FOUND);
                return;
            }
            state.markRead(get.login(), id);
            ex.json(200, get.fixtures().detail(message.get(), state.now()).toString());
            return;
        }
        get.sent().stream().filter(s -> String.valueOf(s.id()).equals(id))
                .findFirst()
                .ifPresentOrElse(s -> ex.json(200, MessageFixtures.sentDetail(s).toString()), () -> ex.json(404, "{}"));
    }

    private void send(MockExchange ex, String login) {
        JsonNode body;
        try {
            body = MAPPER.readTree(ex.body());
        } catch (IOException e) {
            ex.json(400, "{\"errors\":[\"invalid json\"]}");
            return;
        }
        List<String> recipients = new ArrayList<>();
        body.path("receivers").path("schoolReceivers").forEach(r -> recipients.add(r.path("accountId").asText()));
        String topic = decode(body.path("topic").asText(""));
        String text = decode(body.path("content").asText(""));
        if (recipients.isEmpty() || topic.isBlank() || text.isBlank()) {
            ex.json(400, "{\"errors\":[\"missing fields\"]}");
            return;
        }
        boolean reply = ex.path().endsWith("/reply");
        String replyTo = reply ? body.path("originalMessageId").asText(null) : null;
        long id = state.recordSent(login, recipients, topic, text, replyTo);
        if (state.sendsFailAfterStoring()) {
            ex.json(502, "{}");
            return;
        }
        ex.json(200, reply ? "{\"data\":{\"status\":\"sent\"}}" : "{\"data\":{\"messageId\":" + id + ",\"status\":\"sent\"}}");
    }

    private static int page(MockExchange ex) {
        return positive(ex, "page", 1);
    }

    private static int limit(MockExchange ex) {
        return positive(ex, "limit", 10);
    }

    /** A malformed paging parameter falls back to its default instead of failing the request. */
    private static int positive(MockExchange ex, String name, int fallback) {
        String raw = ex.query().get(name);
        if (raw == null) {
            return fallback;
        }
        try {
            return Math.max(1, Integer.parseInt(raw));
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private static String decode(String base64) {
        try {
            return new String(Base64.getDecoder().decode(base64), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }
}
