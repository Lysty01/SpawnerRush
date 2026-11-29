package fr.helix.spawnerrush.economy;

import java.math.BigDecimal;
import org.bukkit.configuration.ConfigurationSection;

/** Réglages de SR-Economy (config.yml). */
public record EconomySettings(
        BigDecimal startingBalance,
        BigDecimal maxBalance,
        BigDecimal minimumPay,
        String symbol,
        String currencySingular,
        String currencyPlural,
        String format,
        int baltopPageSize,
        int baltopCacheSize,
        int baltopRefreshSeconds,
        int historyPageSize) {

    /** Plafond technique de la colonne DECIMAL(19,2). */
    public static final BigDecimal HARD_MAX = new BigDecimal("99999999999999999.99");

    public static EconomySettings defaults() {
        return new EconomySettings(BigDecimal.ZERO.setScale(2), new BigDecimal("1000000000000.00"),
                new BigDecimal("0.01"), "$", "coin", "coins", "{symbol}{amount}", 10, 100, 60, 10);
    }

    public static EconomySettings from(ConfigurationSection c) {
        BigDecimal max = clamp(Money.ofConfig(c.getString("max-balance"), new BigDecimal("1000000000000")),
                new BigDecimal("0.01"), HARD_MAX);
        BigDecimal start = clamp(Money.ofConfig(c.getString("starting-balance"), BigDecimal.ZERO), BigDecimal.ZERO, max);
        BigDecimal minPay = clamp(Money.ofConfig(c.getString("pay.minimum-amount"), new BigDecimal("0.01")),
                new BigDecimal("0.01"), max);
        return new EconomySettings(start, max, minPay,
                c.getString("currency.symbol", "$"),
                c.getString("currency.singular", "coin"),
                c.getString("currency.plural", "coins"),
                c.getString("currency.format", "{symbol}{amount}"),
                Math.max(1, c.getInt("baltop.entries-per-page", 10)),
                Math.max(10, c.getInt("baltop.cache-size", 100)),
                Math.max(10, c.getInt("baltop.refresh-seconds", 60)),
                Math.max(1, c.getInt("history.entries-per-page", 10)));
    }

    private static BigDecimal clamp(BigDecimal value, BigDecimal min, BigDecimal max) {
        return value.max(min).min(max).setScale(Money.SCALE, java.math.RoundingMode.DOWN);
    }
}
