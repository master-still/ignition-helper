package community.ignitionhelper;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The keys in use: the shipped defaults plus this user's changes, kept per user on this PC in
 * {@code %USERPROFILE%\.ignition\master-ignition-helper\shortcuts.properties}. The file exists
 * only once someone changes a key in the shortcuts window, and holds only the changed actions.
 */
final class ShortcutSettings {
    private static final Logger LOG = LoggerFactory.getLogger("IgnitionHelper");

    private static volatile Shortcuts current = Shortcuts.defaults();

    private ShortcutSettings() {}

    static Shortcuts current() {
        return current;
    }

    static Path file() {
        return Paths.get(System.getProperty("user.home"), ".ignition", "master-ignition-helper", "shortcuts.properties");
    }

    /** Read the file (if there is one) at Designer start. Problems are logged, never fatal. */
    static void load() {
        Path f = file();
        if (!Files.isRegularFile(f)) {
            current = Shortcuts.defaults();
            return;
        }
        Properties p = new Properties();
        try (Reader r = Files.newBufferedReader(f, StandardCharsets.UTF_8)) {
            p.load(r);
        } catch (IOException | RuntimeException ex) {
            LOG.warn("Master Ignition Helper: can't read {}, using the default keys", f, ex);
            current = Shortcuts.defaults();
            return;
        }
        List<String> problems = new ArrayList<>();
        current = Shortcuts.load(p, problems);
        for (String pr : problems) LOG.warn("Master Ignition Helper: {}: {}", f, pr);
        LOG.info("Master Ignition Helper: keyboard shortcuts from {} ({} changed)", f, p.size());
    }

    /** Use these keys from now on and save them; all defaults deletes the file. */
    static void save(Shortcuts s) throws IOException {
        Path f = file();
        Properties p = s.toProperties();
        if (p.isEmpty()) {
            Files.deleteIfExists(f);
        } else {
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
            try (Writer w = Files.newBufferedWriter(tmp, StandardCharsets.UTF_8)) {
                p.store(w, " Master Ignition Helper keyboard shortcuts: only the ones changed from the defaults.\n"
                        + " Change them in the Designer: Master Ignition Helper > Keyboard Shortcuts.\n"
                        + " An empty value turns the action off. Delete this file to go back to the defaults.");
            }
            Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        }
        current = s;
        LOG.info("Master Ignition Helper: keyboard shortcuts saved ({} changed)", p.size());
    }
}
