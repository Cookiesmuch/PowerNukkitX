package org.powernukkitx.plugin.hotreload;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.powernukkitx.Server;
import org.powernukkitx.ServerMockFixture;
import org.powernukkitx.TestPluginManager;
import org.powernukkitx.command.SimpleCommandMap;
import org.powernukkitx.plugin.JavaPluginLoader;
import org.powernukkitx.plugin.Plugin;
import org.powernukkitx.plugin.PluginManager;
import org.powernukkitx.plugin.service.ServiceManager;
import org.powernukkitx.utils.MainLogger;

import javax.tools.ToolProvider;
import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * The edit case of hot reload: a plugin is already loaded, its JAR is replaced by an edited version, and the
 * watcher's path reloads it in place. The new version must run its own code, and state saved by the old version
 * must reach the new one.
 */
@DisplayName("Hot reload of an edited, already loaded plugin")
class HotReloadEditTest {

    private static final String NAME = "HotReloadEdit";

    @TempDir
    Path tempDir;

    private Server server;
    private PluginManager originalPluginManager;
    private SimpleCommandMap originalCommandMap;
    private ServiceManager originalServiceManager;
    private MainLogger originalLogger;
    private PluginManager pluginManager;
    private HotReloadManager manager;
    private File jar;

    @BeforeEach
    void setUp() throws Exception {
        server = ServerMockFixture.server;
        originalPluginManager = server.getPluginManager();
        originalCommandMap = server.getCommandMap();
        originalServiceManager = server.getServiceManager();
        originalLogger = server.getLogger();

        SimpleCommandMap commandMap = new SimpleCommandMap(server);
        pluginManager = new TestPluginManager(server, commandMap);
        pluginManager.registerInterface(JavaPluginLoader.class);
        doReturn(commandMap).when(server).getCommandMap();
        doReturn(pluginManager).when(server).getPluginManager();
        doReturn(mock(ServiceManager.class)).when(server).getServiceManager();
        doReturn(mock(MainLogger.class)).when(server).getLogger();

        manager = new HotReloadManager(server, tempDir.toFile(), 0);
        jar = tempDir.resolve("edit.jar").toFile();
        writeJar("1", 41);
    }

    @AfterEach
    void tearDown() {
        Plugin leftover = pluginManager.getPlugins().get(NAME);
        if (leftover != null) {
            pluginManager.unloadPlugin(leftover);
        }
        doReturn(originalPluginManager).when(server).getPluginManager();
        doReturn(originalCommandMap).when(server).getCommandMap();
        doReturn(originalServiceManager).when(server).getServiceManager();
        doReturn(originalLogger).when(server).getLogger();
    }

    @Test
    @DisplayName("replacing a loaded plugin's JAR runs the new code and hands over saved state")
    void editedJarReplacesLoadedPlugin() throws Exception {
        Plugin first = pluginManager.loadPlugin(jar);
        Assertions.assertNotNull(first);
        pluginManager.enablePlugin(first);
        Assertions.assertEquals("1", version(first));

        writeJar("2", 0);
        Assertions.assertTrue(manager.reloadFile(jar), "the edited JAR must reload in place");

        Plugin second = pluginManager.getPlugins().get(NAME);
        Assertions.assertNotNull(second);
        Assertions.assertTrue(second.isEnabled());
        Assertions.assertNotSame(first.getClass().getClassLoader(), second.getClass().getClassLoader());
        Assertions.assertEquals("2", version(second), "the new JAR must run, not the old classes");
        Assertions.assertEquals("41", restored(second), "state saved by the old version must reach the new one");
    }

    @Test
    @DisplayName("a JAR that matches no loaded plugin loads as a new plugin")
    void newJarLoads() throws Exception {
        Assertions.assertTrue(manager.reloadFile(jar));
        Plugin loaded = pluginManager.getPlugins().get(NAME);
        Assertions.assertNotNull(loaded);
        Assertions.assertTrue(loaded.isEnabled());
        Assertions.assertEquals("1", version(loaded));
    }

    @Test
    @DisplayName("reloadAll skips the internal plugin and never aborts on it")
    void reloadAllSkipsInternalPlugin() throws Exception {
        Plugin first = pluginManager.loadPlugin(jar);
        pluginManager.enablePlugin(first);
        pluginManager.getPlugins().put("PowerNukkitX", org.powernukkitx.plugin.InternalPlugin.INSTANCE);

        writeJar("2", 0);
        Assertions.assertEquals(1, manager.reloadAll(), "only the probe plugin is reloaded");
        Assertions.assertEquals("2", version(pluginManager.getPlugins().get(NAME)));
        pluginManager.getPlugins().remove("PowerNukkitX");
    }

    private static String version(Plugin plugin) throws Exception {
        return (String) plugin.getClass().getMethod("version").invoke(null);
    }

    private static String restored(Plugin plugin) throws Exception {
        return (String) plugin.getClass().getMethod("restored").invoke(null);
    }

    private void writeJar(String version, int savedCount) throws Exception {
        Path src = tempDir.resolve("src-" + version);
        Path classes = tempDir.resolve("classes-" + version);
        Files.createDirectories(src);
        Files.createDirectories(classes);
        Path source = src.resolve(NAME + ".java");
        Files.writeString(source, probeSource(version, savedCount), StandardCharsets.UTF_8);
        int status = ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-d", classes.toString(), "-cp", System.getProperty("java.class.path"), source.toString());
        Assertions.assertEquals(0, status, "probe must compile");
        try (OutputStream out = Files.newOutputStream(jar.toPath());
             JarOutputStream jos = new JarOutputStream(out)) {
            jos.putNextEntry(new JarEntry("powernukkitx.yml"));
            jos.write(("name: " + NAME + "\nmain: " + NAME + "\nversion: \"" + version + ".0.0\"\napi: [\"3.0.0\"]\n")
                    .getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();
            jos.putNextEntry(new JarEntry(NAME + ".class"));
            jos.write(Files.readAllBytes(classes.resolve(NAME + ".class")));
            jos.closeEntry();
        }
    }

    private static String probeSource(String version, int savedCount) {
        return """
                import org.powernukkitx.plugin.HotReloadable;
                import org.powernukkitx.plugin.PluginBase;
                import java.util.Map;

                public class %s extends PluginBase implements HotReloadable {
                    private static String restored = "none";

                    public static String version() {
                        return "%s";
                    }

                    public static String restored() {
                        return restored;
                    }

                    @Override
                    public void onHotReloadSave(Map<String, Object> state) {
                        state.put("count", "%d");
                    }

                    @Override
                    public void onHotReloadRestore(Map<String, Object> state) {
                        restored = String.valueOf(state.get("count"));
                    }
                }
                """.formatted(NAME, version, savedCount);
    }
}
