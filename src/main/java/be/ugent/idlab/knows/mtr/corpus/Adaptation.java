package be.ugent.idlab.knows.mtr.corpus;

import java.nio.file.Path;
import java.util.List;

/**
 * The changes an overlay makes to an upstream case that is judged wrong.
 *
 * @param error   the corrected error flag, or null to keep upstream's
 * @param reason  why the case is adapted
 * @param issue   the upstream issue, or null
 * @param outputs the corrected expected output files, or null to keep upstream's
 * @param files   a folder whose files replace or add to the case folder, or null
 */
public record Adaptation(Boolean error, String reason, String issue, List<String> outputs, Path files) {

    /** Keeps an immutable copy of the list. */
    public Adaptation {
        outputs = outputs == null ? null : List.copyOf(outputs);
    }
}
