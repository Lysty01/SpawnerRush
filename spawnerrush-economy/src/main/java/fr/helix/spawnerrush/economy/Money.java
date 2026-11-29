package fr.helix.spawnerrush.economy;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Montants : toujours 2 décimales, arrondis vers le bas (on ne crée jamais d'argent par arrondi).
 */
public final class Money {

    public static final int SCALE = 2;

    /** 1500, 12.5, 2k, 1.5m, 3b — pas de signe, pas de notation scientifique. */
    private static final Pattern INPUT = Pattern.compile("^(\\d{1,15})(?:\\.(\\d{1,2}))?([kmb])?$", Pattern.CASE_INSENSITIVE);
    private static final String[] SHORT_UNITS = {"", "K", "M", "B", "T", "Q"};

    private Money() {
    }

    /** Lit un montant saisi par un joueur. Vide si invalide ou nul. */
    public static Optional<BigDecimal> parse(String input) {
        if (input == null) {
            return Optional.empty();
        }
        Matcher m = INPUT.matcher(input.trim().replace(",", ""));
        if (!m.matches()) {
            return Optional.empty();
        }
        BigDecimal value = new BigDecimal(m.group(2) == null ? m.group(1) : m.group(1) + "." + m.group(2));
        String suffix = m.group(3);
        if (suffix != null) {
            value = value.movePointRight(switch (Character.toLowerCase(suffix.charAt(0))) {
                case 'k' -> 3;
                case 'm' -> 6;
                default -> 9;
            });
        }
        value = normalize(value);
        return value.signum() > 0 ? Optional.of(value) : Optional.empty();
    }

    /** Montant venant d'un autre plugin (Vault). Null si NaN/infini. */
    public static BigDecimal fromDouble(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return null;
        }
        return normalize(BigDecimal.valueOf(value));
    }

    public static BigDecimal normalize(BigDecimal value) {
        return value.setScale(SCALE, RoundingMode.DOWN);
    }

    static BigDecimal ofConfig(String raw, BigDecimal fallback) {
        try {
            return raw == null ? fallback : new BigDecimal(raw.trim());
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    /** 1234.5 → "1,234.50" */
    public static String plain(BigDecimal value) {
        DecimalFormat format = new DecimalFormat("#,##0.00", DecimalFormatSymbols.getInstance(Locale.US));
        format.setRoundingMode(RoundingMode.DOWN);
        return format.format(value);
    }

    /** 1234.5 → "1234.50" (sans séparateur, pour les placeholders bruts). */
    public static String raw(BigDecimal value) {
        return normalize(value).toPlainString();
    }

    /** 1234567 → "1.23M" */
    public static String shortened(BigDecimal value) {
        BigDecimal v = value.abs();
        int unit = 0;
        BigDecimal thousand = BigDecimal.valueOf(1000);
        while (v.compareTo(thousand) >= 0 && unit < SHORT_UNITS.length - 1) {
            v = v.divide(thousand);
            unit++;
        }
        BigDecimal rounded = v.setScale(unit == 0 ? 2 : (v.compareTo(BigDecimal.TEN) < 0 ? 2 : 1), RoundingMode.DOWN)
                .stripTrailingZeros();
        return (value.signum() < 0 ? "-" : "") + rounded.toPlainString() + SHORT_UNITS[unit];
    }

    /** Montant affiché selon le format configuré. */
    public static String format(BigDecimal value, EconomySettings settings) {
        String currency = value.compareTo(BigDecimal.ONE) == 0 ? settings.currencySingular() : settings.currencyPlural();
        return settings.format()
                .replace("{symbol}", settings.symbol())
                .replace("{amount}", plain(value))
                .replace("{currency}", currency);
    }
}
