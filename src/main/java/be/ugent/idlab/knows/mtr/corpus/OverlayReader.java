package be.ugent.idlab.knows.mtr.corpus;

import be.ugent.idlab.knows.mtr.MtrException;
import be.ugent.idlab.knows.mtr.Rer;
import be.ugent.idlab.knows.mtr.YamlConfig;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Reads the overlay of a corpus, a YAML file. Unknown keys are errors, so that a typo fails. */
public final class OverlayReader {
    /** The services a case can require. */
    public static final Set<String> SERVICES =
            Set.of("mysql", "postgresql", "sqlserver", "kafka", "websocket", "mqtt", "internet");

    private static final Set<String> ROOT_KEYS = Set.of("name", "source", "report-module", "defaults", "cases");
    private static final Set<String> SOURCE_KEYS = Set.of("repo", "commit", "path");
    private static final Set<String> DEFAULTS_KEYS = Set.of("base-iri");
    private static final Set<String> CASE_KEYS = Set.of("requires", "deferred", "adaptation", "stream", "expected-error");
    private static final Set<String> ADAPTATION_KEYS = Set.of("error", "reason", "issue", "outputs", "files");
    private static final Set<String> STREAM_KEYS = Set.of("topic", "messages");

    private OverlayReader() {
    }

    /**
     * Reads an overlay file.
     *
     * @param file the YAML file; relative adaptation file folders are resolved against its folder
     * @return the overlay
     */
    public static Overlay read(Path file) {
        String where = file.toString();
        JsonNode root = YamlConfig.object(YamlConfig.read(file), where, ROOT_KEYS);
        String name = YamlConfig.string(root, "name", where, true);
        Source source = source(root.get("source"), where + ": source");
        String reportModule = YamlConfig.string(root, "report-module", where, false);
        String baseIri = Overlay.DEFAULT_BASE_IRI;
        if (root.has("defaults")) {
            JsonNode defaults = YamlConfig.object(root.get("defaults"), where + ": defaults", DEFAULTS_KEYS);
            String configured = YamlConfig.string(defaults, "base-iri", where + ": defaults", false);
            baseIri = configured != null ? configured : baseIri;
        }
        Map<String, CaseOverlay> cases = new LinkedHashMap<>();
        if (root.has("cases") && !root.get("cases").isNull()) {
            Path folder = file.toAbsolutePath().getParent();
            YamlConfig.object(root.get("cases"), where + ": cases", null);
            root.get("cases").fields().forEachRemaining(
                    e -> cases.put(e.getKey(), caseOverlay(e.getValue(), where + ": case " + e.getKey(), folder)));
        }
        return new Overlay(name, source, reportModule, baseIri, cases);
    }

    private static Source source(JsonNode node, String where) {
        if (node == null || node.isNull()) {
            return null;
        }
        YamlConfig.object(node, where, SOURCE_KEYS);
        return new Source(YamlConfig.string(node, "repo", where, true), YamlConfig.string(node, "commit", where, true),
                YamlConfig.string(node, "path", where, false));
    }

    private static CaseOverlay caseOverlay(JsonNode node, String where, Path folder) {
        YamlConfig.object(node, where, CASE_KEYS);
        List<String> requires = YamlConfig.strings(node, "requires", where);
        for (String service : requires) {
            if (!SERVICES.contains(service)) {
                throw new MtrException(where + ": unknown service '" + service + "' (known: "
                        + String.join(", ", SERVICES.stream().sorted().toList()) + ")");
            }
        }
        String deferred = YamlConfig.string(node, "deferred", where, false);
        if (deferred != null && deferred.isBlank()) {
            throw new MtrException(where + ": 'deferred' needs a reason");
        }
        Adaptation adaptation = node.has("adaptation") ? adaptation(node.get("adaptation"), where + ".adaptation", folder)
                : null;
        StreamFeed stream = null;
        if (node.has("stream")) {
            JsonNode feed = YamlConfig.object(node.get("stream"), where + ".stream", STREAM_KEYS);
            stream = new StreamFeed(YamlConfig.string(feed, "topic", where + ".stream", false),
                    YamlConfig.strings(feed, "messages", where + ".stream"));
            if (stream.messages().isEmpty()) {
                throw new MtrException(where + ".stream: 'messages' names no file");
            }
        }
        String expectedError = YamlConfig.string(node, "expected-error", where, false);
        return new CaseOverlay(requires, deferred, adaptation, stream,
                expectedError == null ? null : Rer.errorClass(expectedError, where + ".expected-error"));
    }

    private static Adaptation adaptation(JsonNode node, String where, Path folder) {
        YamlConfig.object(node, where, ADAPTATION_KEYS);
        String error = YamlConfig.string(node, "error", where, false);
        if (error != null && !error.equals("true") && !error.equals("false")) {
            throw new MtrException(where + ": 'error' must be true or false, got '" + error + "'");
        }
        String reason = YamlConfig.string(node, "reason", where, true);
        String issue = YamlConfig.string(node, "issue", where, false);
        List<String> outputs = node.has("outputs") ? YamlConfig.strings(node, "outputs", where) : null;
        String files = YamlConfig.string(node, "files", where, false);
        Path filesDir = null;
        if (files != null) {
            filesDir = folder.resolve(files).normalize();
            if (!Files.isDirectory(filesDir)) {
                throw new MtrException(where + ": the 'files' folder " + filesDir + " does not exist");
            }
        }
        if (error == null && outputs == null && filesDir == null) {
            throw new MtrException(where + ": an adaptation changes 'error', 'outputs' or 'files'");
        }
        return new Adaptation(error == null ? null : Boolean.valueOf(error), reason, issue, outputs, filesDir);
    }
}
