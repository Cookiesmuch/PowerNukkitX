package org.powernukkitx.plugin.hotreload;

import org.powernukkitx.Server;
import org.powernukkitx.Player;
import org.powernukkitx.inventory.Inventory;
import org.powernukkitx.item.Item;
import org.powernukkitx.nbt.tag.CompoundTag;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * After a hot reload, moves items of the old class in online players' inventories to the new class.
 * <p>
 * An item instance keeps the class it was built from. Each such item is replaced by a new instance from the
 * registry, with its count and NBT copied across. Only the main inventory is handled. Items on the ground and
 * in containers keep the old class until they are touched again.
 */
final class ItemRespawner {

    private ItemRespawner() {
    }

    /**
     * @param oldLoader the class loader of the old plugin version
     * @param server    the running server
     * @return the number of items moved
     */
    static int respawnFrom(ClassLoader oldLoader, Server server) {
        int moved = 0;
        for (Player player : server.getOnlinePlayers().values()) {
            Inventory inventory = player.getInventory();
            List<Map.Entry<Integer, Item>> stale = new ArrayList<>();
            for (Map.Entry<Integer, Item> entry : inventory.getContents().entrySet()) {
                if (entry.getValue().getClass().getClassLoader() == oldLoader) {
                    stale.add(entry);
                }
            }
            for (Map.Entry<Integer, Item> entry : stale) {
                Item old = entry.getValue();
                Item fresh = Item.get(old.getId());
                fresh.setCount(old.getCount());
                CompoundTag tag = old.getNbt();
                if (tag != null) {
                    fresh.setNbt(tag.copy());
                }
                inventory.setItem(entry.getKey(), fresh, true);
                moved++;
            }
        }
        return moved;
    }
}
