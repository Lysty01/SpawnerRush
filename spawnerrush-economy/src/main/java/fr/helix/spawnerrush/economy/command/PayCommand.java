package fr.helix.spawnerrush.economy.command;

import fr.helix.spawnerrush.economy.Money;
import fr.helix.spawnerrush.economy.Permissions;
import fr.helix.spawnerrush.economy.SpawnerRushEconomy;
import fr.helix.spawnerrush.economy.model.Account;
import fr.helix.spawnerrush.economy.model.Result;
import fr.helix.spawnerrush.economy.model.TransactionType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /pay <player> <amount> */
public final class PayCommand extends EconomyCommand {

    public PayCommand(SpawnerRushEconomy plugin) {
        super(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (deny(sender, Permissions.PAY)) {
            return true;
        }
        if (!(sender instanceof Player player)) {
            messages().send(sender, "player-only");
            return true;
        }
        if (args.length != 2) {
            messages().send(sender, "pay-usage", v("label", label));
            return true;
        }
        Optional<BigDecimal> amount = Money.parse(args[1]);
        if (amount.isEmpty()) {
            messages().send(sender, "invalid-amount", v("input", args[1]));
            return true;
        }
        BigDecimal value = amount.get();
        if (value.compareTo(service.settings().minimumPay()) < 0) {
            messages().send(sender, "pay-minimum", v("minimum", money(service.settings().minimumPay())));
            return true;
        }
        String name = args[0];
        async(sender, () -> {
            Optional<Account> target = findTarget(name);
            if (target.isEmpty()) {
                messages().send(sender, "player-not-found", v("player", name));
                return;
            }
            Account to = target.get();
            Result result = service.transfer(player.getUniqueId(), to.uuid(), value, TransactionType.PAY,
                    player.getName(), null);
            switch (result.status()) {
                case SUCCESS -> {
                    messages().send(sender, "pay-sent", v("player", to.name()), v("amount", money(value)),
                            v("balance", money(result.balance())));
                    Player receiver = Bukkit.getPlayer(to.uuid());
                    if (receiver != null) {
                        messages().send(receiver, "pay-received", v("player", player.getName()),
                                v("amount", money(value)), v("balance", money(result.otherBalance())));
                    }
                }
                case SAME_ACCOUNT -> messages().send(sender, "pay-self");
                case INSUFFICIENT_FUNDS -> messages().send(sender, "insufficient-funds",
                        v("balance", money(result.balance())));
                case BALANCE_LIMIT -> messages().send(sender, "pay-limit", v("player", to.name()));
                case NO_ACCOUNT -> messages().send(sender, "player-not-found", v("player", name));
                default -> messages().send(sender, "error");
            }
        });
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1 && sender.hasPermission(Permissions.PAY)) {
            return onlineNames(args[0]).stream().filter(n -> !n.equals(sender.getName())).toList();
        }
        return List.of();
    }
}
