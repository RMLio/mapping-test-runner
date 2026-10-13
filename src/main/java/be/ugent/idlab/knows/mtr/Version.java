package be.ugent.idlab.knows.mtr;

import java.io.IOException;
import java.io.InputStream;
import java.util.Properties;

/** The version of this runner, taken from the build. */
public final class Version {
    private static final String VALUE = read();

    private Version() {
    }

    /** Returns the runner version, or {@code unknown} when the build resource is missing. */
    public static String get() {
        return VALUE;
    }

    private static String read() {
        try (InputStream in = Version.class.getResourceAsStream("/mtr.properties")) {
            if (in != null) {
                Properties properties = new Properties();
                properties.load(in);
                return properties.getProperty("version", "unknown");
            }
        } catch (IOException e) {
            // falls through to unknown
        }
        return "unknown";
    }
}
