package fr.helix.spawnerrush.core.command;

import static fr.helix.spawnerrush.core.message.Messages.value;

import fr.helix.spawnerrush.core.SpawnerRushCore;
import fr.helix.spawnerrush.core.database.Database;
import java.util.List;
import java.util.Locale;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;

/** /srcore status | reload */
public final class CoreCommand implements TabExecutor {

    public static final String PERMISSION = "spawnerrush.core.admin";

    private final SpawnerRushCore plugin;

    public CoreCommand(SpawnerRushCore plugin) {
        this.plugin = plugin;
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (!sender.hasPermission(PERMISSION)) {
            plugin.messages().send(sender, "no-permission");
            return true;
        }
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        switch (sub) {
            case "status" -> {
                Database.PoolStats stats = plugin.database().stats();
                plugin.getServer().getScheduler().runTaskAsynchronously(plugin, () -> {
                    boolean ok = plugin.database().ping();
                    plugin.messages().send(sender, ok ? "status-ok" : "status-down",
                            value("active", stats.active()), value("idle", stats.idle()),
                            value("total", stats.total()), value("waiting", stats.waiting()));
                });
            }
            case "reload" -> {
                plugin.reloadFiles();
                plugin.messages().send(sender, "reloaded");
            }
            default -> plugin.messages().send(sender, "usage", value("label", label));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission(PERMISSION)) {
            return List.of("status", "reload").stream().filter(s -> s.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        }
        return List.of();
    }
}
