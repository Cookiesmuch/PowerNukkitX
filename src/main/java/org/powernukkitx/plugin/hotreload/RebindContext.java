package org.powernukkitx.plugin.hotreload;

import org.powernukkitx.plugin.Plugin;

/**
 * Marks the plugin that is being hot reloaded, while its new version loads and enables.
 * <p>
 * Registries check this during registration. A custom entity, block or item that was already registered
 * under the same identifier is rebound to the new class instead of being rejected as a duplicate, so the
 * plugin's own code does not change. Main thread only.
 */
public final class RebindContext {

    private static String plugin;
    private static boolean paletteChanged;

    private RebindContext() {
    }

    /** Starts rebinding for the plugin with this name. */
    public static void begin(String pluginName) {
        plugin = pluginName;
    }

    /** Stops rebinding. */
    public static void end() {
        plugin = null;
    }

    /** Records that a block palette change was applied, which connected clients see only after a rejoin. */
    public static void markPaletteChanged() {
        paletteChanged = true;
    }

    /** Returns whether a palette change was recorded since the last call, and clears the record. */
    public static boolean consumePaletteChanged() {
        boolean was = paletteChanged;
        paletteChanged = false;
        return was;
    }

    /** True while the given plugin is being hot reloaded. */
    public static boolean isRebinding(Plugin candidate) {
        return plugin != null && candidate != null && plugin.equals(candidate.getDescription().getName());
    }
}
