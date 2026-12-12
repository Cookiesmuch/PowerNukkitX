package org.powernukkitx.plugin.hotreload;

import org.powernukkitx.Server;
import org.powernukkitx.command.HotReloadCommand;
import org.powernukkitx.event.plugin.PluginReloadEvent;
import org.powernukkitx.network.process.PlayerSessionHolder;
import org.powernukkitx.plugin.JavaPluginLoader;
import org.powernukkitx.plugin.HotReloadable;
import org.powernukkitx.plugin.InternalPlugin;
import org.powernukkitx.plugin.Plugin;
import org.powernukkitx.plugin.PluginManager;
import org.powernukkitx.scheduler.TaskHandler;
import lombok.extern.slf4j.Slf4j;

import java.io.File;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;

/**
 * Reloads plugins while the server runs.
 * <p>
 * A background task scans the plugins folder with a {@link JarWatcher}. Each JAR that settles is queued,
 * and a task on the main thread drains the queue, so plugins are only ever disabled and enabled on the main
 * thread. The {@code /hotreload} command uses the same path.
 * <p>
 * A reload is: fire {@link PluginReloadEvent} (cancellable), save state through {@link HotReloadable},
 * unload the old plugin with {@link PluginManager#unloadPlugin(Plugin)}, load and enable the new JAR, then
 * restore state. If the new JAR fails to load, the plugin stays unloaded and the failure is logged.
 */
@Slf4j
public final class HotReloadManager {

    private final Server server;
    private final PluginManager pluginManager;
    private final File folder;
    private final JarWatcher watcher;
    private final ConcurrentLinkedQueue<File> ready = new ConcurrentLinkedQueue<>();
    private TaskHandler scanTask;
    private TaskHandler drainTask;

    /**
     * @param server       the running server
     * @param folder       the plugins folder to watch
     * @param stableMillis how long a JAR must stay unchanged before it is reloaded
     */
    public HotReloadManager(Server server, File folder, long stableMillis) {
        this.server = server;
        this.pluginManager = server.getPluginManager();
        this.folder = folder;
        this.watcher = new JarWatcher(folder, stableMillis, ready::add);
    }

    /** Starts the watcher, the main-thread drain task and the {@code /hotreload} command. */
    public void start() {
        scanTask = server.getScheduler().scheduleRepeatingTask(
                () -> watcher.scan(System.currentTimeMillis()), 20, true);
        drainTask = server.getScheduler().scheduleRepeatingTask(this::drain, 10, false);
        server.getCommandMap().register("nukkit", new HotReloadCommand(this));
        log.info("Hot reload is watching {}", folder.getAbsolutePath());
    }

    /** Stops the watcher and drain task. */
    public void stop() {
        if (scanTask != null) {
            scanTask.cancel();
            scanTask = null;
        }
        if (drainTask != null) {
            drainTask.cancel();
            drainTask = null;
        }
        ready.clear();
    }

    /** Main thread only. Reloads every JAR the watcher has queued. */
    void drain() {
        File file;
        while ((file = ready.poll()) != null) {
            reloadFile(file);
        }
    }

    /**
     * Reloads the plugin whose name matches, from its own JAR. Main thread only.
     *
     * @param name the plugin name, as in its description, compared ignoring case
     * @return true when the plugin was reloaded
     */
    public boolean reloadByName(String name) {
        for (Plugin plugin : pluginManager.getPlugins().values()) {
            if (plugin.getDescription().getName().equalsIgnoreCase(name)) {
                return reloadPlugin(plugin);
            }
        }
        log.warn("Hot reload: no plugin named {}", name);
        return false;
    }

    /**
     * Reloads every Java plugin that is loaded. Main thread only.
     *
     * @return the number of plugins reloaded successfully
     */
    public int reloadAll() {
        int count = 0;
        for (Plugin plugin : new java.util.ArrayList<>(pluginManager.getPlugins().values())) {
            if (plugin == InternalPlugin.INSTANCE || plugin.getFile() == null) {
                continue;
            }
            try {
                if (reloadPlugin(plugin)) {
                    count++;
                }
            } catch (RuntimeException e) {
                log.error("Hot reload of {} failed; the other plugins are still reloaded", plugin.getDescription().getName(), e);
            }
        }
        return count;
    }

    /**
     * Handles one JAR from the watcher. A JAR that matches a loaded plugin reloads that plugin. A new JAR loads
     * as a new plugin. Main thread only.
     */
    boolean reloadFile(File file) {
        for (Plugin plugin : pluginManager.getPlugins().values()) {
            if (plugin.getFile() != null && plugin.getFile().getAbsoluteFile().equals(file.getAbsoluteFile())) {
                return reloadPlugin(plugin);
            }
        }
        Plugin fresh = pluginManager.loadPlugin(file);
        if (fresh == null) {
            log.error("Hot reload: {} is not a plugin, or it failed to load", file.getName());
            return false;
        }
        pluginManager.enablePlugin(fresh);
        log.info("Hot reload: loaded new plugin {}", fresh.getDescription().getName());
        return true;
    }

    /**
     * Sends every online player a transfer to this server, so their client reconnects and receives the current
     * block palette at login. The address the client uses is {@code -Dpnx.hotreload.transferHost} when set,
     * otherwise the server's configured IP. A wildcard bind address cannot be used, so that case is logged and
     * skipped rather than sending a transfer the client cannot follow.
     */
    private void transferPlayersToSelf() {
        String host = System.getProperty("pnx.hotreload.transferHost", server.getIp());
        if (host == null || host.isBlank() || host.equals("0.0.0.0") || host.equals("::")) {
            log.error("Hot reload cannot transfer players: set -Dpnx.hotreload.transferHost to the address clients use");
            return;
        }
        try {
            java.net.InetSocketAddress address = new java.net.InetSocketAddress(host, server.getPort());
            for (var online : server.getOnlinePlayers().values()) {
                online.transfer(address);
            }
        } catch (RuntimeException e) {
            log.error("Hot reload could not transfer players to {}:{}", host, server.getPort(), e);
        }
    }

    /** Main thread only. Reloads one plugin in place. */
    boolean reloadPlugin(Plugin plugin) {
        if (plugin == InternalPlugin.INSTANCE || plugin.getFile() == null
                || !(plugin.getPluginLoader() instanceof JavaPluginLoader)) {
            return false;
        }
        String name = plugin.getDescription().getName();
        PluginReloadEvent event = new PluginReloadEvent(plugin);
        pluginManager.callEvent(event);
        if (event.isCancelled()) {
            log.info("Hot reload of {} was cancelled by a listener", name);
            return false;
        }

        File file = plugin.getFile();
        Map<String, Object> state = new HashMap<>();
        if (plugin instanceof HotReloadable hook) {
            try {
                hook.onHotReloadSave(state);
            } catch (Throwable t) {
                log.error("Hot reload of {} aborted: onHotReloadSave failed, old version still running", name, t);
                return false;
            }
        }

        ClassLoader oldLoader = plugin.getPluginClassLoader();
        pluginManager.unloadPlugin(plugin);

        Plugin fresh;
        RebindContext.begin(name);
        try {
            fresh = pluginManager.loadPlugin(file);
            if (fresh == null) {
                log.error("Hot reload of {} failed: the new JAR did not load. The plugin is unloaded.", name);
                return false;
            }
            pluginManager.enablePlugin(fresh);
        } finally {
            RebindContext.end();
        }

        if (fresh instanceof HotReloadable hook) {
            try {
                hook.onHotReloadRestore(state);
            } catch (Throwable t) {
                log.error("Hot reload of {}: onHotReloadRestore failed, new version runs without its state", name, t);
            }
        }
        int respawned = EntityRespawner.respawnFrom(oldLoader, server);
        int items = ItemRespawner.respawnFrom(oldLoader, server);
        for (var online : server.getOnlinePlayers().values()) {
            PlayerSessionHolder.resyncCustomRegistries(online);
        }
        if (RebindContext.consumePaletteChanged()) {
            // Bedrock sends the block palette once, at login, so connected clients must reconnect to see new block states.
            log.warn("Hot reload of {} changed block states. Transferring connected players to this server to reload the palette.", name);
            transferPlayersToSelf();
        }
        log.info("Hot reload of {} finished, {} live entities and {} inventory items moved to the new version", name, respawned, items);
        return true;
    }
}
