package fr.helix.spawnerrush.economy.command;

import static fr.helix.spawnerrush.core.message.Messages.value;

import fr.helix.spawnerrush.core.message.Messages;
import fr.helix.spawnerrush.economy.EconomyService;
import fr.helix.spawnerrush.economy.Money;
import fr.helix.spawnerrush.economy.SpawnerRushEconomy;
import fr.helix.spawnerrush.economy.model.Account;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabExecutor;
import org.bukkit.entity.Player;

/** Base commune des commandes : accès base hors thread principal, recherche de joueur, formatage. */
abstract class EconomyCommand implements TabExecutor {

    protected final SpawnerRushEconomy plugin;
    protected final EconomyService service;

    EconomyCommand(SpawnerRushEconomy plugin) {
        this.plugin = plugin;
        this.service = plugin.service();
    }

    protected Messages messages() {
        return plugin.messages();
    }

    /** Exécute le travail sur l'exécuteur base de données ; toute erreur est journalisée et signalée au joueur. */
    protected void async(CommandSender sender, SqlTask task) {
        CompletableFuture.runAsync(() -> {
            try {
                task.run();
            } catch (SQLException | RuntimeException e) {
                plugin.getLogger().log(Level.SEVERE, "Economy command failed", e);
                messages().send(sender, "error");
            }
        }, service.executor());
    }

    @FunctionalInterface
    protected interface SqlTask {
        void run() throws SQLException;
    }

    /** Joueur connecté (nom exact) puis compte en base par pseudo. Bloquant. */
    protected Optional<Account> findTarget(String name) throws SQLException {
        Player online = Bukkit.getPlayerExact(name);
        if (online != null) {
            Optional<Account> account = service.findAccount(online.getUniqueId());
            if (account.isPresent()) {
                return account;
            }
        }
        return service.findAccount(name);
    }

    protected String money(BigDecimal amount) {
        return Money.format(amount, service.settings());
    }

    protected boolean deny(CommandSender sender, String permission) {
        if (sender.hasPermission(permission)) {
            return false;
        }
        messages().send(sender, "no-permission");
        return true;
    }

    protected static List<String> onlineNames(String prefix) {
        String lower = prefix.toLowerCase(Locale.ROOT);
        return Bukkit.getOnlinePlayers().stream().map(Player::getName)
                .filter(n -> n.toLowerCase(Locale.ROOT).startsWith(lower)).sorted().toList();
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        return List.of();
    }

    /** Raccourci pour un placeholder texte brut. */
    static TagResolver v(String key, Object val) {
        return value(key, val);
    }
}
