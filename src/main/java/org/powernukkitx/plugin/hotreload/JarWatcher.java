package org.powernukkitx.plugin.hotreload;

import java.io.File;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.jar.JarFile;

/**
 * Watches a folder of plugin JARs and reports each JAR that has changed and then stayed still.
 * <p>
 * The watcher holds no thread of its own. The owner calls {@link #scan(long)} on a fixed interval.
 * A JAR is reported only after its size and modification time have been identical for at least
 * {@code stableMillis}. That keeps a half-written JAR from being loaded, because a copy in progress
 * keeps changing its size. Before reporting, the JAR must also open as a valid ZIP.
 * <p>
 * Each JAR is reported once per stable version. A later change makes it eligible again.
 */
public final class JarWatcher {

    /** Snapshot of a file as seen on one scan. */
    private record Snapshot(long size, long modified) {
    }

    /** Per-file tracking between scans. */
    private static final class Entry {
        Snapshot last;
        long stableSince;
        Snapshot delivered;
    }

    private final File folder;
    private final long stableMillis;
    private final Consumer<File> onReady;
    private final Map<String, Entry> entries = new HashMap<>();

    /**
     * @param folder       the folder to watch, normally the server's plugins folder
     * @param stableMillis how long a JAR must stay unchanged before it is reported
     * @param onReady      called with each JAR that has settled
     */
    public JarWatcher(File folder, long stableMillis, Consumer<File> onReady) {
        if (stableMillis < 0) {
            throw new IllegalArgumentException("stableMillis must not be negative");
        }
        this.folder = folder;
        this.stableMillis = stableMillis;
        this.onReady = onReady;
    }

    /**
     * Looks at the folder once.
     *
     * @param now the current time in milliseconds, passed in so tests can control it
     */
    public synchronized void scan(long now) {
        File[] files = folder.listFiles((dir, name) -> name.endsWith(".jar"));
        if (files == null) {
            return;
        }
        Map<String, Boolean> present = new HashMap<>();
        for (File file : files) {
            String key = file.getAbsolutePath();
            present.put(key, Boolean.TRUE);
            Snapshot snap = new Snapshot(file.length(), file.lastModified());
            Entry entry = entries.computeIfAbsent(key, k -> new Entry());

            if (!snap.equals(entry.last)) {
                entry.last = snap;
                entry.stableSince = now;
                continue;
            }
            if (snap.equals(entry.delivered)) {
                continue;
            }
            if (now - entry.stableSince < stableMillis) {
                continue;
            }
            if (!isValidJar(file)) {
                continue;
            }
            entry.delivered = snap;
            onReady.accept(file);
        }
        entries.keySet().removeIf(key -> !present.containsKey(key));
    }

    /** True when the file opens as a ZIP archive that holds at least one entry. */
    static boolean isValidJar(File file) {
        try (JarFile jar = new JarFile(file, false)) {
            return jar.size() > 0;
        } catch (IOException e) {
            return false;
        }
    }
}
