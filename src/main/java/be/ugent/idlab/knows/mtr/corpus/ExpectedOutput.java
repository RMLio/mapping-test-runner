package be.ugent.idlab.knows.mtr.corpus;

/**
 * An output file a case expects.
 *
 * @param file          the path relative to the case folder; for a logical target also relative to the working directory
 * @param mediaType     the media type, or null to go by the file extension
 * @param defaultOutput whether it is the default output ({@code default.*} or {@code output.*}) rather than a logical target
 */
public record ExpectedOutput(String file, String mediaType, boolean defaultOutput) {

    /** Creates an expected output, deciding from its name whether it is the default output. */
    public static ExpectedOutput of(String file, String mediaType) {
        return new ExpectedOutput(file, mediaType, file.startsWith("default.") || file.startsWith("output."));
    }
}
