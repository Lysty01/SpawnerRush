package fr.helix.spawnerrush.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.helix.spawnerrush.core.database.HikariDatabase;
import fr.helix.spawnerrush.economy.model.Result.Status;
import fr.helix.spawnerrush.economy.model.Transaction;
import fr.helix.spawnerrush.economy.model.TransactionType;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Transactions, sécurité et persistance contre une vraie base MariaDB (SR_TEST_DB_URL). */
class EconomyServiceTest {

    private static final Logger LOG = Logger.getLogger("economy-test");

    private HikariDatabase db;
    private EconomyService eco;

    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();
    private final UUID carol = UUID.randomUUID();

    static HikariDatabase openDb() {
        String url = System.getenv("SR_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(), "SR_TEST_DB_URL not set, skipping database test");
        String user = System.getenv().getOrDefault("SR_TEST_DB_USER", "root");
        String pass = System.getenv().getOrDefault("SR_TEST_DB_PASSWORD", "");
        return new HikariDatabase(url, user, pass, 10, 1, 5000, 1_800_000, LOG);
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    private EconomySettings settings(String start, String max) {
        EconomySettings d = EconomySettings.defaults();
        return new EconomySettings(bd(start), bd(max), d.minimumPay(), d.symbol(), d.currencySingular(),
                d.currencyPlural(), d.format(), d.baltopPageSize(), d.baltopCacheSize(), d.baltopRefreshSeconds(),
                d.historyPageSize());
    }

    @BeforeEach
    void setUp() throws SQLException {
        db = openDb();
        db.withConnection(c -> {
            try (Statement s = c.createStatement()) {
                s.execute("DROP TABLE IF EXISTS sr_eco_transactions");
                s.execute("DROP TABLE IF EXISTS sr_eco_accounts");
                s.execute("CREATE TABLE IF NOT EXISTS sr_schema_versions (module VARCHAR(64) PRIMARY KEY, version INT NOT NULL,"
                        + " updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
                s.execute("DELETE FROM sr_schema_versions WHERE module = 'economy'");
            }
            return null;
        });
        eco = new EconomyService(db, settings("0.00", "1000000.00"), LOG);
        eco.migrate();
    }

    @AfterEach
    void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    private BigDecimal balanceOf(UUID uuid) throws SQLException {
        return eco.balance(uuid).orElseThrow();
    }

    @Test
    void newAccountStartsAtZeroByDefault() throws SQLException {
        assertEquals(bd("0.00"), eco.ensureAccount(alice, "Alice"));
        // une seconde connexion ne recrée pas et ne recrédite pas le compte
        assertEquals(bd("0.00"), eco.ensureAccount(alice, "Alice"));
        assertTrue(eco.history(alice, 10, 0).isEmpty());
    }

    @Test
    void configurableStartingBalanceIsLoggedOnce() throws SQLException {
        eco.settings(settings("250.00", "1000000.00"));
        assertEquals(bd("250.00"), eco.ensureAccount(alice, "Alice"));
        assertEquals(bd("250.00"), eco.ensureAccount(alice, "AliceRenamed"));
        List<Transaction> history = eco.history(alice, 10, 0);
        assertEquals(1, history.size());
        assertEquals(TransactionType.INITIAL, history.get(0).type());
        assertEquals("AliceRenamed", eco.findAccount("alicerenamed").orElseThrow().name());
    }

    @Test
    void depositAndWithdraw() throws SQLException {
        eco.ensureAccount(alice, "Alice");
        assertEquals(bd("100.50"), eco.deposit(alice, bd("100.50"), TransactionType.ADMIN_GIVE, "test", null).balance());
        assertEquals(bd("60.25"), eco.withdraw(alice, bd("40.25"), TransactionType.ADMIN_TAKE, "test", null).balance());
        assertEquals(bd("60.25"), balanceOf(alice));
    }

    @Test
    void cannotGoNegative() throws SQLException {
        eco.ensureAccount(alice, "Alice");
        eco.deposit(alice, bd("10"), TransactionType.ADMIN_GIVE, "test", null);
        assertEquals(Status.INSUFFICIENT_FUNDS, eco.withdraw(alice, bd("10.01"), TransactionType.ADMIN_TAKE, "test", null).status());
        assertEquals(bd("10.00"), balanceOf(alice));
        // la contrainte CHECK protège aussi contre une écriture directe
        assertThrows(SQLException.class, () -> db.withConnection(c -> {
            try (Statement s = c.createStatement()) {
                return s.executeUpdate("UPDATE sr_eco_accounts SET balance = -1 WHERE uuid = '" + alice + "'");
            }
        }));
    }

    @Test
    void rejectsInvalidAmountsAndUnknownAccounts() throws SQLException {
        eco.ensureAccount(alice, "Alice");
        assertEquals(Status.INVALID_AMOUNT, eco.deposit(alice, bd("0"), TransactionType.ADMIN_GIVE, "t", null).status());
        assertEquals(Status.INVALID_AMOUNT, eco.deposit(alice, bd("-5"), TransactionType.ADMIN_GIVE, "t", null).status());
        assertEquals(Status.INVALID_AMOUNT, eco.deposit(alice, bd("0.004"), TransactionType.ADMIN_GIVE, "t", null).status());
        assertEquals(Status.INVALID_AMOUNT, eco.withdraw(alice, null, TransactionType.ADMIN_TAKE, "t", null).status());
        assertEquals(Status.NO_ACCOUNT, eco.deposit(bob, bd("5"), TransactionType.ADMIN_GIVE, "t", null).status());
        assertEquals(Status.NO_ACCOUNT, eco.transfer(alice, bob, bd("5"), TransactionType.PAY, "t", null).status());
        assertEquals(Status.SAME_ACCOUNT, eco.transfer(alice, alice, bd("5"), TransactionType.PAY, "t", null).status());
    }

    @Test
    void maxBalanceIsEnforced() throws SQLException {
        eco.ensureAccount(alice, "Alice");
        eco.ensureAccount(bob, "Bob");
        eco.set(alice, bd("999999"), "t", null);
        assertEquals(Status.BALANCE_LIMIT, eco.deposit(alice, bd("2"), TransactionType.ADMIN_GIVE, "t", null).status());
        eco.set(bob, bd("5"), "t", null);
        assertEquals(Status.BALANCE_LIMIT, eco.transfer(bob, alice, bd("2"), TransactionType.PAY, "t", null).status());
        assertEquals(bd("5.00"), balanceOf(bob));
        assertEquals(Status.BALANCE_LIMIT, eco.set(alice, bd("1000000.01"), "t", null).status());
    }

    @Test
    void transferIsAtomicAndLogged() throws SQLException {
        eco.ensureAccount(alice, "Alice");
        eco.ensureAccount(bob, "Bob");
        eco.deposit(alice, bd("100"), TransactionType.ADMIN_GIVE, "console", "gift");
        var result = eco.transfer(alice, bob, bd("30"), TransactionType.PAY, alice.toString(), null);
        assertEquals(Status.SUCCESS, result.status());
        assertEquals(bd("70.00"), result.balance());
        assertEquals(bd("30.00"), result.otherBalance());
        assertEquals(Status.INSUFFICIENT_FUNDS, eco.transfer(bob, alice, bd("30.01"), TransactionType.PAY, "t", null).status());
        assertEquals(bd("30.00"), balanceOf(bob));

        List<Transaction> history = eco.history(alice, 10, 0);
        assertEquals(2, history.size());
        assertEquals(TransactionType.PAY, history.get(0).type());
        assertEquals("Bob", history.get(0).targetName());
        assertEquals(TransactionType.ADMIN_GIVE, history.get(1).type());
        assertEquals("gift", history.get(1).reason());
        assertEquals(1, eco.history(bob, 10, 0).size());
    }

    @Test
    void balancesPersistAcrossRestart() throws SQLException {
        eco.ensureAccount(alice, "Alice");
        eco.deposit(alice, bd("42.42"), TransactionType.ADMIN_GIVE, "t", null);
        db.close();

        // nouveau pool + nouveau service = redémarrage du serveur
        db = openDb();
        EconomyService restarted = new EconomyService(db, settings("0.00", "1000000.00"), LOG);
        restarted.migrate();
        assertEquals(bd("42.42"), restarted.balance(alice).orElseThrow());
        assertEquals(bd("42.42"), restarted.ensureAccount(alice, "Alice"));
    }

    @Test
    void parallelWithdrawalsCannotDoubleSpend() throws Exception {
        eco.ensureAccount(alice, "Alice");
        eco.deposit(alice, bd("100"), TransactionType.ADMIN_GIVE, "t", null);
        ExecutorService pool = Executors.newFixedThreadPool(16);
        AtomicInteger ok = new AtomicInteger();
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 50; i++) {
            tasks.add(CompletableFuture.runAsync(() -> {
                if (eco.withdraw(alice, bd("10"), TransactionType.VAULT_WITHDRAW, "t", null).success()) {
                    ok.incrementAndGet();
                }
            }, pool));
        }
        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).join();
        pool.shutdown();
        assertEquals(10, ok.get(), "exactly 10 withdrawals of 10 fit in 100");
        assertEquals(bd("0.00"), balanceOf(alice));
    }

    @Test
    void parallelTransfersConserveMoney() throws Exception {
        UUID[] players = {alice, bob, carol};
        for (UUID p : players) {
            eco.ensureAccount(p, p.toString().substring(0, 8));
            eco.deposit(p, bd("1000"), TransactionType.ADMIN_GIVE, "t", null);
        }
        ExecutorService pool = Executors.newFixedThreadPool(16);
        Random random = new Random(42);
        AtomicInteger errors = new AtomicInteger();
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 400; i++) {
            UUID from = players[random.nextInt(3)];
            UUID to = players[random.nextInt(3)];
            BigDecimal amount = bd(String.valueOf(1 + random.nextInt(300)));
            tasks.add(CompletableFuture.runAsync(() -> {
                if (eco.transfer(from, to, amount, TransactionType.PAY, "t", null).status() == Status.ERROR) {
                    errors.incrementAndGet();
                }
            }, pool));
        }
        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).join();
        pool.shutdown();

        assertEquals(0, errors.get(), "no deadlock or SQL error");
        BigDecimal total = BigDecimal.ZERO;
        for (UUID p : players) {
            BigDecimal b = balanceOf(p);
            assertTrue(b.signum() >= 0, "balance must never be negative");
            total = total.add(b);
        }
        assertEquals(bd("3000.00"), total, "transfers must neither create nor destroy money");
    }

    @Test
    void cacheFollowsCommittedOperations() throws SQLException {
        eco.load(alice, "Alice");
        eco.ensureAccount(bob, "Bob");
        eco.deposit(alice, bd("50"), TransactionType.ADMIN_GIVE, "t", null);
        eco.transfer(alice, bob, bd("20"), TransactionType.PAY, "t", null);
        assertEquals(bd("30.00"), eco.cachedBalance(alice).orElseThrow());
        assertTrue(eco.cachedBalance(bob).isEmpty(), "offline players are not cached");
        eco.unload(alice);
        assertTrue(eco.cachedBalance(alice).isEmpty());
    }

    @Test
    void topIsOrderedByBalance() throws SQLException {
        eco.ensureAccount(alice, "Alice");
        eco.ensureAccount(bob, "Bob");
        eco.ensureAccount(carol, "Carol");
        eco.set(alice, bd("10"), "t", null);
        eco.set(bob, bd("300"), "t", null);
        eco.refreshTop();
        assertEquals(List.of("Bob", "Alice"), eco.top().stream().map(a -> a.name()).toList(), "zero balances are hidden");
    }

    @Test
    void depositUpToIsCappedLoggedAndRolledBackWithCaller() throws SQLException {
        eco.ensureAccount(alice, "Alice");
        eco.set(alice, bd("999990"), "t", null);

        EconomyService.PendingDeposit pending = db.inTransaction(c ->
                eco.depositUpTo(c, alice, bd("25.009"), TransactionType.SPAWNER_CLAIM, "Alice", "spawner test"));
        pending.afterCommit().run();
        assertEquals(Status.SUCCESS, pending.result().status());
        assertEquals(bd("10.00"), pending.deposited(), "capped by max balance");
        assertEquals(bd("1000000.00"), balanceOf(alice));
        assertEquals(TransactionType.SPAWNER_CLAIM, eco.history(alice, 1, 0).get(0).type());

        EconomyService.PendingDeposit full = db.inTransaction(c ->
                eco.depositUpTo(c, alice, bd("5"), TransactionType.SPAWNER_CLAIM, "Alice", null));
        assertEquals(Status.BALANCE_LIMIT, full.result().status());
        assertEquals(bd("0.00"), full.deposited());

        // si la transaction de l'appelant échoue, le dépôt est annulé
        eco.set(alice, bd("0"), "t", null);
        assertThrows(SQLException.class, () -> db.inTransaction(c -> {
            eco.depositUpTo(c, alice, bd("50"), TransactionType.COLLECTOR_CLAIM, "Alice", null);
            throw new SQLException("caller failure");
        }));
        assertEquals(bd("0.00"), balanceOf(alice));
        assertEquals(Status.NO_ACCOUNT, db.inTransaction(c ->
                eco.depositUpTo(c, bob, bd("5"), TransactionType.SPAWNER_CLAIM, "x", null)).result().status());
    }
}
