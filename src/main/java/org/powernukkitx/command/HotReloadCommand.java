package org.powernukkitx.command;

import org.powernukkitx.plugin.hotreload.HotReloadManager;

/**
 * {@code /hotreload <plugin|all>}: reloads plugins from their JARs while the server keeps running.
 */
public class HotReloadCommand extends Command {

    private final HotReloadManager manager;

    public HotReloadCommand(HotReloadManager manager) {
        super("hotreload", "Reload plugins from their JAR files without a restart", "/hotreload <plugin|all>");
        this.setPermission("nukkit.command.hotreload");
        this.manager = manager;
    }

    @Override
    public boolean execute(CommandSender sender, String commandLabel, String[] args) {
        if (!this.testPermission(sender)) {
            return false;
        }
        if (args.length != 1) {
            sender.sendMessage(this.getUsage());
            return false;
        }
        if (args[0].equalsIgnoreCase("all")) {
            int reloaded = manager.reloadAll();
            sender.sendMessage("Reloaded " + reloaded + " plugin(s). Details are in the server log.");
            return true;
        }
        boolean ok = manager.reloadByName(args[0]);
        sender.sendMessage(ok ? "Reloaded " + args[0] + "." : "Could not reload " + args[0] + ". See the server log.");
        return ok;
    }
}
