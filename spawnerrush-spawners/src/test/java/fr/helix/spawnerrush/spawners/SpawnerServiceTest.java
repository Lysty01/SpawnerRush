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
import fr.helix.spawnerrush.spawners.model.SpawnerKind;
import fr.helix.spawnerrush.spawners.storage.SpawnerService;
import fr.helix.spawnerrush.spawners.storage.SpawnerService.MergeInput;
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
    void noLevelLimitButStorageStaysCapped() throws SQLException {
        YamlConfiguration yml = ProductionTest.defaultConfig();
        yml.set("limits.max-level", 2); // ancienne clé : ignorée
        yml.set("limits.max-stored", "100");
        settings.set(SpawnersSettings.from(yml, LOG));
        assertEquals(Status.SUCCESS, service.createSpawner("ZOMBIE", Rarity.COMMON, 3, alice, "Alice", "T", "t").status());
        SpawnerData a = create("ZOMBIE", 100);
        SpawnerData b = create("ZOMBIE", 100);
        SpawnerService.MergeResult merged = service.merge(a.id(), b.id(), alice, "Alice");
        assertEquals(Status.SUCCESS, merged.status(), "100 + 100 = 101, no arbitrary maximum");
        assertEquals(101, merged.result().level());
        SpawnerData huge = create("ZOMBIE", 1_000_000);
        assertEquals(0, bd("100").compareTo(settings.get().perMinute("ZOMBIE", Rarity.COMMON, huge.level())),
                "production of huge levels is computed instantly and capped");
        assertEquals(Status.MAX_LEVEL, service.createSpawner("ZOMBIE", Rarity.COMMON, 0, alice, "Alice", "T", "t").status());
        SpawnerData s = placed("ZOMBIE", at(1, 1), alice);
        advance(10_000 * MINUTE);
        assertEquals(Status.SUCCESS, service.claimSpawner(s.id(), alice, "Alice", null).status());
        assertEquals(0, bd("100").compareTo(balance(alice)), "capped at max-stored");
    }

    // ------------------------------------------------------------------ spawners vides empilables (STACKED)

    private static final SpawnerKind ZOMBIE_1 = new SpawnerKind("ZOMBIE", Rarity.COMMON, 1);

    private int stacked(SpawnerKind kind) throws SQLException {
        return service.countStacked(kind);
    }

    private static List<MergeInput> twoFromStack(SpawnerKind kind) {
        return List.of(MergeInput.stacked(kind), MergeInput.stacked(kind));
    }

    /** Simule un ancien spawner (avant l'empilement) : objet unique à l'état ITEM. */
    private SpawnerData legacyItem(String mob, int level, String stored) throws SQLException {
        SpawnerData s = create(mob, level);
        db.withConnection(c -> {
            try (Statement st = c.createStatement()) {
                st.execute("UPDATE sr_spawners SET state = 'ITEM', stored = " + stored + " WHERE id = '" + s.id() + "'");
            }
            return null;
        });
        return service.viewSpawner(s.id()).orElseThrow().data();
    }

    @Test
    void dropsAndAdminGiveCreateStackableEmptySpawners() throws SQLException {
        assertEquals(ObjectState.STACKED, create("ZOMBIE", 1).state());
        assertEquals(5, service.createStacked(ZOMBIE_1, 5, alice, "Alice", "TEST", "give"));
        assertEquals(6, stacked(ZOMBIE_1));
        assertEquals(0, stacked(new SpawnerKind("ZOMBIE", Rarity.COMMON, 2)), "levels never mix");
        assertEquals(0, stacked(new SpawnerKind("SKELETON", Rarity.COMMON, 1)), "types never mix");
        assertTrue(service.spawnersOf(alice, 100, 0).isEmpty(), "empty spawners belong to nobody until placed");
    }

    @Test
    void placingFromAStackConsumesExactlyOneSpawnerAndCopiesCannotCreateMore() throws Exception {
        service.createStacked(ZOMBIE_1, 3, alice, "Alice", "TEST", "give");
        ExecutorService pool = Executors.newFixedThreadPool(10);
        AtomicInteger ok = new AtomicInteger();
        AtomicInteger refused = new AtomicInteger();
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) { // 10 poses simultanées avec des objets copiés, 3 spawners réels
            BlockPos pos = at(i, 7);
            tasks.add(CompletableFuture.runAsync(() -> {
                Status st = service.placeStacked(ZOMBIE_1, pos, alice, "Alice").status();
                (st == Status.SUCCESS ? ok : refused).incrementAndGet();
                assertTrue(st == Status.SUCCESS || st == Status.INVALID_STATE, st.name());
            }, pool));
        }
        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).join();
        pool.shutdown();
        assertEquals(3, ok.get());
        assertEquals(7, refused.get());
        assertEquals(0, stacked(ZOMBIE_1));
        assertEquals(3, service.spawnersOf(alice, 100, 0).size());
    }

    @Test
    void breakingAnEmptySpawnerMakesItStackableAgainButMoneyKeepsItUnique() throws SQLException {
        SpawnerData linked = create("ZOMBIE", 1);
        UUID col = service.createCollector(alice, "Alice", "TEST", "test").collector().id();
        service.placeCollector(col, at(1, 1), alice, "Alice");
        service.place(linked.id(), at(2, 1), alice, "Alice");
        advance(10 * MINUTE);
        SpawnerData empty = service.breakSpawner(linked.id(), null, "Alice").spawner();
        assertEquals(ObjectState.STACKED, empty.state(), "its production went to the collector");
        assertEquals(1, stacked(ZOMBIE_1));

        SpawnerData rich = placed("ZOMBIE", at(40, 40), alice);
        advance(MINUTE);
        SpawnerData unique = service.breakSpawner(rich.id(), null, "Alice").spawner();
        assertEquals(ObjectState.ITEM, unique.state(), "a spawner holding money stays a unique item");
        assertEquals(bd("5.000000"), unique.stored());

        // Moins d'un centime (reste d'une récupération) : vide, le reste du centime reste attaché à sa ligne.
        SpawnerData claimed = placed("ZOMBIE", at(41, 40), alice);
        advance(MINUTE / 600); // 0,0083 $
        SpawnerData fraction = service.breakSpawner(claimed.id(), null, "Alice").spawner();
        assertEquals(ObjectState.STACKED, fraction.state());
        assertEquals(bd("0.008333"), fraction.stored(), "the fraction of a cent is kept, not lost");
    }

    @Test
    void mergeFromAStackConsumesExactlyTwoAndGivesTheNextLevel() throws SQLException {
        service.createStacked(ZOMBIE_1, 5, alice, "Alice", "TEST", "give");
        SpawnerService.MergeResult r = service.merge(twoFromStack(ZOMBIE_1), alice, "Alice");
        assertEquals(Status.SUCCESS, r.status());
        assertEquals(2, r.result().level());
        assertEquals(ObjectState.STACKED, r.result().state(), "no money: the result stacks too");
        assertEquals(3, stacked(ZOMBIE_1), "exactly two consumed");
        assertEquals(1, stacked(new SpawnerKind("ZOMBIE", Rarity.COMMON, 2)));

        service.createStacked(new SpawnerKind("ZOMBIE", Rarity.COMMON, 2), 1, alice, "Alice", "TEST", "give");
        SpawnerService.MergeResult t3 = service.merge(twoFromStack(new SpawnerKind("ZOMBIE", Rarity.COMMON, 2)), alice, "Alice");
        assertEquals(3, t3.result().level(), "2 x T2 = 1 x T3");
    }

    @Test
    void mergeRefusesCopiesAndIncompatibleSpawnersWithoutConsumingAnything() throws SQLException {
        service.createStacked(ZOMBIE_1, 1, alice, "Alice", "TEST", "give");
        SpawnerService.MergeResult copy = service.merge(twoFromStack(ZOMBIE_1), alice, "Alice");
        assertEquals(Status.INVALID_STATE, copy.status(), "only one real spawner behind two items");
        assertEquals(1, copy.returnable().size(), "the real one is given back");
        assertEquals(1, stacked(ZOMBIE_1), "nothing consumed");

        SpawnerKind zombie2 = new SpawnerKind("ZOMBIE", Rarity.COMMON, 2);
        service.createStacked(zombie2, 1, alice, "Alice", "TEST", "give");
        SpawnerService.MergeResult levels = service.merge(
                List.of(MergeInput.stacked(ZOMBIE_1), MergeInput.stacked(zombie2)), alice, "Alice");
        assertEquals(Status.MISMATCH, levels.status());
        assertEquals(2, levels.returnable().size());
        assertEquals(1, stacked(ZOMBIE_1));
        assertEquals(1, stacked(zombie2));
        assertEquals(Status.MISMATCH, service.merge(List.of(MergeInput.stacked(ZOMBIE_1)), alice, "Alice").status());
    }

    @Test
    void mergeOfAStackWithASpawnerHoldingMoneyKeepsTheMoney() throws SQLException {
        service.createStacked(ZOMBIE_1, 1, alice, "Alice", "TEST", "give");
        SpawnerData rich = placed("ZOMBIE", at(1, 1), alice);
        advance(2 * MINUTE);
        service.breakSpawner(rich.id(), null, "Alice"); // 10 $
        SpawnerService.MergeResult r = service.merge(
                List.of(MergeInput.unique(rich.id()), MergeInput.stacked(ZOMBIE_1)), alice, "Alice");
        assertEquals(Status.SUCCESS, r.status());
        assertEquals(ObjectState.ITEM, r.result().state());
        assertEquals(bd("10.000000"), r.result().stored());
        assertEquals(0, stacked(ZOMBIE_1));
    }

    @Test
    void parallelMergesFromAStackNeverDuplicate() throws Exception {
        service.createStacked(ZOMBIE_1, 5, alice, "Alice", "TEST", "give");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        AtomicInteger ok = new AtomicInteger();
        List<CompletableFuture<Void>> tasks = new ArrayList<>();
        for (int i = 0; i < 8; i++) { // shift-clics, crafts multiples, objets copiés…
            tasks.add(CompletableFuture.runAsync(() -> {
                if (service.merge(twoFromStack(ZOMBIE_1), alice, "Alice").success()) {
                    ok.incrementAndGet();
                }
            }, pool));
        }
        CompletableFuture.allOf(tasks.toArray(CompletableFuture[]::new)).join();
        pool.shutdown();
        assertEquals(2, ok.get(), "5 spawners = 2 fusions at most");
        assertEquals(1, stacked(ZOMBIE_1));
        assertEquals(2, stacked(new SpawnerKind("ZOMBIE", Rarity.COMMON, 2)));
    }

    @Test
    void oldItemsAreConvertedWithoutLosingSpawnersOrMoney() throws SQLException {
        SpawnerData empty = legacyItem("ZOMBIE", 1, "0");
        SpawnerData fraction = legacyItem("ZOMBIE", 1, "0.004");
        SpawnerData rich = legacyItem("ZOMBIE", 1, "12.5");
        SpawnerData placedOne = placed("ZOMBIE", at(1, 1), alice);
        UUID unknown = UUID.randomUUID();
        var states = service.stackLegacy(List.of(empty.id(), fraction.id(), rich.id(), placedOne.id(), unknown), "Alice");
        assertEquals(ObjectState.STACKED, states.get(empty.id()).state());
        assertEquals(ObjectState.STACKED, states.get(fraction.id()).state());
        assertEquals(bd("0.004000"), states.get(fraction.id()).stored(), "fraction of a cent kept");
        assertEquals(ObjectState.ITEM, states.get(rich.id()).state(), "money keeps it unique");
        assertEquals(bd("12.500000"), states.get(rich.id()).stored());
        assertEquals(ObjectState.PLACED, states.get(placedOne.id()).state(), "a copy of a placed spawner is not converted");
        assertNull(states.get(unknown));
        assertEquals(2, stacked(ZOMBIE_1));
        // Conversion idempotente, et un ancien objet resté quelque part reste utilisable une seule fois.
        assertEquals(ObjectState.STACKED, service.stackLegacy(List.of(empty.id()), "Alice").get(empty.id()).state());
        assertEquals(Status.SUCCESS, service.place(empty.id(), at(5, 5), alice, "Alice").status());
        assertEquals(1, stacked(ZOMBIE_1));
        assertEquals(Status.INVALID_STATE, service.place(empty.id(), at(6, 6), alice, "Alice").status());
    }

    @Test
    void schemaV2KeepsExistingRows() throws SQLException {
        SpawnerData old = legacyItem("ZOMBIE", 3, "7");
        service.migrate(); // déjà à jour : sans effet
        SpawnerData again = service.viewSpawner(old.id()).orElseThrow().data();
        assertEquals(ObjectState.ITEM, again.state());
        assertEquals(bd("7.000000"), again.stored());
        assertEquals(3, again.level());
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
