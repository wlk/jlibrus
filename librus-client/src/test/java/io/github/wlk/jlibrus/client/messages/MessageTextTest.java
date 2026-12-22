package io.github.wlk.jlibrus.client.messages;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MessageTextTest {

    private static String b64(String text) {
        return Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void decodesPlainBase64Text() {
        assertThat(MessageText.decode(b64("Dzień dobry"))).isEqualTo("Dzień dobry");
    }

    @Test
    void unwrapsXmlShellAndFlattensHtml() {
        String wrapped = "<Message><Content><![CDATA[Linia&nbsp;1<br/>Linia 2<p>A &amp; B</p>]]></Content></Message>";

        assertThat(MessageText.decode(b64(wrapped))).isEqualTo("Linia 1\nLinia 2A & B");
    }

    @Test
    void unterminatedCdataIsStillUnwrapped() {
        assertThat(MessageText.decode(b64("<Message><Content><![CDATA[Ucięte"))).isEqualTo("Ucięte");
    }

    @Test
    void dropsCharacterCutInHalfByPreviewLimit() {
        byte[] full = "Zażółć".getBytes(StandardCharsets.UTF_8);
        byte[] cut = Arrays.copyOf(full, full.length - 1);

        assertThat(MessageText.decode(Base64.getEncoder().encodeToString(cut))).isEqualTo("Zażół");
    }

    @ParameterizedTest
    @ValueSource(strings = {"Hello world", "Zebranie odwołane", "Dzień dobry, proszę o kontakt.", "a-b_c", "abcde"})
    void textThatIsNotBase64IsReturnedAsItIs(String plain) {
        assertThat(MessageText.decode(plain)).isEqualTo(plain);
    }

    @Test
    void base64BrokenIntoLinesIsStillDecoded() {
        String text = "Szanowni Państwo, zebranie odbędzie się w czwartek o 17:00 w sali 12. Zapraszam. ".repeat(3);
        String wrapped = Base64.getMimeEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));

        assertThat(wrapped).contains("\r\n");
        assertThat(MessageText.decode(wrapped)).isEqualTo(text.strip());
        assertThat(MessageText.decode("  " + b64("Dzień dobry") + "\n")).isEqualTo("Dzień dobry");
    }

    @Test
    void returnsInputWhenNotBase64AndEmptyForBlank() {
        assertThat(MessageText.decode("not base64!")).isEqualTo("not base64!");
        assertThat(MessageText.decode(" ")).isEmpty();
        assertThat(MessageText.decode(null)).isEmpty();
    }

    @Test
    void encodesTopicAndEscapedBody() {
        assertThat(new String(Base64.getDecoder().decode(MessageText.encodeTopic("Pytanie ą")), StandardCharsets.UTF_8))
                .isEqualTo("Pytanie ą");
        assertThat(new String(Base64.getDecoder().decode(MessageText.encodeBody("a < b & c\r\nd")), StandardCharsets.UTF_8))
                .isEqualTo("a &lt; b &amp; c\nd");
    }

    @Test
    void outgoingMessageValidation() {
        OutgoingMessage ok = OutgoingMessage.reply(List.of(" 12 ", "12", "13"), "  Temat ", " Treść ", "99");
        assertThat(ok.recipientIds()).containsExactly("12", "13");
        assertThat(ok.topic()).isEqualTo("Temat");
        assertThat(ok.text()).isEqualTo("Treść");
        assertThat(ok.replyToId()).isEqualTo(99L);

        assertThatThrownBy(() -> OutgoingMessage.newThread(List.of(), "t", "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OutgoingMessage.newThread(List.of("x1"), "t", "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OutgoingMessage.newThread(List.of("1"), " ", "x")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OutgoingMessage.newThread(List.of("1"), "t", null)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OutgoingMessage.newThread(List.of("1"), "t".repeat(201), "x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void replyIdIsTheNumberOfAMessage() {
        assertThat(OutgoingMessage.newThread(List.of("1"), "t", "x").replyToId()).isNull();
        assertThat(new OutgoingMessage(List.of("1"), "t", "x", 0L).replyToId()).isZero();
        assertThat(new OutgoingMessage(List.of("1"), "t", "x", 999_999_999_999_999_999L).replyToId())
                .isEqualTo(999_999_999_999_999_999L);
        assertThat(OutgoingMessage.reply(List.of("1"), "t", "x", "123456789012345678").replyToId())
                .isEqualTo(123_456_789_012_345_678L);

        for (String notAMessage : new String[] {"abc", "", " 7", "12.5", "-5", "+5", "٣", "1234567890123456789",
                "99999999999999999999", null}) {
            assertThatThrownBy(() -> OutgoingMessage.reply(List.of("1"), "t", "x", notAMessage), "%s", notAMessage)
                    .isInstanceOf(IllegalArgumentException.class);
        }
        for (long notAMessage : new long[] {-1L, 1_000_000_000_000_000_000L, Long.MAX_VALUE, Long.MIN_VALUE}) {
            assertThatThrownBy(() -> new OutgoingMessage(List.of("1"), "t", "x", notAMessage), "%s", notAMessage)
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    void aNullRecipientIdCountsAsBlank() {
        assertThat(OutgoingMessage.newThread(Arrays.asList("12", null, " "), "t", "x").recipientIds())
                .containsExactly("12");
        assertThatThrownBy(() -> OutgoingMessage.newThread(Arrays.asList((String) null), "t", "x"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void aRecipientIdOfUnicodeSpacesCountsAsBlank() {
        assertThat(OutgoingMessage.newThread(List.of("12", "　", "   "), "t", "x").recipientIds())
                .containsExactly("12");
        assertThat(OutgoingMessage.newThread(List.of("　12 "), "t", "x").recipientIds()).containsExactly("12");
    }

    @Test
    void aReplyChecksRecipientsTopicAndTextBeforeItsId() {
        assertThatThrownBy(() -> OutgoingMessage.reply(List.of(), "t", "x", "abc"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("recipients");
        assertThatThrownBy(() -> OutgoingMessage.reply(List.of("12"), " ", "x", "abc"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("Topic");
        assertThatThrownBy(() -> OutgoingMessage.reply(List.of("12"), "t", "", "abc"))
                .isInstanceOf(IllegalArgumentException.class).hasMessageStartingWith("Text");
        assertThatThrownBy(() -> OutgoingMessage.reply(null, "t", "x", "abc"))
                .isInstanceOf(NullPointerException.class).hasMessage("recipientIds");
    }
}
