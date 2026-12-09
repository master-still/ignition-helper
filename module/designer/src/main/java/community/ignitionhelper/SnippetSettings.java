package community.ignitionhelper;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * The snippets in use: the starters until the user saves their own list, which is then kept per
 * user on this PC in {@code %USERPROFILE%\.ignition\master-ignition-helper\snippets.json} (the
 * common JSON snippet format). Saving the starters unchanged deletes the file.
 */
final class SnippetSettings {
    private static final Logger LOG = LoggerFactory.getLogger("IgnitionHelper");

    private static volatile List<Snippets.Snippet> current = Snippets.defaults();
    /** Why the file couldn't be read at start (the starters are used then), or null. */
    private static volatile String loadProblem;

    private SnippetSettings() {}

    static List<Snippets.Snippet> current() {
        return current;
    }

    static String loadProblem() {
        return loadProblem;
    }

    static Path file() {
        return ShortcutSettings.file().resolveSibling("snippets.json");
    }

    static void load() {
        Path f = file();
        loadProblem = null;
        if (!Files.isRegularFile(f)) {
            current = Snippets.defaults();
            return;
        }
        try {
            List<String> problems = new ArrayList<>();
            List<Snippets.Snippet> list = read(f, problems);
            for (String p : problems) LOG.warn("Master Ignition Helper: {}: {}", f, p);
            if (list.isEmpty() && !problems.isEmpty()) {
                loadProblem = String.join("; ", problems);
                current = Snippets.defaults();
            } else {
                current = Collections.unmodifiableList(list);
            }
            LOG.info("Master Ignition Helper: {} snippets from {}", current.size(), f);
        } catch (IOException | RuntimeException ex) {
            LOG.warn("Master Ignition Helper: can't read {}, using the starter snippets", f, ex);
            loadProblem = String.valueOf(ex);
            current = Snippets.defaults();
        }
    }

    static List<Snippets.Snippet> read(Path f, List<String> problems) throws IOException {
        return Snippets.fromJson(new String(Files.readAllBytes(f), StandardCharsets.UTF_8), problems);
    }

    static void write(List<Snippets.Snippet> list, Path f) throws IOException {
        if (f.getParent() != null) Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling(f.getFileName() + ".tmp");
        Files.write(tmp, Snippets.toJson(list).getBytes(StandardCharsets.UTF_8));
        Files.move(tmp, f, StandardCopyOption.REPLACE_EXISTING);
    }

    /** Use these from now on and keep them; the starters unchanged delete the file. */
    static void save(List<Snippets.Snippet> list) throws IOException {
        Path f = file();
        if (list.equals(Snippets.defaults())) Files.deleteIfExists(f);
        else write(list, f);
        current = Collections.unmodifiableList(new ArrayList<>(list));
        loadProblem = null;
        LOG.info("Master Ignition Helper: {} snippets saved", list.size());
    }
}
