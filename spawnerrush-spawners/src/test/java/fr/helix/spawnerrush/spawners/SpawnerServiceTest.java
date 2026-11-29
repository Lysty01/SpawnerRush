package fr.helix.spawnerrush.spawners;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import fr.helix.spawnerrush.core.database.HikariDatabase;
import fr.helix.spawnerrush.economy.EconomyService;
import fr.helix.spawnerrush.economy.EconomySettings;
import fr.helix.spawnerrush.spawners.model.BlockPos;
import fr.helix.spawnerrush.spawners.model.ObjectState;
import fr.helix.spawnerrush.spawners.model.Rarity;
import fr.helix.spawnerrush.spawners.model.SpawnerData;
import fr.helix.spawnerrush.spawners.storage.SpawnerService;
import fr.helix.spawnerrush.spawners.storage.SpawnerService.Status;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Spawners et collecteurs contre une vraie base MariaDB (SR_TEST_DB_URL), avec une horloge contrôlée. */
class SpawnerServiceTest {

    private static final Logger LOG = Logger.getLogger("spawners-test");
    private static final long MINUTE = 60_000;

    private HikariDatabase db;
    private EconomyService eco;
    private SpawnerService service;
    private final AtomicLong clock = new AtomicLong(1_000_000_000_000L);
    private final AtomicReference<SpawnersSettings> settings = new AtomicReference<>(ProductionTest.defaults());

    private final UUID alice = UUID.randomUUID();
    private final UUID bob = UUID.randomUUID();

    private static HikariDatabase openDb() {
        String url = System.getenv("SR_TEST_DB_URL");
        Assumptions.assumeTrue(url != null && !url.isBlank(), "SR_TEST_DB_URL not set, skipping database test");
        return new HikariDatabase(url, System.getenv().getOrDefault("SR_TEST_DB_USER", "root"),
                System.getenv().getOrDefault("SR_TEST_DB_PASSWORD", ""), 10, 1, 5000, 1_800_000, LOG);
    }

    private static BigDecimal bd(String v) {
        return new BigDecimal(v);
    }

    private static BlockPos at(int x, int z) {
        return new BlockPos("world", x, 64, z);
    }

    @BeforeEach
    void setUp() throws SQLException {
        db = openDb();
        db.withConnection(c -> {
            try (Statement s = c.createStatement()) {
                for (String t : new String[] {"sr_spawner_events", "sr_spawners", "sr_collectors", "sr_eco_transactions", "sr_eco_accounts"}) {
                    s.execute("DROP TABLE IF EXISTS " + t);
                }
                s.execute("CREATE TABLE IF NOT EXISTS sr_schema_versions (module VARCHAR(64) PRIMARY KEY, version INT NOT NULL,"
                        + " updated_at TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP)");
                s.execute("DELETE FROM sr_schema_versions WHERE module IN ('economy', 'spawners')");
            }
            return null;
        });
        eco = new EconomyService(db, EconomySettings.defaults(), LOG);
        eco.migrate();
        eco.ensureAccount(alice, "Alice");
        eco.ensureAccount(bob, "Bob");
        service = newService();
        service.migrate();
    }

    private SpawnerService newService() {
        return new SpawnerService(db, eco, settings::get, clock::get, LOG);
    }

    @AfterEach
    void tearDown() {
        if (db != null) {
            db.close();
        }
    }

    private SpawnerData create(String mob, int level) {
        SpawnerService.SpawnerResult r = service.createSpawner(mob, Rarity.COMMON, level, alice, "Alice", "TEST", "test");
        assertEquals(Status.SUCCESS, r.status());
        return r.spawner();
    }

    private SpawnerData placed(String mob, BlockPos pos, UUID owner) {
        SpawnerData s = create(mob, 1);
        assertEquals(Status.SUCCESS, service.place(s.id(), pos, owner, owner.equals(alice) ? "Alice" : "Bob").status());
        return s;
    }

    private BigDecimal balance(UUID player) throws SQLException {
        return eco.balance(player).orElseThrow();
    }

    private void advance(long ms) {
        clock.addAndGet(ms);
    }

    // ------------------------------------------------------------------ production et récupération

    @Test
    void placedSpawnerProducesEvenWhileUnloadedAndClaimCreditsThePlayer() throws SQLException {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(10 * MINUTE);
        assertEquals(bd("50.000000"), service.viewSpawner(s.id()).orElseThrow().liveStored());

        advance(3L * 24 * 60 * MINUTE - 10 * MINUTE); // 3 jours hors ligne, aucun chunk chargé
        SpawnerService.ClaimResult claim = service.claimSpawner(s.id(), alice, "Alice", alice);
        assertEquals(Status.SUCCESS, claim.status());
        assertEquals(bd("21600.00"), claim.claimed());
        assertEquals(bd("21600.00"), balance(alice));
        assertEquals(Status.NOTHING_TO_CLAIM, service.claimSpawner(s.id(), alice, "Alice", alice).status());
    }

    @Test
    void fractionsOfCentsStayInTheSpawner() throws SQLException {
        SpawnerData a = create("ZOMBIE", 4);
        service.place(a.id(), at(2, 2), alice, "Alice");
        advance(MINUTE);
        SpawnerService.ClaimResult claim = service.claimSpawner(a.id(), alice, "Alice", null);
        assertEquals(bd("16.87"), claim.claimed());
        assertEquals(bd("0.005000"), claim.remaining());
    }

    @Test
    void onlyTheOwnerCanClaimWhenRequired() {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(MINUTE);
        assertEquals(Status.NOT_OWNER, service.claimSpawner(s.id(), bob, "Bob", bob).status());
    }

    @Test
    void parallelClaimsNeverPayTwice() throws Exception {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(60 * MINUTE); // 300 $
        ExecutorService pool = Executors.newFixedThreadPool(10);
        List<CompletableFuture<SpawnerService.ClaimResult>> claims = new ArrayList<>();
        for (int i = 0; i < 20; i++) {
            claims.add(CompletableFuture.supplyAsync(() -> service.claimSpawner(s.id(), alice, "Alice", alice), pool));
        }
        BigDecimal total = BigDecimal.ZERO;
        int errors = 0;
        for (var f : claims) {
            SpawnerService.ClaimResult r = f.join();
            total = total.add(r.claimed());
            errors += r.status() == Status.ERROR ? 1 : 0;
        }
        pool.shutdown();
        assertEquals(0, errors);
        assertEquals(0, bd("300").compareTo(total), "the 300 $ are paid exactly once");
        assertEquals(bd("300.00"), balance(alice));
    }

    // ------------------------------------------------------------------ placement, casse, vol

    @Test
    void anIdCanOnlyBePlacedOnceAndALocationHoldsOneObject() {
        SpawnerData s = create("ZOMBIE", 1);
        assertEquals(Status.SUCCESS, service.place(s.id(), at(1, 1), alice, "Alice").status());
        assertEquals(Status.INVALID_STATE, service.place(s.id(), at(3, 3), alice, "Alice").status(), "duplicated item");
        SpawnerData other = create("ZOMBIE", 1);
        assertEquals(Status.LOCATION_TAKEN, service.place(other.id(), at(1, 1), alice, "Alice").status());
        assertEquals(Status.NOT_FOUND, service.place(UUID.randomUUID(), at(4, 4), alice, "Alice").status(), "forged item");
    }

    @Test
    void breakingACopiedBlockElsewhereIsRefused() {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        assertEquals(Status.MISMATCH, service.breakSpawner(s.id(), at(9, 9), "Cheater").status());
        assertEquals(Status.SUCCESS, service.breakSpawner(s.id(), at(1, 1), "Alice").status());
        UUID col = service.createCollector(alice, "Alice", "TEST", "test").collector().id();
        service.placeCollector(col, at(8, 8), alice, "Alice");
        assertEquals(Status.MISMATCH, service.breakCollector(col, at(7, 7), "Cheater").status());
    }

    @Test
    void parallelPlacementsOfTheSameIdSucceedOnce() throws Exception {
        SpawnerData s = create("ZOMBIE", 1);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        AtomicInteger ok = new AtomicInteger();
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            BlockPos pos = at(i, 5);
            tasks.add(CompletableFuture.runAsync(() -> {
                if (service.place(s.id(), pos, alice, "Alice").success()) {
                    ok.incrementAndGet();
                }
            }, pool));
        }
        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).join();
        pool.shutdown();
        assertEquals(1, ok.get());
    }

    @Test
    void brokenSpawnerKeepsItsMoneyStopsProducingAndCanBeStolen() throws SQLException {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(10 * MINUTE);
        SpawnerService.SpawnerResult broken = service.breakSpawner(s.id(), null, "Bob");
        assertEquals(Status.SUCCESS, broken.status());
        assertEquals(ObjectState.ITEM, broken.spawner().state());
        assertEquals(bd("50.000000"), broken.spawner().stored());
        assertEquals(Status.INVALID_STATE, service.breakSpawner(s.id(), null, "Bob").status(), "no double break");

        advance(60 * MINUTE); // sous forme d'objet : aucune production
        assertEquals(bd("50.000000"), service.viewSpawner(s.id()).orElseThrow().liveStored());

        // Bob replace le spawner volé : il en devient propriétaire et récupère l'argent
        assertEquals(Status.SUCCESS, service.place(s.id(), at(20, 20), bob, "Bob").status());
        assertEquals(bob, service.viewSpawner(s.id()).orElseThrow().data().owner());
        assertEquals(Status.NOT_OWNER, service.claimSpawner(s.id(), alice, "Alice", alice).status());
        assertEquals(bd("50.00"), service.claimSpawner(s.id(), bob, "Bob", bob).claimed());
        assertEquals(bd("0.00"), balance(alice));
    }

    // ------------------------------------------------------------------ fusion

    @Test
    void mergeCreatesNextLevelAndKeepsTheMoney() throws SQLException {
        SpawnerData a = placed("ZOMBIE", at(1, 1), alice);
        SpawnerData b = placed("ZOMBIE", at(2, 1), alice);
        advance(2 * MINUTE);
        service.breakSpawner(a.id(), null, "Alice"); // 10 $
        advance(2 * MINUTE);
        service.breakSpawner(b.id(), null, "Alice"); // 20 $

        SpawnerService.MergeResult merged = service.merge(a.id(), b.id(), alice, "Alice");
        assertEquals(Status.SUCCESS, merged.status());
        assertEquals(2, merged.result().level());
        assertEquals(bd("30.000000"), merged.result().stored());
        assertEquals(bd("7.500000"), service.viewSpawner(merged.result().id()).orElseThrow().perMinute());
        assertEquals(Status.INVALID_STATE, service.merge(a.id(), b.id(), alice, "Alice").status(), "ids consumed");
        assertEquals(Status.INVALID_STATE, service.place(a.id(), at(5, 5), alice, "Alice").status(), "merged item cannot be placed");
    }

    @Test
    void mergeRequiresSameTypeSameLevelAndItems() {
        SpawnerData z1 = create("ZOMBIE", 1);
        SpawnerData z2 = create("ZOMBIE", 2);
        SpawnerData s1 = create("SKELETON", 1);
        assertEquals(Status.MISMATCH, service.merge(z1.id(), z2.id(), alice, "Alice").status());
        assertEquals(Status.MISMATCH, service.merge(z1.id(), s1.id(), alice, "Alice").status());
        assertEquals(Status.MISMATCH, service.merge(z1.id(), z1.id(), alice, "Alice").status());
        SpawnerData placedOne = placed("ZOMBIE", at(1, 1), alice);
        SpawnerService.MergeResult r = service.merge(z1.id(), placedOne.id(), alice, "Alice");
        assertEquals(Status.INVALID_STATE, r.status());
        assertEquals(List.of(z1.id()), r.returnable().stream().map(SpawnerData::id).toList(), "valid item is given back");
    }

    @Test
    void parallelMergesOfTheSamePairSucceedOnce() throws Exception {
        SpawnerData a = create("ZOMBIE", 1);
        SpawnerData b = create("ZOMBIE", 1);
        ExecutorService pool = Executors.newFixedThreadPool(8);
        AtomicInteger ok = new AtomicInteger();
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 8; i++) {
            tasks.add(CompletableFuture.runAsync(() -> {
                if (service.merge(a.id(), b.id(), alice, "Alice").success()) {
                    ok.incrementAndGet();
                }
            }, pool));
        }
        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).join();
        pool.shutdown();
        assertEquals(1, ok.get());
    }

    @Test
    void technicalLimitsAreEnforced() throws SQLException {
        YamlConfiguration yml = ProductionTest.defaultConfig();
        yml.set("limits.max-level", 2);
        yml.set("limits.max-stored", "100");
        settings.set(SpawnersSettings.from(yml, LOG));
        assertEquals(Status.MAX_LEVEL, service.createSpawner("ZOMBIE", Rarity.COMMON, 3, alice, "Alice", "T", "t").status());
        SpawnerData a = create("ZOMBIE", 2);
        SpawnerData b = create("ZOMBIE", 2);
        assertEquals(Status.MAX_LEVEL, service.merge(a.id(), b.id(), alice, "Alice").status());
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(10_000 * MINUTE);
        assertEquals(Status.SUCCESS, service.claimSpawner(s.id(), alice, "Alice", null).status());
        assertEquals(0, bd("100").compareTo(balance(alice)), "capped at max-stored");
    }

    // ------------------------------------------------------------------ collecteurs

    @Test
    void collectorLinksSpawnersOfItsChunkAndCollectsOffline() throws SQLException {
        SpawnerData a = placed("ZOMBIE", at(1, 1), alice);
        SpawnerData b = placed("ZOMBIE", at(2, 2), alice);
        SpawnerData bobs = placed("ZOMBIE", at(3, 3), bob);
        advance(10 * MINUTE); // 50 $ chacun

        UUID col = service.createCollector(alice, "Alice", "TEST", "test").collector().id();
        SpawnerService.CollectorResult placedCol = service.placeCollector(col, at(8, 8), alice, "Alice");
        assertEquals(Status.SUCCESS, placedCol.status());
        assertEquals(2, placedCol.linked(), "SAME_OWNER: Bob's spawner is not linked");
        assertEquals(bd("100.000000"), placedCol.collector().stored());
        assertEquals(Status.LINKED, service.claimSpawner(a.id(), alice, "Alice", null).status());

        SpawnerData c = placed("ZOMBIE", at(4, 4), alice); // relié automatiquement
        assertEquals(col, service.viewSpawner(c.id()).orElseThrow().data().collectorId());

        advance(10 * MINUTE); // 3 spawners x 50 $
        SpawnerService.CollectorView view = service.viewCollector(col).orElseThrow();
        assertEquals(3, view.linkedSpawners());
        assertEquals(0, bd("250").compareTo(view.liveStored()));

        SpawnerService.ClaimResult claim = service.claimCollector(col, alice, "Alice", alice);
        assertEquals(bd("250.00"), claim.claimed());
        assertEquals(bd("250.00"), balance(alice));
        assertEquals(bd("100.000000"), service.viewSpawner(bobs.id()).orElseThrow().liveStored(), "Bob's spawner kept its own money");

        UUID second = service.createCollector(alice, "Alice", "TEST", "test").collector().id();
        assertEquals(Status.CHUNK_TAKEN, service.placeCollector(second, at(9, 9), alice, "Alice").status());
        assertEquals(Status.SUCCESS, service.placeCollector(second, at(40, 40), alice, "Alice").status(), "other chunk is fine");
        assertEquals(col, service.viewSpawner(b.id()).orElseThrow().data().collectorId());
    }

    @Test
    void stolenCollectorKeepsItsMoneyAndLinkedSpawnersFallBackToThemselves() throws SQLException {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        UUID col = service.createCollector(alice, "Alice", "TEST", "test").collector().id();
        service.placeCollector(col, at(8, 8), alice, "Alice");
        advance(10 * MINUTE);

        SpawnerService.CollectorResult broken = service.breakCollector(col, null, "Bob");
        assertEquals(Status.SUCCESS, broken.status());
        assertEquals(bd("50.000000"), broken.collector().stored());
        assertEquals(Status.INVALID_STATE, service.breakCollector(col, null, "Bob").status(), "no double break");
        assertNull(service.viewSpawner(s.id()).orElseThrow().data().collectorId());

        advance(10 * MINUTE);
        assertEquals(bd("50.000000"), service.viewSpawner(s.id()).orElseThrow().liveStored(), "spawner produces for itself again");
        assertEquals(Status.SUCCESS, service.placeCollector(col, at(100, 100), bob, "Bob").status());
        assertEquals(bd("50.00"), service.claimCollector(col, bob, "Bob", bob).claimed());
    }

    @Test
    void breakingALinkedSpawnerSendsItsProductionToTheCollector() throws SQLException {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        UUID col = service.createCollector(alice, "Alice", "TEST", "test").collector().id();
        service.placeCollector(col, at(8, 8), alice, "Alice");
        advance(10 * MINUTE);
        SpawnerService.SpawnerResult broken = service.breakSpawner(s.id(), null, "Bob");
        assertEquals(bd("0.000000"), broken.spawner().stored());
        assertEquals(0, bd("50").compareTo(service.viewCollector(col).orElseThrow().liveStored()));
    }

    // ------------------------------------------------------------------ robustesse

    @Test
    void dataSurvivesARestart() throws SQLException {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(10 * MINUTE);
        db.close();
        db = openDb();
        eco = new EconomyService(db, EconomySettings.defaults(), LOG);
        service = newService();
        service.migrate();
        SpawnerService.SpawnerView view = service.viewSpawner(s.id()).orElseThrow();
        assertEquals(ObjectState.PLACED, view.data().state());
        assertEquals(bd("50.000000"), view.liveStored());
    }

    @Test
    void lostDatabaseReturnsErrorsAndChangesNothing() throws SQLException {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(10 * MINUTE);
        db.close(); // MariaDB injoignable
        assertEquals(Status.ERROR, service.claimSpawner(s.id(), alice, "Alice", alice).status());
        assertEquals(Status.ERROR, service.breakSpawner(s.id(), null, "Alice").status());
        assertEquals(Status.ERROR, service.createSpawner("ZOMBIE", Rarity.COMMON, 1, alice, "Alice", "T", "t").status());

        db = openDb();
        eco = new EconomyService(db, EconomySettings.defaults(), LOG);
        service = newService();
        SpawnerService.SpawnerView view = service.viewSpawner(s.id()).orElseThrow();
        assertEquals(ObjectState.PLACED, view.data().state());
        assertEquals(bd("50.000000"), view.liveStored());
        assertEquals(bd("0.00"), balance(alice));
    }

    @Test
    void reloadSettlesWithOldRatesFirst() throws SQLException {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(10 * MINUTE); // 50 $ à l'ancien taux
        assertEquals(1, service.settleAll());
        YamlConfiguration yml = ProductionTest.defaultConfig();
        yml.set("rarities.COMMON.production-per-minute", 100);
        settings.set(SpawnersSettings.from(yml, LOG));
        advance(MINUTE); // + 100 $ au nouveau taux
        assertEquals(bd("150.000000"), service.viewSpawner(s.id()).orElseThrow().liveStored());
    }

    @Test
    void everyOperationIsTraced() throws SQLException {
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(MINUTE);
        service.claimSpawner(s.id(), alice, "Alice", alice);
        service.breakSpawner(s.id(), null, "Bob");
        List<String> actions = service.history(s.id(), 10, 0).stream().map(SpawnerService.Event::action).toList();
        assertEquals(List.of("BROKEN", "CLAIMED", "PLACED", "CREATED"), actions);
        assertTrue(eco.history(alice, 5, 0).stream().anyMatch(t -> t.type().name().equals("SPAWNER_CLAIM")));
    }
}
