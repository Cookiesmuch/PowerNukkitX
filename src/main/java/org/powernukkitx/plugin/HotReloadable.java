package org.powernukkitx.plugin;

import java.util.Map;

/**
 * Lets a plugin carry state across a live hot reload.
 * <p>
 * When its JAR changes, the old plugin instance is asked to save its state, the old plugin is unloaded,
 * the new JAR is loaded and enabled, and the new instance is asked to restore that state.
 * <p>
 * The state map crosses class loaders, so it may hold only JDK types: {@link String}, the boxed
 * primitives, {@link java.util.List}, {@link java.util.Map} and arrays of those. Objects of the
 * plugin's own classes must not be stored, because the new version cannot read them.
 */
public interface HotReloadable {

    /**
     * Called on the old instance before it is unloaded. Put everything the new version needs into {@code state}.
     *
     * @param state an empty map to fill
     */
    default void onHotReloadSave(Map<String, Object> state) {
    }

    /**
     * Called on the new instance after it is enabled, with the map that {@link #onHotReloadSave(Map)} filled.
     *
     * @param state the saved state
     */
    default void onHotReloadRestore(Map<String, Object> state) {
    }
}
