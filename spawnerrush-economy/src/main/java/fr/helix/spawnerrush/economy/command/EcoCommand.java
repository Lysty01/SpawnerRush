package fr.helix.spawnerrush.economy.command;

import fr.helix.spawnerrush.economy.Money;
import fr.helix.spawnerrush.economy.Permissions;
import fr.helix.spawnerrush.economy.SpawnerRushEconomy;
import fr.helix.spawnerrush.economy.model.Account;
import fr.helix.spawnerrush.economy.model.Result;
import fr.helix.spawnerrush.economy.model.Transaction;
import fr.helix.spawnerrush.economy.model.TransactionType;
import java.math.BigDecimal;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;

/** /eco give|take|set|reset|history|reload — administration, une permission par sous-commande. */
public final class EcoCommand extends EconomyCommand {

    private static final Map<String, String> PERMISSIONS = Map.of(
            "give", Permissions.ADMIN_GIVE,
            "take", Permissions.ADMIN_TAKE,
            "set", Permissions.ADMIN_SET,
            "reset", Permissions.ADMIN_RESET,
            "history", Permissions.ADMIN_HISTORY,
            "reload", Permissions.ADMIN_RELOAD);
    private static final List<String> ORDER = List.of("give", "take", "set", "reset", "history", "reload");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").withZone(ZoneId.systemDefault());

    public EcoCommand(SpawnerRushEconomy plugin) {
        super(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        String sub = args.length == 0 ? "" : args[0].toLowerCase(Locale.ROOT);
        String permission = PERMISSIONS.get(sub);
        if (permission == null) {
            if (ORDER.stream().noneMatch(s -> sender.hasPermission(PERMISSIONS.get(s)))) {
                messages().send(sender, "no-permission");
            } else {
                messages().send(sender, "eco-usage", v("label", label));
            }
            return true;
        }
        if (deny(sender, permission)) {
            return true;
        }
        switch (sub) {
            case "reload" -> {
                plugin.reloadFiles();
                messages().send(sender, "reloaded");
            }
            case "history" -> history(sender, label, args);
            case "reset" -> {
                if (args.length != 2) {
                    messages().send(sender, "eco-usage", v("label", label));
                    return true;
                }
                modify(sender, sub, args[1], service.settings().startingBalance(), null);
            }
            default -> {
                if (args.length < 3) {
                    messages().send(sender, "eco-usage", v("label", label));
                    return true;
                }
                Optional<BigDecimal> amount = parseAdminAmount(sub, args[2]);
                if (amount.isEmpty()) {
                    messages().send(sender, "invalid-amount", v("input", args[2]));
                    return true;
                }
                String reason = args.length > 3 ? String.join(" ", Arrays.copyOfRange(args, 3, args.length)) : null;
                modify(sender, sub, args[1], amount.get(), reason);
            }
        }
        return true;
    }

    /** "set" accepte 0, les autres exigent un montant strictement positif. */
    private static Optional<BigDecimal> parseAdminAmount(String sub, String input) {
        if (sub.equals("set") && input.matches("0+(\\.0{1,2})?")) {
            return Optional.of(BigDecimal.ZERO.setScale(Money.SCALE));
        }
        return Money.parse(input);
    }

    private void modify(CommandSender sender, String sub, String name, BigDecimal amount, String reason) {
        async(sender, () -> {
            Optional<Account> target = findTarget(name);
            if (target.isEmpty()) {
                messages().send(sender, "player-not-found", v("player", name));
                return;
            }
            Account account = target.get();
            String actor = sender.getName();
            Result result = switch (sub) {
                case "give" -> service.deposit(account.uuid(), amount, TransactionType.ADMIN_GIVE, actor, reason);
                case "take" -> service.withdraw(account.uuid(), amount, TransactionType.ADMIN_TAKE, actor, reason);
                default -> service.set(account.uuid(), amount, actor, sub.equals("reset") ? "reset" : reason);
            };
            switch (result.status()) {
                case SUCCESS -> messages().send(sender, "eco-" + sub, v("player", account.name()),
                        v("amount", money(amount)), v("balance", money(result.balance())));
                case INSUFFICIENT_FUNDS -> messages().send(sender, "eco-insufficient", v("player", account.name()),
                        v("balance", money(result.balance())));
                case BALANCE_LIMIT -> messages().send(sender, "eco-limit", v("player", account.name()),
                        v("max", money(service.settings().maxBalance())));
                case INVALID_AMOUNT -> messages().send(sender, "invalid-amount", v("input", amount.toPlainString()));
                case NO_ACCOUNT -> messages().send(sender, "player-not-found", v("player", name));
                default -> messages().send(sender, "error");
            }
        });
    }

    private void history(CommandSender sender, String label, String[] args) {
        if (args.length < 2) {
            messages().send(sender, "eco-usage", v("label", label));
            return;
        }
        int page;
        try {
            page = args.length > 2 ? Math.max(1, Integer.parseInt(args[2])) : 1;
        } catch (NumberFormatException e) {
            messages().send(sender, "eco-usage", v("label", label));
            return;
        }
        String name = args[1];
        int size = service.settings().historyPageSize();
        async(sender, () -> {
            Optional<Account> target = findTarget(name);
            if (target.isEmpty()) {
                messages().send(sender, "player-not-found", v("player", name));
                return;
            }
            Account account = target.get();
            List<Transaction> list = service.history(account.uuid(), size, (page - 1) * size);
            if (list.isEmpty()) {
                messages().send(sender, "history-empty", v("player", account.name()));
                return;
            }
            messages().send(sender, "history-header", v("player", account.name()), v("page", page));
            for (Transaction t : list) {
                String key;
                String other;
                if (t.type() == TransactionType.ADMIN_SET) {
                    key = "history-entry-set";
                    other = "";
                } else if (account.uuid().equals(t.target())) {
                    key = "history-entry-in";
                    other = t.sourceName() == null ? "" : t.sourceName();
                } else {
                    key = "history-entry-out";
                    other = t.targetName() == null ? "" : t.targetName();
                }
                messages().send(sender, key,
                        v("id", t.id()),
                        v("date", DATE.format(t.createdAt())),
                        v("type", messages().raw("history-types." + t.type().name())),
                        v("amount", money(t.amount())),
                        v("other", other),
                        v("actor", t.actor()),
                        v("reason", t.reason() == null ? "" : t.reason()));
            }
            if (list.size() == size) {
                messages().send(sender, "history-next", v("label", label), v("player", account.name()), v("next", page + 1));
            }
        });
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return ORDER.stream().filter(s -> s.startsWith(prefix) && sender.hasPermission(PERMISSIONS.get(s))).toList();
        }
        String permission = PERMISSIONS.get(args[0].toLowerCase(Locale.ROOT));
        if (args.length == 2 && permission != null && !args[0].equalsIgnoreCase("reload") && sender.hasPermission(permission)) {
            return onlineNames(args[1]);
        }
        return List.of();
    }
}
