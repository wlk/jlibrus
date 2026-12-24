package io.github.wlk.jlibrus.server.service;

import io.github.wlk.jlibrus.client.messages.Mailbox;
import io.github.wlk.jlibrus.client.messages.Message;
import io.github.wlk.jlibrus.client.messages.MessagePage;
import io.github.wlk.jlibrus.client.messages.MessagesClient;
import io.github.wlk.jlibrus.client.messages.OutgoingMessage;
import io.github.wlk.jlibrus.client.messages.Recipient;
import io.github.wlk.jlibrus.client.messages.SentMessage;
import io.github.wlk.jlibrus.server.librus.Children;
import io.github.wlk.jlibrus.server.librus.LibrusData;
import jakarta.enterprise.context.ApplicationScoped;
import jakarta.inject.Inject;

import java.util.List;
import java.util.Map;

/**
 * Messages of one child. Lists, counts and recipients are read through the cache; opening and sending act on
 * Librus directly and change what the cached lists hold, so those are forgotten once the request has gone out.
 */
@ApplicationScoped
public class MessageService {

    private final Children children;
    private final LibrusData data;

    @Inject
    public MessageService(Children children, LibrusData data) {
        this.children = children;
        this.data = data;
    }

    public MessagePage list(String id, Mailbox mailbox, int page) {
        return data.messages(id, mailbox, page);
    }

    /** Unread messages per mailbox. */
    public Map<String, Integer> unreadCounts(String id) {
        return data.unreadCounts(id);
    }

    public List<Recipient> recipients(String id) {
        return data.recipients(id);
    }

    /**
     * Opens a message; Librus marks it read, so the child's cached lists and counts are forgotten once the request
     * has gone out, also when the answer fails: Librus may have marked it read before failing. A failure before the
     * request (a bad id, the login) keeps them, so they can still be shown while Librus is down.
     */
    public Message open(String id, Mailbox mailbox, String messageId) {
        return messages(id).open(mailbox, messageId, () -> data.forgetMessagesOf(id));
    }

    /** The download link of an attachment; Librus links attachments by message alone. */
    public String attachmentLink(String id, String messageId, String attachmentId) {
        return messages(id).attachmentLink(attachmentId, messageId);
    }

    /**
     * Sends a message or reply; the sent mailbox changes, so the child's cached lists are forgotten once it has been
     * posted, also when the send fails: an error after Librus stored the message tells the user to check the outbox,
     * which must not be an older copy. A failure before the post keeps them.
     */
    public SentMessage send(String id, OutgoingMessage message) {
        return messages(id).send(message, () -> data.forgetMessagesOf(id));
    }

    private MessagesClient messages(String id) {
        return children.account(id).messages();
    }
}
