package io.github.wlk.jlibrus.client.messages;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Message bodies travel as base64 UTF-8. Received bodies may be wrapped in
 * {@code <Message><Content><![CDATA[...]]></Content></Message>} and contain simple HTML; outgoing bodies are
 * HTML-escaped plain text.
 */
public final class MessageText {

    /** Base64 as an encoder writes it, in one piece or broken into lines; the decoder alone skips any other character. */
    private static final Pattern BASE64 = Pattern.compile("[A-Za-z0-9+/\\r\\n]*+={0,2}+[\\r\\n]*+");
    private static final Pattern CDATA = Pattern.compile("<!\\[CDATA\\[(.*?)(?:]]>|$)", Pattern.DOTALL);
    private static final Pattern BREAK = Pattern.compile("(?i)<br\\s*/?>|</p>|</div>|</li>");
    private static final Pattern TAG = Pattern.compile("<[^>]{0,500}>");

    private MessageText() {
    }

    /**
     * Decodes a base64 body to plain text; returns the input unchanged if it is not base64: it has a character
     * outside the base64 alphabet and line breaks (a space, punctuation, a Polish letter), or a length base64 cannot
     * have. Text of base64 letters only and a fitting length cannot be told from base64 and is decoded.
     */
    public static String decode(String base64) {
        if (base64 == null || base64.isBlank()) {
            return "";
        }
        String trimmed = base64.trim();
        if (!BASE64.matcher(trimmed).matches()) {
            return base64;
        }
        byte[] bytes;
        try {
            bytes = Base64.getMimeDecoder().decode(trimmed);
        } catch (IllegalArgumentException e) {
            return base64;
        }
        return toPlainText(unwrap(lenientUtf8(bytes)));
    }

    /** Base64 of UTF-8 text, as Librus expects topics. */
    public static String encodeTopic(String topic) {
        return Base64.getEncoder().encodeToString(topic.getBytes(StandardCharsets.UTF_8));
    }

    /** Plain text is HTML-escaped (the reader renders HTML) and then base64 encoded. */
    public static String encodeBody(String text) {
        String escaped = text.replace("\r\n", "\n")
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
        return Base64.getEncoder().encodeToString(escaped.getBytes(StandardCharsets.UTF_8));
    }

    /** List previews are cut at a byte limit and may end mid-character: drop the broken tail. */
    static String lenientUtf8(byte[] bytes) {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes)).toString();
        } catch (CharacterCodingException e) {
            String replaced = new String(bytes, StandardCharsets.UTF_8);
            return replaced.replace("�", "");
        }
    }

    static String unwrap(String text) {
        Matcher matcher = CDATA.matcher(text);
        return matcher.find() ? matcher.group(1) : text;
    }

    static String toPlainText(String html) {
        String withBreaks = BREAK.matcher(html.replace("\r\n", "\n")).replaceAll("\n");
        String noTags = TAG.matcher(withBreaks).replaceAll("");
        return noTags.replace("&nbsp;", " ")
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
                .replace("&amp;", "&")
                .strip();
    }
}
