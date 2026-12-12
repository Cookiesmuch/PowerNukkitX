package org.powernukkitx.plugin;

import org.powernukkitx.Server;
import org.powernukkitx.ServerMockFixture;
import org.powernukkitx.TestPluginManager;
import org.powernukkitx.command.Command;
import org.powernukkitx.command.PluginIdentifiableCommand;
import org.powernukkitx.command.SimpleCommandMap;
import org.powernukkitx.plugin.service.ServiceManager;
import org.powernukkitx.utils.MainLogger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.tools.ToolProvider;
import java.io.File;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarEntry;
import java.util.jar.JarOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.jar.Manifest;

import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;

/**
 * Covers {@link PluginManager#unloadPlugin(Plugin)} and {@link PluginManager#reloadPlugin(Plugin)}:
 * a reloaded JAR must run its own classes and commands, and an unloaded plugin must leave
 * nothing behind that the old version owned.
 * <p>
 * The probe plugin is compiled and packed into a JAR at test time, so the test does not depend
 * on any checked-in binary.
 */
@DisplayName("Plugin unload and hot reload")
class PluginHotReloadTest {

    private static final String PLUGIN_NAME = "HotReloadProbe";
    private static final String COMMAND_NAME = "cwhotreloadprobe";

    @TempDir
    Path tempDir;

    private Server server;
    private PluginManager originalPluginManager;
    private SimpleCommandMap originalCommandMap;
    private ServiceManager originalServiceManager;
    private MainLogger originalLogger;
    private SimpleCommandMap commandMap;
    private PluginManager pluginManager;
    private File jar;

    @BeforeEach
    void setUp() throws Exception {
        // The shared fixture mocks its command map, which cannot show what a plugin registered.
        // Use a real command map and plugin manager for this test, and restore the fixture after.
        server = ServerMockFixture.server;
        originalPluginManager = ServerMockFixture.pluginManager;
        originalCommandMap = server.getCommandMap();
        originalServiceManager = server.getServiceManager();
        originalLogger = server.getLogger();
        commandMap = new SimpleCommandMap(server);
        pluginManager = new TestPluginManager(server, commandMap);
        pluginManager.registerInterface(JavaPluginLoader.class);
        doReturn(commandMap).when(server).getCommandMap();
        doReturn(pluginManager).when(server).getPluginManager();
        // The fixture leaves these null; disabling and reloading use them on a real server.
        doReturn(mock(ServiceManager.class)).when(server).getServiceManager();
        doReturn(mock(MainLogger.class)).when(server).getLogger();
        jar = tempDir.resolve("probe.jar").toFile();
        writeProbeJar("1");
    }

    @AfterEach
    void tearDown() {
        Plugin leftover = pluginManager.getPlugins().get(PLUGIN_NAME);
        if (leftover != null) {
            pluginManager.unloadPlugin(leftover);
        }
        doReturn(originalCommandMap).when(server).getCommandMap();
        doReturn(originalPluginManager).when(server).getPluginManager();
        doReturn(originalServiceManager).when(server).getServiceManager();
        doReturn(originalLogger).when(server).getLogger();
    }

    @Test
    @DisplayName("reload runs the new JAR's classes and swaps the owned command")
    void reloadRunsNewClassesAndSwapsCommand() throws Exception {
        Plugin first = pluginManager.loadPlugin(jar);
        Assertions.assertNotNull(first, "probe v1 should load");
        pluginManager.enablePlugin(first);
        Assertions.assertEquals("1", probeVersion(first));
        Assertions.assertEquals(1, ownedCommands(first).size());

        writeProbeJar("2");
        pluginManager.reloadPlugin(first);

        Plugin second = pluginManager.getPlugins().get(PLUGIN_NAME);
        Assertions.assertNotNull(second, "probe should be registered again after reload");
        Assertions.assertNotSame(first, second);
        Assertions.assertTrue(second.isEnabled());
        Assertions.assertNotSame(first.getClass().getClassLoader(), second.getClass().getClassLoader(),
                "the reloaded plugin must come from a fresh class loader");
        Assertions.assertEquals("2", probeVersion(second), "reload must not keep the old classes");
        Assertions.assertEquals(1, ownedCommands(second).size(),
                "old command must be unregistered and the new one registered exactly once");
    }

    @Test
    @DisplayName("unload removes the plugin, its commands and its classes")
    void unloadRemovesEverything() throws Exception {
        Plugin plugin = pluginManager.loadPlugin(jar);
        pluginManager.enablePlugin(plugin);
        Assertions.assertEquals(1, ownedCommands(plugin).size());
        String probeClass = plugin.getClass().getName();

        pluginManager.unloadPlugin(plugin);

        Assertions.assertFalse(plugin.isEnabled());
        Assertions.assertNull(pluginManager.getPlugins().get(PLUGIN_NAME));
        Assertions.assertTrue(ownedCommands(plugin).isEmpty(), "no command may still point at the plugin");
        Assertions.assertNull(commandMap.getCommand(COMMAND_NAME),
                "the probe command name should be free again");
        Assertions.assertNull(((JavaPluginLoader) plugin.getPluginLoader()).getClassByName(probeClass),
                "classes of the unloaded plugin must be forgotten");
    }

    @Test
    @DisplayName("unload is idempotent and refuses the internal plugin")
    void unloadIsSafeToRepeat() throws Exception {
        Plugin plugin = pluginManager.loadPlugin(jar);
        pluginManager.enablePlugin(plugin);
        pluginManager.unloadPlugin(plugin);
        Assertions.assertDoesNotThrow(() -> pluginManager.unloadPlugin(plugin));
        Assertions.assertThrows(UnsupportedOperationException.class,
                () -> pluginManager.unloadPlugin(InternalPlugin.INSTANCE));
    }

    private static String probeVersion(Plugin plugin) throws Exception {
        return (String) plugin.getClass().getMethod("version").invoke(null);
    }

    /** Distinct commands owned by the plugin. A command is stored under its name and its prefixed name. */
    private List<Command> ownedCommands(Plugin plugin) {
        Set<Command> owned = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Command command : commandMap.getCommands().values()) {
            if (command instanceof PluginIdentifiableCommand id && id.getPlugin() == plugin) {
                owned.add(command);
            }
        }
        return new ArrayList<>(owned);
    }

    /** Compiles the probe plugin with the given version string and packs it into {@link #jar}. */
    private void writeProbeJar(String version) throws Exception {
        Path src = tempDir.resolve("src-" + version);
        Path classes = tempDir.resolve("classes-" + version);
        Files.createDirectories(src);
        Files.createDirectories(classes);

        Path source = src.resolve(PLUGIN_NAME + ".java");
        Files.writeString(source, probeSource(version), StandardCharsets.UTF_8);
        int status = ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-d", classes.toString(),
                "-cp", System.getProperty("java.class.path"),
                source.toString());
        Assertions.assertEquals(0, status, "probe plugin must compile");

        Manifest manifest = new Manifest();
        manifest.getMainAttributes().put(java.util.jar.Attributes.Name.MANIFEST_VERSION, "1.0");
        try (OutputStream out = Files.newOutputStream(jar.toPath());
             JarOutputStream jos = new JarOutputStream(out, manifest)) {
            jos.putNextEntry(new JarEntry("powernukkitx.yml"));
            jos.write(("name: " + PLUGIN_NAME + "\n"
                    + "main: " + PLUGIN_NAME + "\n"
                    + "version: \"" + version + ".0.0\"\n"
                    + "api: [\"3.0.0\"]\n").getBytes(StandardCharsets.UTF_8));
            jos.closeEntry();
            jos.putNextEntry(new JarEntry(PLUGIN_NAME + ".class"));
            jos.write(Files.readAllBytes(classes.resolve(PLUGIN_NAME + ".class")));
            jos.closeEntry();
        }
    }

    private static String probeSource(String version) {
        return """
                import org.powernukkitx.plugin.PluginBase;

                public class %s extends PluginBase {
                    public static String version() {
                        return "%s";
                    }

                    @Override
                    public void onEnable() {
                        getServer().getCommandMap().register("cw", new org.powernukkitx.command.PluginCommand<>("%s", this));
                    }
                }
                """.formatted(PLUGIN_NAME, version, COMMAND_NAME);
    }
}
