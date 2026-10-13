package be.ugent.idlab.knows.mtr.corpus;

import java.util.List;

/**
 * The messages that feed a stream case. Stream cases are read from the overlay; the harness that runs them is a later step.
 *
 * @param topic    the topic or channel to publish on, or null
 * @param messages the files holding the messages
 * @param split    how a single message file is split into messages, or null
 */
public record StreamFeed(String topic, List<String> messages, String split) {

    /** Keeps an immutable copy of the list. */
    public StreamFeed {
        messages = List.copyOf(messages);
    }
}
