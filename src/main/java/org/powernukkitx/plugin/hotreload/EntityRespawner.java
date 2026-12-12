package org.powernukkitx.plugin.hotreload;

import org.powernukkitx.Server;
import org.powernukkitx.entity.Entity;
import org.powernukkitx.entity.custom.CustomEntity;
import org.powernukkitx.level.Level;
import org.powernukkitx.nbt.tag.CompoundTag;
import org.powernukkitx.registry.Registries;

import java.util.ArrayList;
import java.util.List;

/**
 * After a hot reload, moves live custom entities from the old class to the new one.
 * <p>
 * An entity keeps a reference to its class, so an entity spawned by the old version would keep running
 * old code. Each such entity is saved, removed, and spawned again from its saved data using the class the
 * registry now points at. The entity keeps its position and state. Its runtime id is unchanged, so clients
 * need no resync.
 */
final class EntityRespawner {

    private EntityRespawner() {
    }

    /**
     * @param oldLoader the class loader of the old plugin version
     * @param server    the running server, whose levels are searched
     * @return the number of entities moved
     */
    static int respawnFrom(ClassLoader oldLoader, Server server) {
        int moved = 0;
        for (Level level : server.getLevels().values()) {
            List<Entity> stale = new ArrayList<>();
            for (Entity entity : level.getEntities()) {
                if (entity instanceof CustomEntity && entity.getClass().getClassLoader() == oldLoader) {
                    stale.add(entity);
                }
            }
            for (Entity entity : stale) {
                if (respawn(entity)) {
                    moved++;
                }
            }
        }
        return moved;
    }

    private static boolean respawn(Entity entity) {
        entity.saveNBT();
        CompoundTag nbt = entity.getNbt().copy();
        String id = entity.getIdentifier();
        var chunk = entity.chunk;
        entity.close();
        Entity fresh = Registries.ENTITY.provideEntity(id, chunk, nbt);
        if (fresh == null) {
            return false;
        }
        fresh.spawnToAll();
        return true;
    }
}
