package be.ugent.idlab.knows.mtr.corpus;

import java.util.Map;

/**
 * The overlay of a corpus: what the upstream metadata lacks.
 *
 * @param name         the corpus name
 * @param source       where the corpus comes from, or null
 * @param reportModule the name in the implementation report's module list, or null when the corpus is not reported
 * @param baseIri      the base IRI of cases that name none
 * @param cases        the per-case entries, by case id
 */
public record Overlay(String name, Source source, String reportModule, String baseIri, Map<String, CaseOverlay> cases) {

    /** Keeps an immutable copy of the map. */
    public Overlay {
        cases = Map.copyOf(cases);
    }
    /** The base IRI that rml-core's manifest uses. */
    public static final String DEFAULT_BASE_IRI = "http://example.com/";

    /** Returns the overlay of a corpus folder without an overlay file. */
    public static Overlay none(String name) {
        return new Overlay(name, null, null, DEFAULT_BASE_IRI, Map.of());
    }
}
