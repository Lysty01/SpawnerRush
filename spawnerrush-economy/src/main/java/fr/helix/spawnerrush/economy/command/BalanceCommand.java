package fr.helix.spawnerrush.economy.command;

import fr.helix.spawnerrush.economy.Permissions;
import fr.helix.spawnerrush.economy.SpawnerRushEconomy;
import fr.helix.spawnerrush.economy.model.Account;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /balance [player] */
public final class BalanceCommand extends EconomyCommand {

    public BalanceCommand(SpawnerRushEconomy plugin) {
        super(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (deny(sender, Permissions.BALANCE)) {
            return true;
        }
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                messages().send(sender, "balance-usage", v("label", label));
                return true;
            }
            async(sender, () -> {
                Optional<BigDecimal> cached = service.cachedBalance(player.getUniqueId());
                BigDecimal balance = cached.isPresent() ? cached.get()
                        : service.balance(player.getUniqueId()).orElse(BigDecimal.ZERO);
                messages().send(sender, "balance-self", v("balance", money(balance)));
            });
            return true;
        }
        if (deny(sender, Permissions.BALANCE_OTHERS)) {
            return true;
        }
        String name = args[0];
        async(sender, () -> {
            Optional<Account> target = findTarget(name);
            if (target.isEmpty()) {
                messages().send(sender, "player-not-found", v("player", name));
                return;
            }
            messages().send(sender, "balance-other", v("player", target.get().name()),
                    v("balance", money(target.get().balance())));
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission(Permissions.BALANCE_OTHERS)) {
            return onlineNames(args[0]);
        }
        return List.of();
    }
}
