package fr.helix.spawnerrush.economy;

import fr.helix.spawnerrush.core.database.Database;
import fr.helix.spawnerrush.core.database.SchemaMigrator;
import fr.helix.spawnerrush.economy.model.Account;
import fr.helix.spawnerrush.economy.model.Result;
import fr.helix.spawnerrush.economy.model.Result.Status;
import fr.helix.spawnerrush.economy.model.Transaction;
import fr.helix.spawnerrush.economy.model.TransactionType;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Logique économique. MariaDB est la seule source de vérité :
 * chaque opération est une transaction SQL atomique, ce qui empêche soldes négatifs et duplications,
 * même si plusieurs opérations arrivent en même temps.
 *
 * <p>Toutes les méthodes publiques sont bloquantes : les appeler hors du thread principal
 * (voir {@link #executor()}), sauf l'API Vault qui est synchrone par contrat.
 *
 * <p>Un cache mémoire garde le solde des joueurs connectés pour l'affichage (placeholders, Vault getBalance).
 */
public final class EconomyService {

    private final Database database;
    private final Logger logger;
    private volatile EconomySettings settings;

    /** Solde affiché des joueurs connectés, avec l'id de la dernière transaction pour ignorer les mises à jour plus anciennes. */
    private final ConcurrentHashMap<UUID, CachedBalance> cache = new ConcurrentHashMap<>();
    private volatile List<Account> top = List.of();

    private record CachedBalance(BigDecimal balance, long version) {
    }

    public EconomyService(Database database, EconomySettings settings, Logger logger) {
        this.database = database;
        this.settings = settings;
        this.logger = logger;
    }

    /** Crée ou met à jour les tables. */
    public void migrate() throws SQLException {
        SchemaMigrator.migrate(database, EconomySchema.MODULE, EconomySchema.MIGRATIONS);
    }

    public EconomySettings settings() {
        return settings;
    }

    public void settings(EconomySettings settings) {
        this.settings = settings;
    }

    public Executor executor() {
        return database.executor();
    }

    // ------------------------------------------------------------------ comptes

    /**
     * Crée le compte s'il n'existe pas (avec le solde initial) et met à jour le pseudo.
     *
     * @return le solde actuel
     */
    public BigDecimal ensureAccount(UUID uuid, String name) throws SQLException {
        String safeName = name == null || name.isBlank() ? "unknown" : name.substring(0, Math.min(16, name.length()));
        BigDecimal start = settings.startingBalance();
        return database.inTransaction(c -> {
            int affected;
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO sr_eco_accounts (uuid, name, balance) VALUES (?, ?, ?) "
                            + "ON DUPLICATE KEY UPDATE name = VALUES(name)")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, safeName);
                ps.setBigDecimal(3, start);
                affected = ps.executeUpdate();
            }
            BigDecimal balance = selectBalance(c, uuid).orElseThrow();
            if (affected == 1 && start.signum() > 0) {
                log(c, TransactionType.INITIAL, null, uuid, start, null, balance, "SYSTEM", null);
            }
            return balance;
        });
    }

    public Optional<Account> findAccount(UUID uuid) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT uuid, name, balance FROM sr_eco_accounts WHERE uuid = ?")) {
                ps.setString(1, uuid.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(account(rs)) : Optional.empty();
                }
            }
        });
    }

    /** Recherche par pseudo (insensible à la casse), le compte mis à jour le plus récemment en cas de doublon. */
    public Optional<Account> findAccount(String name) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT uuid, name, balance FROM sr_eco_accounts WHERE name = ? ORDER BY updated_at DESC LIMIT 1")) {
                ps.setString(1, name);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(account(rs)) : Optional.empty();
                }
            }
        });
    }

    /** Solde depuis la base. */
    public Optional<BigDecimal> balance(UUID uuid) throws SQLException {
        return database.withConnection(c -> selectBalance(c, uuid));
    }

    // ------------------------------------------------------------------ opérations

    public Result deposit(UUID target, BigDecimal amount, TransactionType type, String actor, String reason) {
        BigDecimal value = validAmount(amount);
        if (value == null) {
            return Result.of(Status.INVALID_AMOUNT);
        }
        BigDecimal max = settings.maxBalance();
        List<Runnable> afterCommit = new ArrayList<>();
        return run(afterCommit, () -> database.inTransaction(c -> {
            int updated;
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE sr_eco_accounts SET balance = balance + ? WHERE uuid = ? AND balance + ? <= ?")) {
                ps.setBigDecimal(1, value);
                ps.setString(2, target.toString());
                ps.setBigDecimal(3, value);
                ps.setBigDecimal(4, max);
                updated = ps.executeUpdate();
            }
            if (updated == 0) {
                return Result.of(selectBalance(c, target).isPresent() ? Status.BALANCE_LIMIT : Status.NO_ACCOUNT);
            }
            BigDecimal balance = selectBalance(c, target).orElseThrow();
            long id = log(c, type, null, target, value, null, balance, actor, reason);
            afterCommit.add(() -> remember(target, balance, id));
            return new Result(Status.SUCCESS, balance, null);
        }));
    }

    public Result withdraw(UUID source, BigDecimal amount, TransactionType type, String actor, String reason) {
        BigDecimal value = validAmount(amount);
        if (value == null) {
            return Result.of(Status.INVALID_AMOUNT);
        }
        List<Runnable> afterCommit = new ArrayList<>();
        return run(afterCommit, () -> database.inTransaction(c -> {
            int updated;
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE sr_eco_accounts SET balance = balance - ? WHERE uuid = ? AND balance >= ?")) {
                ps.setBigDecimal(1, value);
                ps.setString(2, source.toString());
                ps.setBigDecimal(3, value);
                updated = ps.executeUpdate();
            }
            if (updated == 0) {
                Optional<BigDecimal> current = selectBalance(c, source);
                return current.isPresent() ? new Result(Status.INSUFFICIENT_FUNDS, current.get(), null)
                        : Result.of(Status.NO_ACCOUNT);
            }
            BigDecimal balance = selectBalance(c, source).orElseThrow();
            long id = log(c, type, source, null, value, balance, null, actor, reason);
            afterCommit.add(() -> remember(source, balance, id));
            return new Result(Status.SUCCESS, balance, null);
        }));
    }

    /** Fixe un solde exact (0 autorisé). */
    public Result set(UUID target, BigDecimal amount, String actor, String reason) {
        if (amount == null || amount.signum() < 0) {
            return Result.of(Status.INVALID_AMOUNT);
        }
        BigDecimal value = Money.normalize(amount);
        if (value.compareTo(settings.maxBalance()) > 0) {
            return Result.of(Status.BALANCE_LIMIT);
        }
        List<Runnable> afterCommit = new ArrayList<>();
        return run(afterCommit, () -> database.inTransaction(c -> {
            int updated;
            try (PreparedStatement ps = c.prepareStatement("UPDATE sr_eco_accounts SET balance = ? WHERE uuid = ?")) {
                ps.setBigDecimal(1, value);
                ps.setString(2, target.toString());
                updated = ps.executeUpdate();
            }
            if (updated == 0 && selectBalance(c, target).isEmpty()) {
                return Result.of(Status.NO_ACCOUNT);
            }
            long id = log(c, TransactionType.ADMIN_SET, null, target, value, null, value, actor, reason);
            afterCommit.add(() -> remember(target, value, id));
            return new Result(Status.SUCCESS, value, null);
        }));
    }

    /**
     * Transfert atomique : les deux comptes sont verrouillés (dans un ordre fixe pour éviter les interblocages),
     * puis débités / crédités dans la même transaction. Tout ou rien.
     */
    public Result transfer(UUID from, UUID to, BigDecimal amount, TransactionType type, String actor, String reason) {
        if (from.equals(to)) {
            return Result.of(Status.SAME_ACCOUNT);
        }
        BigDecimal value = validAmount(amount);
        if (value == null) {
            return Result.of(Status.INVALID_AMOUNT);
        }
        BigDecimal max = settings.maxBalance();
        List<Runnable> afterCommit = new ArrayList<>();
        return run(afterCommit, () -> database.inTransaction(c -> {
            BigDecimal fromBalance = null;
            BigDecimal toBalance = null;
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT uuid, balance FROM sr_eco_accounts WHERE uuid IN (?, ?) ORDER BY uuid FOR UPDATE")) {
                ps.setString(1, from.toString());
                ps.setString(2, to.toString());
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        if (rs.getString(1).equals(from.toString())) {
                            fromBalance = rs.getBigDecimal(2);
                        } else {
                            toBalance = rs.getBigDecimal(2);
                        }
                    }
                }
            }
            if (fromBalance == null || toBalance == null) {
                return Result.of(Status.NO_ACCOUNT);
            }
            if (fromBalance.compareTo(value) < 0) {
                return new Result(Status.INSUFFICIENT_FUNDS, fromBalance, toBalance);
            }
            if (toBalance.add(value).compareTo(max) > 0) {
                return new Result(Status.BALANCE_LIMIT, fromBalance, toBalance);
            }
            BigDecimal newFrom = fromBalance.subtract(value);
            BigDecimal newTo = toBalance.add(value);
            updateBalance(c, from, newFrom);
            updateBalance(c, to, newTo);
            long id = log(c, type, from, to, value, newFrom, newTo, actor, reason);
            afterCommit.add(() -> remember(from, newFrom, id));
            afterCommit.add(() -> remember(to, newTo, id));
            return new Result(Status.SUCCESS, newFrom, newTo);
        }));
    }

    // ------------------------------------------------------------------ API pour les autres plugins

    /**
     * Dépôt réalisé dans la transaction d'un autre plugin.
     *
     * @param deposited   montant réellement crédité (peut être inférieur au montant demandé)
     * @param afterCommit à exécuter par l'appelant après le commit (mise à jour du cache)
     */
    public record PendingDeposit(Result result, BigDecimal deposited, Runnable afterCommit) {
    }

    /**
     * Crédite jusqu'à {@code amount} dans la transaction ouverte {@code connection}, sans dépasser le solde maximum.
     * Le compte est verrouillé jusqu'au commit de l'appelant, et l'opération est enregistrée dans l'historique.
     * L'appelant valide (ou annule) la transaction, puis exécute {@link PendingDeposit#afterCommit()}.
     */
    public PendingDeposit depositUpTo(Connection connection, UUID target, BigDecimal amount, TransactionType type,
                                      String actor, String reason) throws SQLException {
        Runnable nothing = () -> { };
        BigDecimal value = amount == null ? null : Money.normalize(amount);
        if (value == null || value.signum() <= 0) {
            return new PendingDeposit(Result.of(Status.INVALID_AMOUNT), BigDecimal.ZERO.setScale(Money.SCALE), nothing);
        }
        BigDecimal balance;
        try (PreparedStatement ps = connection.prepareStatement(
                "SELECT balance FROM sr_eco_accounts WHERE uuid = ? FOR UPDATE")) {
            ps.setString(1, target.toString());
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return new PendingDeposit(Result.of(Status.NO_ACCOUNT), BigDecimal.ZERO.setScale(Money.SCALE), nothing);
                }
                balance = rs.getBigDecimal(1);
            }
        }
        BigDecimal room = settings.maxBalance().subtract(balance);
        if (room.signum() <= 0) {
            return new PendingDeposit(new Result(Status.BALANCE_LIMIT, balance, null), BigDecimal.ZERO.setScale(Money.SCALE), nothing);
        }
        BigDecimal deposited = value.min(room);
        BigDecimal newBalance = balance.add(deposited);
        updateBalance(connection, target, newBalance);
        long id = log(connection, type, null, target, deposited, null, newBalance, actor, reason);
        return new PendingDeposit(new Result(Status.SUCCESS, newBalance, null), deposited,
                () -> remember(target, newBalance, id));
    }

    // ------------------------------------------------------------------ lecture

    /** Classement depuis la base (meilleurs soldes d'abord). */
    public List<Account> queryTop(int limit) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT uuid, name, balance FROM sr_eco_accounts WHERE balance > 0 ORDER BY balance DESC, name LIMIT ?")) {
                ps.setInt(1, limit);
                List<Account> list = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(account(rs));
                    }
                }
                return list;
            }
        });
    }

    /** Rafraîchit le classement en cache. */
    public void refreshTop() {
        try {
            top = List.copyOf(queryTop(settings.baltopCacheSize()));
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Could not refresh baltop", e);
        }
    }

    public List<Account> top() {
        return top;
    }

    /** Historique d'un compte, le plus récent d'abord. */
    public List<Transaction> history(UUID uuid, int limit, int offset) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT t.id, t.type, t.source_uuid, s.name, t.target_uuid, d.name, t.amount, t.actor, t.reason, t.created_at "
                            + "FROM sr_eco_transactions t "
                            + "LEFT JOIN sr_eco_accounts s ON s.uuid = t.source_uuid "
                            + "LEFT JOIN sr_eco_accounts d ON d.uuid = t.target_uuid "
                            + "WHERE t.id IN ("
                            + "  SELECT id FROM (SELECT id FROM sr_eco_transactions WHERE source_uuid = ? "
                            + "    UNION SELECT id FROM sr_eco_transactions WHERE target_uuid = ?) ids"
                            + ") ORDER BY t.id DESC LIMIT ? OFFSET ?")) {
                ps.setString(1, uuid.toString());
                ps.setString(2, uuid.toString());
                ps.setInt(3, limit);
                ps.setInt(4, offset);
                List<Transaction> list = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        Timestamp at = rs.getTimestamp(10);
                        list.add(new Transaction(rs.getLong(1), TransactionType.valueOf(rs.getString(2)),
                                uuidOrNull(rs.getString(3)), rs.getString(4), uuidOrNull(rs.getString(5)), rs.getString(6),
                                rs.getBigDecimal(7), rs.getString(8), rs.getString(9), at.toInstant()));
                    }
                }
                return list;
            }
        });
    }

    // ------------------------------------------------------------------ cache (joueurs connectés)

    /** Charge le solde d'un joueur qui se connecte. */
    public void load(UUID uuid, String name) throws SQLException {
        BigDecimal balance = ensureAccount(uuid, name);
        cache.putIfAbsent(uuid, new CachedBalance(balance, 0));
    }

    public void unload(UUID uuid) {
        cache.remove(uuid);
    }

    /** Solde en cache (joueur connecté), sinon vide. Ne touche pas à la base. */
    public Optional<BigDecimal> cachedBalance(UUID uuid) {
        CachedBalance entry = cache.get(uuid);
        return entry == null ? Optional.empty() : Optional.of(entry.balance());
    }

    private void remember(UUID uuid, BigDecimal balance, long version) {
        cache.computeIfPresent(uuid, (k, old) -> version >= old.version() ? new CachedBalance(balance, version) : old);
    }

    // ------------------------------------------------------------------ utilitaires SQL

    private BigDecimal validAmount(BigDecimal amount) {
        if (amount == null) {
            return null;
        }
        BigDecimal value = Money.normalize(amount);
        if (value.signum() <= 0 || value.compareTo(settings.maxBalance()) > 0) {
            return null;
        }
        return value;
    }

    private interface SqlResult {
        Result get() throws SQLException;
    }

    /** Exécute la transaction, puis applique les mises à jour du cache seulement si elle a été validée. */
    private Result run(List<Runnable> afterCommit, SqlResult work) {
        try {
            Result result = work.get();
            afterCommit.forEach(Runnable::run);
            return result;
        } catch (SQLException e) {
            logger.log(Level.SEVERE, "Economy transaction failed and was rolled back", e);
            return Result.of(Status.ERROR);
        }
    }

    private static Optional<BigDecimal> selectBalance(Connection c, UUID uuid) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT balance FROM sr_eco_accounts WHERE uuid = ?")) {
            ps.setString(1, uuid.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getBigDecimal(1)) : Optional.empty();
            }
        }
    }

    private static void updateBalance(Connection c, UUID uuid, BigDecimal balance) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE sr_eco_accounts SET balance = ? WHERE uuid = ?")) {
            ps.setBigDecimal(1, balance);
            ps.setString(2, uuid.toString());
            ps.executeUpdate();
        }
    }

    private static long log(Connection c, TransactionType type, UUID source, UUID target, BigDecimal amount,
                            BigDecimal sourceBalance, BigDecimal targetBalance, String actor, String reason)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO sr_eco_transactions (type, source_uuid, target_uuid, amount, source_balance, target_balance, actor, reason) "
                        + "VALUES (?, ?, ?, ?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, type.name());
            ps.setString(2, source == null ? null : source.toString());
            ps.setString(3, target == null ? null : target.toString());
            ps.setBigDecimal(4, amount);
            ps.setBigDecimal(5, sourceBalance);
            ps.setBigDecimal(6, targetBalance);
            ps.setString(7, actor == null ? "UNKNOWN" : actor.substring(0, Math.min(64, actor.length())));
            ps.setString(8, reason == null ? null : reason.substring(0, Math.min(128, reason.length())));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                return keys.next() ? keys.getLong(1) : 0;
            }
        }
    }

    private static Account account(ResultSet rs) throws SQLException {
        return new Account(UUID.fromString(rs.getString(1)), rs.getString(2), rs.getBigDecimal(3));
    }

    private static UUID uuidOrNull(String value) {
        return value == null ? null : UUID.fromString(value);
    }
}
