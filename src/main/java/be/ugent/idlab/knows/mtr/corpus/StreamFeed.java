package be.ugent.idlab.knows.mtr.corpus;

import java.util.List;

/**
 * The messages that feed a stream case: one message per file, sent in order.
 *
 * @param topic    the topic to publish on, or null
 * @param messages the files of the case that hold the messages
 */
public record StreamFeed(String topic, List<String> messages) {

    /** Keeps an immutable copy of the list. */
    public StreamFeed {
        messages = List.copyOf(messages);
    }
}
