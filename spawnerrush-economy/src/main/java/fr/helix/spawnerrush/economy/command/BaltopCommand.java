package fr.helix.spawnerrush.economy.command;

import fr.helix.spawnerrush.economy.Permissions;
import fr.helix.spawnerrush.economy.SpawnerRushEconomy;
import fr.helix.spawnerrush.economy.model.Account;
import java.util.List;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;

/** /baltop [page] — lit le classement en cache (rafraîchi périodiquement), aucune requête à chaque appel. */
public final class BaltopCommand extends EconomyCommand {

    public BaltopCommand(SpawnerRushEconomy plugin) {
        super(plugin);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (deny(sender, Permissions.BALTOP)) {
            return true;
        }
        int page = 1;
        if (args.length > 0) {
            try {
                page = Integer.parseInt(args[0]);
            } catch (NumberFormatException e) {
                messages().send(sender, "baltop-usage", v("label", label));
                return true;
            }
        }
        List<Account> top = service.top();
        if (top.isEmpty()) {
            messages().send(sender, "baltop-empty");
            return true;
        }
        int size = service.settings().baltopPageSize();
        int pages = (top.size() + size - 1) / size;
        page = Math.max(1, Math.min(page, pages));

        messages().send(sender, "baltop-header", v("page", page), v("pages", pages));
        for (int i = (page - 1) * size; i < Math.min(top.size(), page * size); i++) {
            Account account = top.get(i);
            messages().send(sender, "baltop-entry", v("rank", i + 1), v("player", account.name()),
                    v("balance", money(account.balance())));
        }
        if (sender instanceof Player player) {
            for (int i = 0; i < top.size(); i++) {
                if (top.get(i).uuid().equals(player.getUniqueId())) {
                    messages().send(sender, "baltop-own-rank", v("rank", i + 1));
                    break;
                }
            }
        }
        if (page < pages) {
            messages().send(sender, "baltop-next", v("label", label), v("next", page + 1));
        }
        return true;
    }
}
