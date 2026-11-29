package fr.helix.spawnerrush.economy.hook;

import fr.helix.spawnerrush.economy.EconomyService;
import fr.helix.spawnerrush.economy.Money;
import fr.helix.spawnerrush.economy.model.Result;
import fr.helix.spawnerrush.economy.model.TransactionType;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;
import net.milkbowl.vault.economy.Economy;
import net.milkbowl.vault.economy.EconomyResponse;
import net.milkbowl.vault.economy.EconomyResponse.ResponseType;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.plugin.Plugin;

/**
 * Fournisseur Vault : les autres plugins (boutiques, jobs…) utilisent SR-Economy via cette classe.
 * L'API Vault est synchrone : les dépôts / retraits font une transaction MariaDB courte sur le thread appelant.
 * Le monde est ignoré (une seule économie globale) et les banques ne sont pas gérées.
 */
public final class VaultEconomy implements Economy {

    private static final String ACTOR = "VAULT";

    private final Plugin plugin;
    private final EconomyService service;

    public VaultEconomy(Plugin plugin, EconomyService service) {
        this.plugin = plugin;
        this.service = service;
    }

    /** Enregistre SR-Economy comme fournisseur Vault. À n'appeler que si Vault est présent. */
    public static void register(Plugin plugin, EconomyService service) {
        Bukkit.getServicesManager().register(Economy.class, new VaultEconomy(plugin, service), plugin,
                org.bukkit.plugin.ServicePriority.Highest);
    }

    // ------------------------------------------------------------------ infos

    @Override
    public boolean isEnabled() {
        return plugin.isEnabled();
    }

    @Override
    public String getName() {
        return "SpawnerRush-Economy";
    }

    @Override
    public boolean hasBankSupport() {
        return false;
    }

    @Override
    public int fractionalDigits() {
        return Money.SCALE;
    }

    @Override
    public String format(double amount) {
        BigDecimal value = Money.fromDouble(amount);
        return Money.format(value == null ? BigDecimal.ZERO : value, service.settings());
    }

    @Override
    public String currencyNamePlural() {
        return service.settings().currencyPlural();
    }

    @Override
    public String currencyNameSingular() {
        return service.settings().currencySingular();
    }

    // ------------------------------------------------------------------ comptes

    @Override
    public boolean hasAccount(OfflinePlayer player) {
        if (service.cachedBalance(player.getUniqueId()).isPresent()) {
            return true;
        }
        try {
            return service.findAccount(player.getUniqueId()).isPresent();
        } catch (SQLException e) {
            return fail(e, false);
        }
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player) {
        try {
            service.ensureAccount(player.getUniqueId(), player.getName());
            return true;
        } catch (SQLException e) {
            return fail(e, false);
        }
    }

    @Override
    public double getBalance(OfflinePlayer player) {
        Optional<BigDecimal> cached = service.cachedBalance(player.getUniqueId());
        if (cached.isPresent()) {
            return cached.get().doubleValue();
        }
        try {
            return service.balance(player.getUniqueId()).map(BigDecimal::doubleValue).orElse(0.0);
        } catch (SQLException e) {
            return fail(e, 0.0);
        }
    }

    @Override
    public boolean has(OfflinePlayer player, double amount) {
        BigDecimal value = Money.fromDouble(amount);
        return value != null && BigDecimal.valueOf(getBalance(player)).compareTo(value) >= 0;
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, double amount) {
        BigDecimal value = Money.fromDouble(amount);
        if (value == null || value.signum() <= 0) {
            return response(amount, player, ResponseType.FAILURE, "Invalid amount");
        }
        if (!ensure(player)) {
            return response(amount, player, ResponseType.FAILURE, "Account unavailable");
        }
        Result result = service.withdraw(player.getUniqueId(), value, TransactionType.VAULT_WITHDRAW, ACTOR, null);
        return toResponse(result, value, "Insufficient funds");
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, double amount) {
        BigDecimal value = Money.fromDouble(amount);
        if (value == null || value.signum() <= 0) {
            return response(amount, player, ResponseType.FAILURE, "Invalid amount");
        }
        if (!ensure(player)) {
            return response(amount, player, ResponseType.FAILURE, "Account unavailable");
        }
        Result result = service.deposit(player.getUniqueId(), value, TransactionType.VAULT_DEPOSIT, ACTOR, null);
        return toResponse(result, value, "Balance limit reached");
    }

    private boolean ensure(OfflinePlayer player) {
        if (service.cachedBalance(player.getUniqueId()).isPresent()) {
            return true;
        }
        return createPlayerAccount(player);
    }

    private EconomyResponse toResponse(Result result, BigDecimal value, String refusal) {
        double balance = result.balance() == null ? 0 : result.balance().doubleValue();
        return switch (result.status()) {
            case SUCCESS -> new EconomyResponse(value.doubleValue(), balance, ResponseType.SUCCESS, null);
            case INSUFFICIENT_FUNDS, BALANCE_LIMIT -> new EconomyResponse(0, balance, ResponseType.FAILURE, refusal);
            case INVALID_AMOUNT -> new EconomyResponse(0, balance, ResponseType.FAILURE, "Invalid amount");
            case NO_ACCOUNT -> new EconomyResponse(0, 0, ResponseType.FAILURE, "No account");
            default -> new EconomyResponse(0, balance, ResponseType.FAILURE, "Economy error");
        };
    }

    private EconomyResponse response(double amount, OfflinePlayer player, ResponseType type, String error) {
        return new EconomyResponse(0, getBalance(player), type, error);
    }

    private <T> T fail(SQLException e, T fallback) {
        plugin.getLogger().log(Level.SEVERE, "Vault call failed", e);
        return fallback;
    }

    // ------------------------------------------------------------------ variantes par nom / monde (dépréciées par Vault)

    private OfflinePlayer byName(String name) {
        OfflinePlayer online = Bukkit.getPlayerExact(name);
        if (online != null) {
            return online;
        }
        try {
            Optional<UUID> uuid = service.findAccount(name).map(a -> a.uuid());
            if (uuid.isPresent()) {
                return Bukkit.getOfflinePlayer(uuid.get());
            }
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Vault name lookup failed", e);
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(name);
        return cached != null ? cached : Bukkit.getOfflinePlayer(name);
    }

    @Override
    @Deprecated
    public boolean hasAccount(String playerName) {
        return hasAccount(byName(playerName));
    }

    @Override
    @Deprecated
    public boolean hasAccount(String playerName, String worldName) {
        return hasAccount(playerName);
    }

    @Override
    public boolean hasAccount(OfflinePlayer player, String worldName) {
        return hasAccount(player);
    }

    @Override
    @Deprecated
    public double getBalance(String playerName) {
        return getBalance(byName(playerName));
    }

    @Override
    @Deprecated
    public double getBalance(String playerName, String world) {
        return getBalance(playerName);
    }

    @Override
    public double getBalance(OfflinePlayer player, String world) {
        return getBalance(player);
    }

    @Override
    @Deprecated
    public boolean has(String playerName, double amount) {
        return has(byName(playerName), amount);
    }

    @Override
    @Deprecated
    public boolean has(String playerName, String worldName, double amount) {
        return has(playerName, amount);
    }

    @Override
    public boolean has(OfflinePlayer player, String worldName, double amount) {
        return has(player, amount);
    }

    @Override
    @Deprecated
    public EconomyResponse withdrawPlayer(String playerName, double amount) {
        return withdrawPlayer(byName(playerName), amount);
    }

    @Override
    @Deprecated
    public EconomyResponse withdrawPlayer(String playerName, String worldName, double amount) {
        return withdrawPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse withdrawPlayer(OfflinePlayer player, String worldName, double amount) {
        return withdrawPlayer(player, amount);
    }

    @Override
    @Deprecated
    public EconomyResponse depositPlayer(String playerName, double amount) {
        return depositPlayer(byName(playerName), amount);
    }

    @Override
    @Deprecated
    public EconomyResponse depositPlayer(String playerName, String worldName, double amount) {
        return depositPlayer(playerName, amount);
    }

    @Override
    public EconomyResponse depositPlayer(OfflinePlayer player, String worldName, double amount) {
        return depositPlayer(player, amount);
    }

    @Override
    @Deprecated
    public boolean createPlayerAccount(String playerName) {
        return createPlayerAccount(byName(playerName));
    }

    @Override
    @Deprecated
    public boolean createPlayerAccount(String playerName, String worldName) {
        return createPlayerAccount(playerName);
    }

    @Override
    public boolean createPlayerAccount(OfflinePlayer player, String worldName) {
        return createPlayerAccount(player);
    }

    // ------------------------------------------------------------------ banques (non gérées)

    private static EconomyResponse noBank() {
        return new EconomyResponse(0, 0, ResponseType.NOT_IMPLEMENTED, "Banks are not supported");
    }

    @Override
    @Deprecated
    public EconomyResponse createBank(String name, String player) {
        return noBank();
    }

    @Override
    public EconomyResponse createBank(String name, OfflinePlayer player) {
        return noBank();
    }

    @Override
    public EconomyResponse deleteBank(String name) {
        return noBank();
    }

    @Override
    public EconomyResponse bankBalance(String name) {
        return noBank();
    }

    @Override
    public EconomyResponse bankHas(String name, double amount) {
        return noBank();
    }

    @Override
    public EconomyResponse bankWithdraw(String name, double amount) {
        return noBank();
    }

    @Override
    public EconomyResponse bankDeposit(String name, double amount) {
        return noBank();
    }

    @Override
    @Deprecated
    public EconomyResponse isBankOwner(String name, String playerName) {
        return noBank();
    }

    @Override
    public EconomyResponse isBankOwner(String name, OfflinePlayer player) {
        return noBank();
    }

    @Override
    @Deprecated
    public EconomyResponse isBankMember(String name, String playerName) {
        return noBank();
    }

    @Override
    public EconomyResponse isBankMember(String name, OfflinePlayer player) {
        return noBank();
    }

    @Override
    public List<String> getBanks() {
        return List.of();
    }
}
