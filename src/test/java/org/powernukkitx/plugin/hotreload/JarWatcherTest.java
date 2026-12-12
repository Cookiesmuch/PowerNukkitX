package org.powernukkitx.plugin.hotreload;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

@DisplayName("JarWatcher debounce and validity")
class JarWatcherTest {

    @TempDir
    Path dir;

    private static void writeJar(File file, String payload) throws Exception {
        try (OutputStream out = Files.newOutputStream(file.toPath());
             JarOutputStream jos = new JarOutputStream(out)) {
            jos.putNextEntry(new JarEntry("data.txt"));
            jos.write(payload.getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();
        }
    }

    @Test
    @DisplayName("a new JAR is reported only after it has been still for the stable window")
    void reportsAfterStableWindow() throws Exception {
        List<File> ready = new ArrayList<>();
        JarWatcher watcher = new JarWatcher(dir.toFile(), 1000, ready::add);
        writeJar(dir.resolve("a.jar").toFile(), "one");

        watcher.scan(0);
        Assertions.assertTrue(ready.isEmpty(), "first sight must not report");
        watcher.scan(500);
        Assertions.assertTrue(ready.isEmpty(), "still inside the window");
        watcher.scan(1000);
        Assertions.assertEquals(1, ready.size());
        watcher.scan(5000);
        Assertions.assertEquals(1, ready.size(), "an unchanged JAR is reported once");
    }

    @Test
    @DisplayName("a JAR that keeps changing is not reported until it settles")
    void waitsForCopyToFinish() throws Exception {
        List<File> ready = new ArrayList<>();
        JarWatcher watcher = new JarWatcher(dir.toFile(), 1000, ready::add);
        File jar = dir.resolve("b.jar").toFile();

        writeJar(jar, "a");
        watcher.scan(0);
        writeJar(jar, "a much longer payload that is still being copied");
        watcher.scan(900);
        watcher.scan(1500);
        Assertions.assertTrue(ready.isEmpty(), "the window restarts after the last change");
        watcher.scan(2600);
        Assertions.assertEquals(1, ready.size());
    }

    @Test
    @DisplayName("a changed JAR is reported again once it settles")
    void reportsNewVersion() throws Exception {
        List<File> ready = new ArrayList<>();
        JarWatcher watcher = new JarWatcher(dir.toFile(), 1000, ready::add);
        File jar = dir.resolve("c.jar").toFile();

        writeJar(jar, "v1");
        watcher.scan(0);
        watcher.scan(1000);
        Assertions.assertEquals(1, ready.size());

        writeJar(jar, "version two, longer");
        watcher.scan(2000);
        watcher.scan(3000);
        Assertions.assertEquals(2, ready.size());
    }

    @Test
    @DisplayName("a file that is not a valid JAR is never reported")
    void skipsBrokenJar() throws Exception {
        List<File> ready = new ArrayList<>();
        JarWatcher watcher = new JarWatcher(dir.toFile(), 0, ready::add);
        Files.writeString(dir.resolve("broken.jar"), "not a zip", StandardCharsets.UTF_8);

        watcher.scan(0);
        watcher.scan(10);
        Assertions.assertTrue(ready.isEmpty());
    }

    @Test
    @DisplayName("non-jar files are ignored")
    void ignoresOtherFiles() throws Exception {
        List<File> ready = new ArrayList<>();
        JarWatcher watcher = new JarWatcher(dir.toFile(), 0, ready::add);
        Files.writeString(dir.resolve("notes.txt"), "hi", StandardCharsets.UTF_8);

        watcher.scan(0);
        watcher.scan(10);
        Assertions.assertTrue(ready.isEmpty());
    }
}
