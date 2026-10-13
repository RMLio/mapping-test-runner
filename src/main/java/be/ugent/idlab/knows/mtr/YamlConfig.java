package be.ugent.idlab.knows.mtr;

import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.dataformat.yaml.YAMLFactory;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

/** Reads the YAML configuration files and checks their shape, so that a typo fails instead of being ignored. */
public final class YamlConfig {
    private static final ObjectMapper YAML = new ObjectMapper(
            YAMLFactory.builder().enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION).build());

    private YamlConfig() {
    }

    /** Reads a YAML file; the document must be a mapping. */
    public static JsonNode read(Path file) {
        try {
            JsonNode root = YAML.readTree(Files.readString(file));
            if (root == null || !root.isObject()) {
                throw new MtrException(file + ": expected a YAML mapping");
            }
            return root;
        } catch (IOException e) {
            throw new MtrException("cannot read " + file + ": " + e.getMessage(), e);
        }
    }

    /** Checks that a node is a mapping, with only the allowed keys unless those are null, and returns it. */
    public static JsonNode object(JsonNode node, String where, Set<String> allowedKeys) {
        if (node == null || !node.isObject()) {
            throw new MtrException(where + ": expected a mapping");
        }
        for (Iterator<String> names = node.fieldNames(); names.hasNext();) {
            String name = names.next();
            if (allowedKeys != null && !allowedKeys.contains(name)) {
                throw new MtrException(where + ": unknown key '" + name + "' (allowed: "
                        + String.join(", ", allowedKeys.stream().sorted().toList()) + ")");
            }
        }
        return node;
    }

    /** Returns a string value, or null when the key is absent or null; a required key must be present. */
    public static String string(JsonNode parent, String key, String where, boolean required) {
        JsonNode node = parent.get(key);
        if (node == null || node.isNull()) {
            if (required) {
                throw new MtrException(where + ": missing '" + key + "'");
            }
            return null;
        }
        if (!node.isValueNode()) {
            throw new MtrException(where + "." + key + ": expected a string");
        }
        return node.asText();
    }

    /** Returns a list of strings, or an empty list when the key is absent; a single string is a list of one. */
    public static List<String> strings(JsonNode parent, String key, String where) {
        JsonNode node = parent.get(key);
        List<String> result = new ArrayList<>();
        if (node == null || node.isNull()) {
            return result;
        }
        if (node.isValueNode()) {
            result.add(node.asText());
        } else if (node.isArray()) {
            for (JsonNode item : node) {
                if (!item.isValueNode() || item.isNull()) {
                    throw new MtrException(where + "." + key + ": expected a list of strings");
                }
                result.add(item.asText());
            }
        } else {
            throw new MtrException(where + "." + key + ": expected a list of strings");
        }
        return result;
    }
}
