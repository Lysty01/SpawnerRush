package fr.helix.spawnerrush.economy.hook;

import fr.helix.spawnerrush.economy.EconomyService;
import fr.helix.spawnerrush.economy.Money;
import fr.helix.spawnerrush.economy.model.Account;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

/**
 * Placeholders PlaceholderAPI, préfixe {@code sreco}. Lecture en cache uniquement (aucune requête SQL) :
 * <ul>
 *   <li>{@code %sreco_balance%}, {@code %sreco_balance_raw%}, {@code %sreco_balance_short%}</li>
 *   <li>{@code %sreco_rank%}</li>
 *   <li>{@code %sreco_top_<n>_name%}, {@code %sreco_top_<n>_balance%}, {@code %sreco_top_<n>_balance_raw%},
 *       {@code %sreco_top_<n>_balance_short%}</li>
 * </ul>
 */
public final class EconomyExpansion extends PlaceholderExpansion {

    private final Plugin plugin;
    private final EconomyService service;

    public EconomyExpansion(Plugin plugin, EconomyService service) {
        this.plugin = plugin;
        this.service = service;
    }

    /**
     * Enregistre les placeholders. À n'appeler que si PlaceholderAPI est présent.
     *
     * @return action qui désenregistre l'extension
     */
    public static Runnable hook(Plugin plugin, EconomyService service) {
        EconomyExpansion expansion = new EconomyExpansion(plugin, service);
        expansion.register();
        return expansion::unregister;
    }

    @Override
    public String getIdentifier() {
        return "sreco";
    }

    @Override
    public String getAuthor() {
        return "Helix";
    }

    @Override
    public String getVersion() {
        return plugin.getPluginMeta().getVersion();
    }

    @Override
    public boolean persist() {
        return true;
    }

    @Override
    public String onRequest(OfflinePlayer player, String params) {
        String p = params.toLowerCase(java.util.Locale.ROOT);
        if (p.startsWith("top_")) {
            return top(p.substring(4));
        }
        if (player == null) {
            return "";
        }
        return switch (p) {
            case "balance", "balance_raw", "balance_short" -> balanceOf(player).map(b -> show(b, p)).orElse("");
            case "rank" -> rank(player);
            default -> null;
        };
    }

    private Optional<BigDecimal> balanceOf(OfflinePlayer player) {
        Optional<BigDecimal> cached = service.cachedBalance(player.getUniqueId());
        if (cached.isPresent()) {
            return cached;
        }
        return service.top().stream().filter(a -> a.uuid().equals(player.getUniqueId())).map(Account::balance).findFirst();
    }

    private String rank(OfflinePlayer player) {
        List<Account> top = service.top();
        for (int i = 0; i < top.size(); i++) {
            if (top.get(i).uuid().equals(player.getUniqueId())) {
                return String.valueOf(i + 1);
            }
        }
        return "-";
    }

    /** "3_name", "3_balance", "3_balance_raw", "3_balance_short" */
    private String top(String rest) {
        int sep = rest.indexOf('_');
        if (sep <= 0) {
            return null;
        }
        int position;
        try {
            position = Integer.parseInt(rest.substring(0, sep));
        } catch (NumberFormatException e) {
            return null;
        }
        String field = rest.substring(sep + 1);
        List<Account> top = service.top();
        if (position < 1 || position > top.size()) {
            return "";
        }
        Account account = top.get(position - 1);
        return switch (field) {
            case "name" -> account.name();
            case "balance", "balance_raw", "balance_short" -> show(account.balance(), field);
            default -> null;
        };
    }

    private String show(BigDecimal value, String kind) {
        if (kind.endsWith("_raw")) {
            return Money.raw(value);
        }
        if (kind.endsWith("_short")) {
            return Money.shortened(value);
        }
        return Money.format(value, service.settings());
    }
}
