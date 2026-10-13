package be.ugent.idlab.knows.mtr.corpus;

/**
 * An input file of a case.
 *
 * @param file      the file name or reference as listed in {@code metadata.csv}
 * @param mediaType the media type of the input, or null
 */
public record CaseInput(String file, String mediaType) {
}
