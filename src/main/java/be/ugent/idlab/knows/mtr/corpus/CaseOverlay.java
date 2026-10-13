package be.ugent.idlab.knows.mtr.corpus;

import java.util.List;

/**
 * What an overlay says about one case.
 *
 * @param requires   the services the case needs
 * @param deferred   the reason the case is skipped in every run, or null
 * @param adaptation the adaptation of the case, or null
 * @param stream     the feed of a stream case, or null
 */
public record CaseOverlay(List<String> requires, String deferred, Adaptation adaptation, StreamFeed stream) {

    /** Keeps an immutable copy of the list. */
    public CaseOverlay {
        requires = List.copyOf(requires);
    }
}
