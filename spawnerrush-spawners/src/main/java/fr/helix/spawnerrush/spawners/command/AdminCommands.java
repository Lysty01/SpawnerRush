package fr.helix.spawnerrush.spawners.command;

import static fr.helix.spawnerrush.core.message.Messages.value;

import fr.helix.spawnerrush.economy.model.Account;
import fr.helix.spawnerrush.spawners.Permissions;
import fr.helix.spawnerrush.spawners.SpawnerRushSpawners;
import fr.helix.spawnerrush.spawners.item.Items;
import fr.helix.spawnerrush.spawners.model.BlockPos;
import fr.helix.spawnerrush.spawners.model.CollectorData;
import fr.helix.spawnerrush.spawners.model.SpawnerData;
import fr.helix.spawnerrush.spawners.storage.SpawnerService;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Callable;
import org.bukkit.Bukkit;
import org.bukkit.block.Block;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/**
 * /srspawner give|inspect|list|history|reload et /srcollector give|inspect|list|history.
 * Une permission par sous-commande. Toutes les lectures base de données se font hors du thread principal.
 */
public final class AdminCommands implements TabExecutor {

    private static final int PAGE = 10;
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());
    private static final Map<String, String> SPAWNER_PERMS = Map.of(
            "give", Permissions.SPAWNER_GIVE, "inspect", Permissions.SPAWNER_INSPECT, "list", Permissions.SPAWNER_LIST,
            "history", Permissions.SPAWNER_HISTORY, "reload", Permissions.SPAWNER_RELOAD);
    private static final Map<String, String> COLLECTOR_PERMS = Map.of(
            "give", Permissions.COLLECTOR_GIVE, "inspect", Permissions.COLLECTOR_INSPECT, "list", Permissions.COLLECTOR_LIST,
            "history", Permissions.COLLECTOR_HISTORY);

    private final SpawnerRushSpawners plugin;
    private final boolean collectors;

    public AdminCommands(SpawnerRushSpawners plugin, boolean collectors) {
        this.plugin = plugin;
        this.collectors = collectors;
    }

    private Map<String, String> perms() {
        return collectors ? COLLECTOR_PERMS : SPAWNER_PERMS;
    }

    private void send(CommandSender to, String key, net.kyori.adventure.text.minimessage.tag.resolver.TagResolver... ph) {
        plugin.messages().send(to, key, ph);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String permission = perms().get(sub);
        if (permission == null) {
            boolean any = perms().values().stream().anyMatch(sender::hasPermission);
            send(sender, any ? (collectors ? "usage-collector" : "usage-spawner") : "no-permission", value("label", label));
            return true;
        }
        if (!sender.hasPermission(permission)) {
            send(sender, "no-permission");
            return true;
        }
        switch (sub) {
            case "give" -> give(sender, label, args);
            case "inspect" -> inspect(sender, label, args);
            case "list" -> list(sender, label, args);
            case "history" -> history(sender, label, args);
            case "reload" -> reload(sender);
            default -> { }
        }
        return true;
    }

    // ------------------------------------------------------------------ give

    private void give(CommandSender sender, String label, String[] args) {
        int min = collectors ? 2 : 3;
        if (args.length < min) {
            send(sender, collectors ? "usage-collector" : "usage-spawner", value("label", label));
            return;
        }
        Player target = Bukkit.getPlayerExact(args[1]);
        if (target == null) {
            send(sender, "player-offline", value("player", args[1]));
            return;
        }
        try {
            if (collectors) {
                int amount = args.length > 2 ? Integer.parseInt(args[2]) : 1;
                giveCollectors(sender, target, Math.max(1, Math.min(64, amount)));
            } else {
                String mob = args[2].toUpperCase(Locale.ROOT);
                if (plugin.settings().mob(mob) == null) {
                    send(sender, "unknown-mob", value("mob", args[2]));
                    return;
                }
                int level = args.length > 3 ? Integer.parseInt(args[3]) : 1;
                int amount = args.length > 4 ? Integer.parseInt(args[4]) : 1;
                if (level < 1 || level > plugin.settings().maxLevel()) {
                    send(sender, "invalid-level", value("max", plugin.settings().maxLevel()));
                    return;
                }
                giveSpawners(sender, target, mob, level, Math.max(1, Math.min(64, amount)));
            }
        } catch (NumberFormatException e) {
            send(sender, "invalid-number");
        }
    }

    private void giveSpawners(CommandSender sender, Player target, String mob, int level, int amount) {
        var rarity = plugin.settings().mob(mob).rarity();
        String actor = sender.getName();
        plugin.tasks().run(() -> {
            List<SpawnerData> created = new ArrayList<>();
            for (int i = 0; i < amount; i++) {
                SpawnerService.SpawnerResult r = plugin.service().createSpawner(mob, rarity, level,
                        target.getUniqueId(), target.getName(), actor, "ADMIN_GIVE by " + actor);
                if (r.success()) {
                    created.add(r.spawner());
                }
            }
            return created;
        }, created -> {
            created.forEach(s -> plugin.give(target, plugin.items().spawnerItem(s)));
            send(sender, created.size() == amount ? "spawner-given" : "error", value("amount", created.size()),
                    value("mob", Items.mobName(mob)), value("level", level), value("player", target.getName()));
        }, error -> send(sender, "error"));
    }

    private void giveCollectors(CommandSender sender, Player target, int amount) {
        String actor = sender.getName();
        plugin.tasks().run(() -> {
            List<CollectorData> created = new ArrayList<>();
            for (int i = 0; i < amount; i++) {
                SpawnerService.CollectorResult r = plugin.service().createCollector(target.getUniqueId(), target.getName(),
                        actor, "ADMIN_GIVE by " + actor);
                if (r.success()) {
                    created.add(r.collector());
                }
            }
            return created;
        }, created -> {
            created.forEach(c -> plugin.give(target, plugin.items().collectorItem(c)));
            send(sender, created.size() == amount ? "collector-given" : "error", value("amount", created.size()),
                    value("player", target.getName()));
        }, error -> send(sender, "error"));
    }

    // ------------------------------------------------------------------ inspect

    private void inspect(CommandSender sender, String label, String[] args) {
        Callable<Optional<UUID>> resolver;
        if (args.length > 1) {
            Optional<UUID> id = parseId(args[1]);
            if (id.isEmpty()) {
                send(sender, "invalid-id");
                return;
            }
            resolver = () -> id;
        } else if (sender instanceof Player player) {
            Block block = player.getTargetBlockExact(6);
            if (block == null) {
                send(sender, "look-at-block");
                return;
            }
            Optional<UUID> tagged = collectors ? plugin.items().blockCollectorId(block) : plugin.items().blockSpawnerId(block);
            BlockPos pos = BlockPos.of(block);
            resolver = tagged.isPresent() ? () -> tagged : collectors
                    ? () -> plugin.service().findCollectorAt(pos).map(CollectorData::id)
                    : () -> plugin.service().findSpawnerAt(pos).map(SpawnerData::id);
        } else {
            send(sender, collectors ? "usage-collector" : "usage-spawner", value("label", label));
            return;
        }
        if (collectors) {
            plugin.tasks().run(() -> resolver.call().flatMap(id -> {
                try {
                    return plugin.service().viewCollector(id);
                } catch (java.sql.SQLException e) {
                    throw new IllegalStateException(e);
                }
            }), view -> view.ifPresentOrElse(v -> {
                CollectorData c = v.data();
                send(sender, "inspect-collector", value("id", c.id()), value("state", c.state()),
                        value("owner", c.ownerName() == null ? "-" : c.ownerName()),
                        value("location", c.pos() == null ? "-" : c.pos().toString()),
                        value("count", v.linkedSpawners()), value("stored", plugin.items().money(v.liveStored())),
                        value("per_hour", plugin.items().money(v.perMinute().multiply(BigDecimal.valueOf(60)))));
            }, () -> send(sender, "not-found")), error -> send(sender, "error"));
        } else {
            plugin.tasks().run(() -> resolver.call().flatMap(id -> {
                try {
                    return plugin.service().viewSpawner(id);
                } catch (java.sql.SQLException e) {
                    throw new IllegalStateException(e);
                }
            }), view -> view.ifPresentOrElse(v -> {
                SpawnerData s = v.data();
                send(sender, "inspect-spawner", value("id", s.id()), value("mob", Items.mobName(s.mobType())),
                        value("rarity", s.rarity().displayName()), value("level", s.level()), value("state", s.state()),
                        value("owner", s.ownerName() == null ? "-" : s.ownerName()),
                        value("location", s.pos() == null ? "-" : s.pos().toString()),
                        value("per_minute", plugin.items().money(v.perMinute())),
                        value("per_hour", plugin.items().money(v.perMinute().multiply(BigDecimal.valueOf(60)))),
                        value("stored", plugin.items().money(v.liveStored())),
                        value("collector", s.collectorId() == null ? "-" : s.collectorId().toString()));
            }, () -> send(sender, "not-found")), error -> send(sender, "error"));
        }
    }

    // ------------------------------------------------------------------ list

    private void list(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            send(sender, collectors ? "usage-collector" : "usage-spawner", value("label", label));
            return;
        }
        int page;
        try {
            page = args.length > 2 ? Math.max(1, Integer.parseInt(args[2])) : 1;
        } catch (NumberFormatException e) {
            send(sender, "invalid-number");
            return;
        }
        String name = args[1];
        Player online = Bukkit.getPlayerExact(name);
        int offset = (page - 1) * PAGE;
        plugin.tasks().run(() -> {
            Optional<UUID> uuid = online != null ? Optional.of(online.getUniqueId())
                    : plugin.economy().findAccount(name).map(Account::uuid);
            if (uuid.isEmpty()) {
                return null;
            }
            return collectors ? plugin.service().collectorsOf(uuid.get(), PAGE, offset)
                    : plugin.service().spawnersOf(uuid.get(), PAGE, offset);
        }, list -> {
            if (list == null) {
                send(sender, "player-unknown", value("player", name));
                return;
            }
            if (list.isEmpty()) {
                send(sender, "list-empty", value("player", name));
                return;
            }
            send(sender, collectors ? "list-collector-header" : "list-spawner-header", value("player", name), value("page", page));
            for (Object o : list) {
                if (o instanceof SpawnerData s) {
                    send(sender, "list-spawner-entry", value("id", s.id().toString().substring(0, 8)),
                            value("mob", Items.mobName(s.mobType())), value("level", s.level()), value("state", s.state()),
                            value("location", s.pos() == null ? "-" : s.pos().toString()));
                } else if (o instanceof CollectorData c) {
                    send(sender, "list-collector-entry", value("id", c.id().toString().substring(0, 8)),
                            value("state", c.state()), value("location", c.pos() == null ? "-" : c.pos().toString()),
                            value("stored", plugin.items().money(c.stored())));
                }
            }
        }, error -> send(sender, "error"));
    }

    // ------------------------------------------------------------------ history

    private void history(CommandSender sender, String label, String[] args) {
        Optional<UUID> id = args.length > 1 ? parseId(args[1]) : Optional.empty();
        if (id.isEmpty()) {
            send(sender, args.length > 1 ? "invalid-id" : (collectors ? "usage-collector" : "usage-spawner"), value("label", label));
            return;
        }
        int page;
        try {
            page = args.length > 2 ? Math.max(1, Integer.parseInt(args[2])) : 1;
        } catch (NumberFormatException e) {
            send(sender, "invalid-number");
            return;
        }
        plugin.tasks().run(() -> plugin.service().history(id.get(), PAGE, (page - 1) * PAGE), events -> {
            if (events.isEmpty()) {
                send(sender, "history-empty");
                return;
            }
            send(sender, "history-header", value("id", id.get()), value("page", page));
            for (SpawnerService.Event e : events) {
                send(sender, "history-entry", value("date", DATE.format(e.at())), value("action", e.action()),
                        value("actor", e.actor()), value("amount", e.amount() == null ? "" : plugin.items().money(e.amount())),
                        value("location", e.pos() == null ? "" : e.pos().toString()),
                        value("details", e.details() == null ? "" : e.details()));
            }
        }, error -> send(sender, "error"));
    }

    // ------------------------------------------------------------------ reload

    private void reload(CommandSender sender) {
        send(sender, "reload-started");
        // 1. règle la production avec les anciens taux ; 2. recharge config.yml et messages.yml.
        plugin.tasks().run(() -> plugin.service().settleAll(), count -> {
            plugin.reloadFiles();
            send(sender, "reloaded", value("count", count));
        }, error -> send(sender, "error"));
    }

    // ------------------------------------------------------------------ autocomplétion

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        String prefix = args[args.length - 1].toLowerCase(Locale.ROOT);
        if (args.length == 1) {
            return perms().entrySet().stream().filter(e -> sender.hasPermission(e.getValue()))
                    .map(Map.Entry::getKey).filter(s -> s.startsWith(prefix)).sorted().toList();
        }
        String sub = args[0].toLowerCase(Locale.ROOT);
        String permission = perms().get(sub);
        if (permission == null || !sender.hasPermission(permission)) {
            return List.of();
        }
        if (args.length == 2 && (sub.equals("give") || sub.equals("list"))) {
            return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                    .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(prefix)).sorted().toList();
        }
        if (args.length == 3 && sub.equals("give") && !collectors) {
            return plugin.settings().mobs().keySet().stream().map(m -> m.toLowerCase(Locale.ROOT))
                    .filter(m -> m.startsWith(prefix)).sorted().toList();
        }
        return List.of();
    }

    private static Optional<UUID> parseId(String raw) {
        try {
            return Optional.of(UUID.fromString(raw));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }
}
