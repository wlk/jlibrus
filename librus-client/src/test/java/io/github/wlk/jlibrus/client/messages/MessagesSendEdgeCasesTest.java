package io.github.wlk.jlibrus.client.messages;

import io.github.wlk.jlibrus.client.Credentials;
import io.github.wlk.jlibrus.client.LibrusAccount;
import io.github.wlk.jlibrus.client.LibrusEndpoints;
import io.github.wlk.jlibrus.client.LibrusException;
import io.github.wlk.jlibrus.client.ScriptedServer;
import io.github.wlk.jlibrus.client.ScriptedServer.Reply;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

/** Send outcomes, attachment links and bootstrap failures, scripted. */
class MessagesSendEdgeCasesTest {

    private final ScriptedServer server = new ScriptedServer();
    private MessagesClient messages;

    @BeforeEach
    void setUp() {
        String b = server.base().toString();
        server.happyLogin("DZIENNIKSID=d; Path=/", "oauth_token=t; Path=/")
                .on("/wiadomosci3", Reply.redirect(b + "/MultiDomainLogon"))
                .on("/MultiDomainLogon", Reply.cookies(200, "ok", "W=1; Path=/"))
                .on("/api/me", Reply.json(200, "{\"accountId\":\"1\"}"));
        messages = LibrusAccount.builder(new Credentials("1u", "p"))
                .endpoints(LibrusEndpoints.singleHost(server.base())).build().messages();
    }

    @AfterEach
    void stop() {
        server.close();
    }

    private static OutgoingMessage message() {
        return OutgoingMessage.newThread(List.of("11"), "Temat", "Treść");
    }

    @Test
    void theAfterRequestHookRunsOnceTheMessageIsPostedWhateverLibrusAnswers() {
        AtomicInteger runs = new AtomicInteger();
        server.on("/api/messages", Reply.html(200, ""));

        messages.send(message(), runs::incrementAndGet);
        server.on("/api/messages", Reply.json(502, "{}"));
        assertThatThrownBy(() -> messages.send(message(), runs::incrementAndGet))
                .isInstanceOf(LibrusException.ServiceUnavailable.class);
        assertThat(runs).hasValue(2);
    }

    @Test
    void aFailingHookDoesNotHideHowTheSendEnded() {
        server.on("/api/messages", Reply.json(502, "{}"));
        IllegalStateException hookFailure = new IllegalStateException("cache down");

        assertThatThrownBy(() -> messages.send(message(), () -> {
            throw hookFailure;
        })).isInstanceOf(LibrusException.ServiceUnavailable.class).hasMessageContaining("outbox")
                .hasSuppressedException(hookFailure);
    }

    @Test
    void aFailingHookDoesNotHideASentMessage() {
        server.on("/api/messages", Reply.json(200, "{\"data\":{\"messageId\":42}}"));
        IllegalStateException hookFailure = new IllegalStateException("cache down");
        List<LogRecord> logged = new CopyOnWriteArrayList<>();
        Logger log = Logger.getLogger(MessagesClient.class.getName());
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord logRecord) {
                logged.add(logRecord);
            }

            @Override
            public void flush() {
                // nothing is buffered
            }

            @Override
            public void close() {
                // nothing to release
            }
        };
        log.addHandler(handler);
        try {
            SentMessage sent = messages.send(message(), () -> {
                throw hookFailure;
            });

            assertThat(sent.messageId()).isEqualTo(42L);
            assertThat(logged).singleElement().satisfies(logRecord -> {
                assertThat(logRecord.getLevel()).isEqualTo(Level.WARNING);
                assertThat(logRecord.getThrown()).isSameAs(hookFailure);
            });
        } finally {
            log.removeHandler(handler);
        }
    }

    @Test
    void aNullHookIsRefusedBeforeAnyRequest() {
        assertThatThrownBy(() -> messages.send(message(), null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> messages.open(Mailbox.INBOX, "7", null)).isInstanceOf(NullPointerException.class);
        assertThat(server.seen()).isEmpty();
    }

    @Test
    void aSendThatFailsBeforePostingNeverRunsTheHook() {
        AtomicInteger runs = new AtomicInteger();
        server.on("/api/me", Reply.json(503, "{}"));

        assertThatThrownBy(() -> messages.send(message(), runs::incrementAndGet))
                .isInstanceOf(LibrusException.ServiceUnavailable.class);
        assertThat(runs).hasValue(0);
        assertThat(server.count("/api/messages")).isZero();
    }

    @Test
    void clientErrorMeansNotSent() {
        server.on("/api/messages", Reply.json(400, "{}"));

        assertThatThrownBy(() -> messages.send(message())).isInstanceOf(LibrusException.ProtocolError.class)
                .hasMessageContaining("not sent");
        assertThat(server.count("/api/messages")).isEqualTo(1);
    }

    @Test
    void serverErrorMayHaveBeenSentAndIsNotRetried() {
        server.on("/api/messages", Reply.json(500, "{}"));

        assertThatThrownBy(() -> messages.send(message())).isInstanceOf(LibrusException.ServiceUnavailable.class)
                .hasMessageContaining("outbox");
        assertThat(server.count("/api/messages")).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"<html>przerwa techniczna</html>", "{broken"})
    void anUnreadableAnswerMayHaveBeenSentAndIsNotRetried(String answer) {
        server.on("/api/messages", Reply.html(200, answer));

        assertThatThrownBy(() -> messages.send(message())).isInstanceOf(LibrusException.ProtocolError.class)
                .hasMessageContaining("check the outbox");
        assertThat(server.count("/api/messages")).isEqualTo(1);
    }

    @Test
    void successWithErrorsIsReported() {
        server.on("/api/messages", Reply.json(200, "{\"errors\":[\"bad\"]}"));

        assertThatThrownBy(() -> messages.send(message())).isInstanceOf(LibrusException.ProtocolError.class);
    }

    @Test
    void bodyCarriesEncodedFieldsAndReplyId() throws Exception {
        String body = messages.body(OutgoingMessage.reply(List.of("11", "12"), "Re: x", "a<b", "42"));
        var json = new com.fasterxml.jackson.databind.ObjectMapper().readTree(body);

        assertThat(json.path("receivers").path("schoolReceivers")).hasSize(2);
        assertThat(json.path("originalMessageId").isIntegralNumber()).isTrue();
        assertThat(json.path("originalMessageId").asLong()).isEqualTo(42L);
        assertThat(json.path("category").asText()).isEqualTo("normal");
        assertThat(json.path("storageId").isNull()).isTrue();
        assertThat(new com.fasterxml.jackson.databind.ObjectMapper()
                .readTree(messages.body(message())).has("originalMessageId")).isFalse();
    }

    @Test
    void attachmentLinkMustBeAUrl() {
        server.on("/api/attachments/1/messages/2", Reply.json(200, "{\"data\":{\"downloadLink\":\"javascript:x\"}}"));

        assertThatThrownBy(() -> messages.attachmentLink("1", "2")).isInstanceOf(LibrusException.ProtocolError.class);
    }

    @Test
    void httpAttachmentLinkIsAccepted() {
        server.on("/api/attachments/1/messages/2", Reply.json(200, "{\"data\":{\"downloadLink\":\"http://sandbox/x\"}}"));

        assertThat(messages.attachmentLink("1", "2")).isEqualTo("http://sandbox/x");
    }

    @Test
    void moduleWithoutAccessIsUnavailable() {
        server.on("/wiadomosci3", Reply.html(200, "<h2 class=inside>Brak dostępu</h2>"));

        assertThatThrownBy(() -> messages.unreadCounts()).isInstanceOf(LibrusException.ModuleUnavailable.class);
        assertThat(server.seen()).noneMatch(s -> s.path().startsWith("/api"));
    }

    @Test
    void bootstrapRedirectOutsideLibrusIsRefused() {
        server.on("/wiadomosci3", Reply.redirect("https://evil.example/x"));

        assertThatThrownBy(() -> messages.unreadCounts()).isInstanceOf(LibrusException.ProtocolError.class);
    }

    @Test
    void endlessBootstrapLoopIsCut() {
        server.on("/wiadomosci3", Reply.redirect(server.base() + "/wiadomosci3"));

        assertThatThrownBy(() -> messages.unreadCounts()).isInstanceOf(LibrusException.ProtocolError.class);
        assertThat(server.count("/wiadomosci3")).isEqualTo(10);
    }

    @Test
    void persistentRejectionEndsAsSessionExpired() {
        server.on("/api/inbox/unreadMessagesCount", Reply.json(401, "{}"));

        assertThatThrownBy(() -> messages.unreadCounts()).isInstanceOf(LibrusException.SessionExpired.class);
        assertThat(server.count("/api/inbox/unreadMessagesCount")).isEqualTo(3);
    }

    @Test
    void recipientGroupsThatFailAreSkipped() {
        server.on("/api/receivers/types", Reply.json(200, "{\"data\":{\"list\":[{\"id\":\"teachers\"},{\"id\":\"admin\"},"
                        + "{\"id\":\"sadmin\"}]}}"))
                .on("/api/receivers/groups/school-employees", s -> s.query().contains("teachers")
                        ? Reply.json(200, "{\"receivers\":[{\"accountId\":\"5\",\"label\":\"Nowak Anna\"}]}")
                        : Reply.json(404, "{}"));

        assertThat(messages.allRecipients()).extracting(Recipient::accountId).containsExactly("5");
        assertThat(server.seen()).noneMatch(s -> s.query() != null && s.query().contains("sadmin"));
    }

    @Test
    void everyRecipientIsListedOnceInGroupOrderUnderTheFirstGroupOffered() {
        server.on("/api/receivers/types", Reply.json(200, "{\"data\":{\"list\":[{\"id\":\"tutors\"},{\"id\":\"teachers\"}]}}"))
                .on("/api/receivers/groups/school-employees", s -> s.query().contains("tutors")
                        ? Reply.json(200, "{\"receivers\":[{\"accountId\":\"7\"},{\"accountId\":\"3\"}]}")
                        : Reply.json(200, "{\"receivers\":[{\"accountId\":\"9\"},{\"accountId\":\"3\"},{\"accountId\":\"1\"}]}"));

        assertThat(messages.allRecipients()).extracting(Recipient::accountId, Recipient::groupId).containsExactly(
                tuple("7", "tutors"), tuple("3", "tutors"), tuple("9", "teachers"), tuple("1", "teachers"));
    }

    @Test
    void listClampsPagingArguments() {
        server.on("/api/inbox/messages", Reply.json(200, "{\"data\":[],\"total\":0}"));

        MessagePage page = messages.list(Mailbox.INBOX, 0, 500);

        assertThat(page.page()).isEqualTo(1);
        assertThat(page.limit()).isEqualTo(50);
        assertThat(server.seen().getLast().query()).isEqualTo("page=1&limit=50");
    }
}
