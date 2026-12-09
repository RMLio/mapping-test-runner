package be.ugent.idlab.knows.mtr.engine;

import java.nio.file.Path;
import java.time.Duration;

/**
 * One engine run on one case.
 *
 * @param workDir       the working directory of the run: a copy of the case, which the engine may write to
 * @param mapping       the mapping file
 * @param baseIri       the base IRI
 * @param outputFile    where the engine writes the default output, a file or a directory
 * @param serialization the serialization of the default output, {@code nquads} or {@code ntriples}
 * @param timeout       the time the engine gets
 * @param variant       the selected variant of the engine's options, or null
 * @param logDir        a folder for the engine's console output
 * @param reportFile    where the engine may write its RER report
 */
public record RunRequest(Path workDir, Path mapping, String baseIri, Path outputFile, String serialization,
        Duration timeout, String variant, Path logDir, Path reportFile) {
}
