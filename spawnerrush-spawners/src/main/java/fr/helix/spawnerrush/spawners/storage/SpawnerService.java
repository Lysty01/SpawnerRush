package fr.helix.spawnerrush.spawners.storage;

import fr.helix.spawnerrush.core.database.Database;
import fr.helix.spawnerrush.core.database.SchemaMigrator;
import fr.helix.spawnerrush.core.database.SqlFunction;
import fr.helix.spawnerrush.economy.EconomyService;
import fr.helix.spawnerrush.economy.model.TransactionType;
import fr.helix.spawnerrush.spawners.Production;
import fr.helix.spawnerrush.spawners.SpawnersSettings;
import fr.helix.spawnerrush.spawners.model.BlockPos;
import fr.helix.spawnerrush.spawners.model.CollectorData;
import fr.helix.spawnerrush.spawners.model.ObjectState;
import fr.helix.spawnerrush.spawners.model.Rarity;
import fr.helix.spawnerrush.spawners.model.SpawnerData;
import fr.helix.spawnerrush.spawners.model.SpawnerKind;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.SQLTransactionRollbackException;
import java.sql.Types;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Toute la logique des spawners et collecteurs. MariaDB est la seule source de vérité.
 *
 * <ul>
 *   <li>Chaque opération est une transaction : tout ou rien, même en cas de crash ou de coupure MariaDB.</li>
 *   <li>Les lignes sont verrouillées ({@code FOR UPDATE}) : deux opérations simultanées sur le même objet s'enchaînent.</li>
 *   <li>Un identifiant ne change d'état qu'une fois ({@code ITEM → PLACED → ITEM}, {@code ITEM → MERGED}) :
 *       un objet dupliqué ne peut être ni posé ni fusionné deux fois.</li>
 *   <li>Production calculée à partir des horodatages : aucune tâche de fond, aucun chunk chargé.</li>
 *   <li>Ordre des verrous : collecteur avant spawners, spawners par identifiant croissant.</li>
 * </ul>
 *
 * Toutes les méthodes sont bloquantes : les appeler sur {@link #executor()}, jamais sur le thread principal.
 */
public final class SpawnerService {

    public static final String SPAWNER = "SPAWNER";
    public static final String COLLECTOR = "COLLECTOR";

    public enum Status {
        SUCCESS, NOT_FOUND, INVALID_STATE, LOCATION_TAKEN, CHUNK_TAKEN, NOT_OWNER, LINKED,
        NOTHING_TO_CLAIM, BALANCE_LIMIT, NO_ACCOUNT, MISMATCH, MAX_LEVEL, ERROR
    }

    public record SpawnerResult(Status status, SpawnerData spawner) {
        public boolean success() {
            return status == Status.SUCCESS;
        }
    }

    public record CollectorResult(Status status, CollectorData collector, int linked) {
        public boolean success() {
            return status == Status.SUCCESS;
        }
    }

    /** {@code claimed} : argent crédité au joueur ; {@code remaining} : ce qui reste stocké (fractions de centime, plafond du compte). */
    public record ClaimResult(Status status, BigDecimal claimed, BigDecimal remaining) {
        public boolean success() {
            return status == Status.SUCCESS;
        }
    }

    /** {@code returnable} : spawners encore valides à rendre au joueur si la fusion est refusée. */
    public record MergeResult(Status status, SpawnerData result, List<SpawnerData> returnable) {
        public boolean success() {
            return status == Status.SUCCESS;
        }
    }

    /** Spawner + production en direct. {@code liveStored} vaut 0 si l'argent part vers un collecteur. */
    public record SpawnerView(SpawnerData data, BigDecimal liveStored, BigDecimal perMinute) {
    }

    /** Collecteur + argent en direct (stock + production non réglée des spawners reliés). */
    public record CollectorView(CollectorData data, BigDecimal liveStored, int linkedSpawners, BigDecimal perMinute) {
    }

    public record Event(long id, String objectType, UUID objectId, String action, String actor, BlockPos pos,
                        BigDecimal amount, String details, Instant at) {
    }

    private static final String SPAWNER_COLUMNS =
            "id, mob_type, rarity, level, owner_uuid, owner_name, state, world, x, y, z, stored, last_update, collector_id";
    private static final String COLLECTOR_COLUMNS = "id, owner_uuid, owner_name, state, world, x, y, z, stored";

    private final Database database;
    private final EconomyService economy;
    private final Supplier<SpawnersSettings> settings;
    private final LongSupplier clock;
    private final Logger logger;

    public SpawnerService(Database database, EconomyService economy, Supplier<SpawnersSettings> settings,
                          LongSupplier clock, Logger logger) {
        this.database = database;
        this.economy = economy;
        this.settings = settings;
        this.clock = clock;
        this.logger = logger;
    }

    public void migrate() throws SQLException {
        SchemaMigrator.migrate(database, SpawnersSchema.MODULE, SpawnersSchema.MIGRATIONS);
    }

    public Executor executor() {
        return database.executor();
    }

    // ================================================================== spawners

    /**
     * Crée un spawner vide, empilable (état STACKED) : drop d'un mob, commande admin.
     * Aucun niveau maximum ; seul un niveau inférieur à 1 est refusé.
     */
    public SpawnerResult createSpawner(String mobType, Rarity rarity, int level, UUID owner, String ownerName,
                                       String actor, String reason) {
        if (level < 1) {
            return new SpawnerResult(Status.MAX_LEVEL, null);
        }
        UUID id = UUID.randomUUID();
        long now = clock.getAsLong();
        return guard(() -> tx(c -> {
            insertSpawner(c, id, mobType, rarity, level, owner, ownerName, zero(), now, ObjectState.STACKED);
            event(c, SPAWNER, id, "CREATED", actor, null, null, reason + " " + mobType + " L" + level);
            return new SpawnerResult(Status.SUCCESS, lockSpawner(c, id));
        }), r -> new SpawnerResult(r, null));
    }

    /** Crée {@code count} spawners vides identiques en une transaction (tout ou rien). Renvoie le nombre créé. */
    public int createStacked(SpawnerKind kind, int count, UUID owner, String ownerName, String actor, String reason) {
        if (kind.level() < 1 || count < 1) {
            return 0;
        }
        long now = clock.getAsLong();
        return guard(() -> tx(c -> {
            for (int i = 0; i < count; i++) {
                UUID id = UUID.randomUUID();
                insertSpawner(c, id, kind.mobType(), kind.rarity(), kind.level(), owner, ownerName, zero(), now, ObjectState.STACKED);
                event(c, SPAWNER, id, "CREATED", actor, null, null, reason + " " + kind.mobType() + " L" + kind.level());
            }
            return count;
        }), r -> 0);
    }

    /**
     * Pose un spawner unique (objet avec identifiant). Refusé si l'identifiant n'est pas à l'état ITEM
     * (objet dupliqué, déjà posé, fusionné). S'il existe un collecteur compatible dans le chunk,
     * le spawner s'y relie et son argent y est transféré.
     */
    public SpawnerResult place(UUID id, BlockPos pos, UUID player, String playerName) {
        long now = clock.getAsLong();
        try {
            return tx(c -> {
                SpawnerData s = lockSpawner(c, id);
                if (s == null) {
                    return new SpawnerResult(Status.NOT_FOUND, null);
                }
                if (s.state() != ObjectState.ITEM && s.state() != ObjectState.STACKED) {
                    return new SpawnerResult(Status.INVALID_STATE, s);
                }
                return placeLocked(c, s, pos, player, playerName, now);
            });
        } catch (SQLIntegrityConstraintViolationException e) {
            return new SpawnerResult(Status.LOCATION_TAKEN, null);
        } catch (SQLException e) {
            return error("place spawner " + id, e, r -> new SpawnerResult(r, null));
        }
    }

    /**
     * Pose un spawner vide depuis un objet empilable : une ligne STACKED de ce type est consommée.
     * S'il n'en reste aucune, l'objet ne correspond à aucun spawner réel (objet dupliqué) : INVALID_STATE.
     */
    public SpawnerResult placeStacked(SpawnerKind kind, BlockPos pos, UUID player, String playerName) {
        long now = clock.getAsLong();
        try {
            return tx(c -> {
                List<SpawnerData> pool = lockStacked(c, kind, 1, List.of());
                if (pool.isEmpty()) {
                    return new SpawnerResult(Status.INVALID_STATE, null);
                }
                return placeLocked(c, pool.get(0), pos, player, playerName, now);
            });
        } catch (SQLIntegrityConstraintViolationException e) {
            return new SpawnerResult(Status.LOCATION_TAKEN, null);
        } catch (SQLException e) {
            return error("place stacked spawner " + kind, e, r -> new SpawnerResult(r, null));
        }
    }

    /** Pose d'un spawner déjà verrouillé (ITEM ou STACKED). */
    private SpawnerResult placeLocked(Connection c, SpawnerData s, BlockPos pos, UUID player, String playerName, long now)
            throws SQLException {
        UUID id = s.id();
        if (positionTaken(c, pos)) {
            return new SpawnerResult(Status.LOCATION_TAKEN, s);
        }
        CollectorData collector = lockCollectorInChunk(c, pos);
        boolean link = collector != null && canLink(collector, player);
        BigDecimal stored = s.stored();
        if (link) {
            updateCollectorStored(c, collector.id(), Production.capped(collector.stored(), stored, max()));
            event(c, COLLECTOR, collector.id(), "LINKED", playerName, collector.pos(), stored, "spawner " + id);
            stored = zero();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE sr_spawners SET state = 'PLACED', world = ?, x = ?, y = ?, z = ?, chunk_x = ?, chunk_z = ?,"
                        + " owner_uuid = ?, owner_name = ?, stored = ?, last_update = ?, collector_id = ?"
                        + " WHERE id = ? AND state = ?")) {
            setPosWithChunk(ps, 1, pos);
            ps.setString(7, player.toString());
            ps.setString(8, name(playerName));
            ps.setBigDecimal(9, stored);
            ps.setLong(10, now);
            setUuid(ps, 11, link ? collector.id() : null);
            ps.setString(12, id.toString());
            ps.setString(13, s.state().name());
            if (ps.executeUpdate() != 1) {
                throw new SQLException("Spawner " + id + " changed state during placement");
            }
        }
        event(c, SPAWNER, id, "PLACED", playerName, pos, stored, link ? "linked to collector " + collector.id() : null);
        return new SpawnerResult(Status.SUCCESS, lockSpawner(c, id));
    }

    /**
     * Casse un spawner posé : la production est réglée, puis il redevient un objet qui conserve son argent.
     *
     * @param expectedPos position du bloc cassé ; refusé (MISMATCH) si la base indique une autre position (copie de bloc)
     */
    public SpawnerResult breakSpawner(UUID id, BlockPos expectedPos, String actor) {
        return guard(() -> withCollectorLock(id, (c, s, collector) -> {
            if (!s.placed()) {
                return new SpawnerResult(Status.INVALID_STATE, s);
            }
            if (expectedPos != null && !expectedPos.equals(s.pos())) {
                return new SpawnerResult(Status.MISMATCH, s);
            }
            long now = clock.getAsLong();
            BigDecimal produced = produced(s, now);
            BigDecimal stored = s.stored();
            if (collector != null && collector.placed()) {
                updateCollectorStored(c, collector.id(), Production.capped(collector.stored(), produced, max()));
            } else {
                stored = Production.capped(stored, produced, max());
            }
            // Vide : il rejoint les spawners empilables. Avec de l'argent : il reste un objet unique qui le conserve.
            ObjectState after = isEmpty(stored) ? ObjectState.STACKED : ObjectState.ITEM;
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE sr_spawners SET state = ?, world = NULL, x = NULL, y = NULL, z = NULL, chunk_x = NULL,"
                            + " chunk_z = NULL, stored = ?, last_update = ?, collector_id = NULL"
                            + (after == ObjectState.STACKED ? ", owner_uuid = NULL, owner_name = NULL" : "") + " WHERE id = ?")) {
                ps.setString(1, after.name());
                ps.setBigDecimal(2, stored);
                ps.setLong(3, now);
                ps.setString(4, id.toString());
                ps.executeUpdate();
            }
            event(c, SPAWNER, id, "BROKEN", actor, s.pos(), stored,
                    collector != null ? "production " + produced.toPlainString() + " sent to collector " + collector.id() : null);
            return new SpawnerResult(Status.SUCCESS, lockSpawner(c, id));
        }), r -> new SpawnerResult(r, null));
    }

    /**
     * Récupère l'argent d'un spawner posé et non relié, et le crédite au joueur (SR-Economy), dans une seule transaction.
     *
     * @param expectedOwner si non null, refusé si le propriétaire a changé entre-temps
     */
    public ClaimResult claimSpawner(UUID id, UUID player, String playerName, UUID expectedOwner) {
        List<Runnable> afterCommit = new ArrayList<>();
        ClaimResult result = guard(() -> tx(c -> {
            SpawnerData s = lockSpawner(c, id);
            if (s == null) {
                return claim(Status.NOT_FOUND);
            }
            if (!s.placed()) {
                return claim(Status.INVALID_STATE);
            }
            if (s.linked()) {
                return claim(Status.LINKED);
            }
            if (expectedOwner != null && !expectedOwner.equals(s.owner())) {
                return claim(Status.NOT_OWNER);
            }
            long now = clock.getAsLong();
            BigDecimal stored = Production.capped(s.stored(), produced(s, now), max());
            BigDecimal amount = Production.claimable(stored);
            if (amount.signum() <= 0) {
                return new ClaimResult(Status.NOTHING_TO_CLAIM, zero(), stored);
            }
            EconomyService.PendingDeposit deposit = economy.depositUpTo(c, player, amount,
                    TransactionType.SPAWNER_CLAIM, playerName, "spawner " + id);
            if (!deposit.result().success()) {
                return new ClaimResult(map(deposit.result().status()), zero(), stored);
            }
            BigDecimal remaining = stored.subtract(deposit.deposited());
            updateSpawnerStored(c, id, remaining, now);
            event(c, SPAWNER, id, "CLAIMED", playerName, s.pos(), deposit.deposited(), null);
            afterCommit.add(deposit.afterCommit());
            return new ClaimResult(Status.SUCCESS, deposit.deposited(), remaining);
        }), r -> claim(r));
        if (result.success()) {
            afterCommit.forEach(Runnable::run);
        }
        return result;
    }

    /** Un spawner à fusionner : soit un objet unique (identifiant), soit un objet empilable (type, rareté, niveau). */
    public record MergeInput(UUID id, SpawnerKind kind) {
        public static MergeInput unique(UUID id) {
            return new MergeInput(Objects.requireNonNull(id), null);
        }

        public static MergeInput stacked(SpawnerKind kind) {
            return new MergeInput(null, Objects.requireNonNull(kind));
        }
    }

    /** Fusion de deux spawners uniques (objets avec identifiant). */
    public MergeResult merge(UUID first, UUID second, UUID player, String playerName) {
        return merge(List.of(MergeInput.unique(first), MergeInput.unique(second)), player, playerName);
    }

    /**
     * Fusionne exactement deux spawners de même type, même rareté et même niveau en un spawner du niveau suivant,
     * sans niveau maximum. Les deux spawners sont consommés définitivement (MERGED) et l'argent est additionné.
     * Le résultat est empilable (STACKED) s'il ne contient pas d'argent, sinon c'est un objet unique (ITEM).
     *
     * <p>Un objet empilable consomme une ligne STACKED de ce type : s'il n'y en a pas assez, l'objet est une copie
     * (INVALID_STATE) et rien n'est consommé. {@code returnable} liste les spawners encore valides à rendre.
     */
    public MergeResult merge(List<MergeInput> inputs, UUID player, String playerName) {
        if (inputs.size() != 2) {
            return new MergeResult(Status.MISMATCH, null, List.of());
        }
        List<UUID> ids = inputs.stream().map(MergeInput::id).filter(Objects::nonNull)
                .sorted(java.util.Comparator.comparing(UUID::toString)).toList();
        if (ids.size() == 2 && ids.get(0).equals(ids.get(1))) {
            return new MergeResult(Status.MISMATCH, null, List.of());
        }
        long now = clock.getAsLong();
        return guard(() -> tx(c -> {
            List<SpawnerData> valid = new ArrayList<>();
            boolean missing = false;
            for (UUID id : ids) { // verrous dans l'ordre des identifiants
                SpawnerData s = lockSpawner(c, id);
                if (s != null && (s.state() == ObjectState.ITEM || s.state() == ObjectState.STACKED)) {
                    valid.add(s);
                } else {
                    missing = true;
                }
            }
            java.util.Map<SpawnerKind, Integer> needed = new java.util.LinkedHashMap<>();
            inputs.stream().filter(i -> i.kind() != null).forEach(i -> needed.merge(i.kind(), 1, Integer::sum));
            for (var entry : needed.entrySet()) {
                List<SpawnerData> pool = lockStacked(c, entry.getKey(), entry.getValue(), ids);
                valid.addAll(pool);
                missing |= pool.size() < entry.getValue();
            }
            if (missing) {
                return new MergeResult(Status.INVALID_STATE, null, valid);
            }
            SpawnerData a = valid.get(0);
            SpawnerData b = valid.get(1);
            if (!a.mobType().equals(b.mobType()) || a.rarity() != b.rarity() || a.level() != b.level()) {
                return new MergeResult(Status.MISMATCH, null, valid);
            }
            if (a.level() == Integer.MAX_VALUE) {
                return new MergeResult(Status.MAX_LEVEL, null, valid); // limite du type entier, inatteignable en jeu
            }
            UUID id = UUID.randomUUID();
            BigDecimal stored = Production.capped(a.stored(), b.stored(), max());
            try (PreparedStatement ps = c.prepareStatement("UPDATE sr_spawners SET state = 'MERGED', merged_into = ?"
                    + " WHERE id IN (?, ?) AND state IN ('ITEM', 'STACKED')")) {
                ps.setString(1, id.toString());
                ps.setString(2, a.id().toString());
                ps.setString(3, b.id().toString());
                if (ps.executeUpdate() != 2) {
                    throw new SQLException("Merge lost a race on " + a.id() + " / " + b.id());
                }
            }
            ObjectState state = isEmpty(stored) ? ObjectState.STACKED : ObjectState.ITEM;
            insertSpawner(c, id, a.mobType(), a.rarity(), a.level() + 1, player, playerName, stored, now, state);
            String details = "merged " + a.id() + " + " + b.id();
            event(c, SPAWNER, a.id(), "MERGED", playerName, null, a.stored(), "into " + id);
            event(c, SPAWNER, b.id(), "MERGED", playerName, null, b.stored(), "into " + id);
            event(c, SPAWNER, id, "CREATED", playerName, null, stored, details + " L" + (a.level() + 1));
            return new MergeResult(Status.SUCCESS, lockSpawner(c, id), List.of());
        }), r -> new MergeResult(r, null, List.of()));
    }

    /**
     * Compatibilité avec les anciens objets (un identifiant par objet, avant l'empilement) : un spawner ITEM sans
     * argent passe à l'état STACKED pour être remplacé par un objet empilable. Ceux qui contiennent de l'argent,
     * ou qui ne sont pas à l'état ITEM (copies), ne changent pas. Renvoie l'état final de chaque identifiant trouvé.
     */
    public java.util.Map<UUID, SpawnerData> stackLegacy(List<UUID> ids, String actor) {
        if (ids.isEmpty()) {
            return java.util.Map.of();
        }
        return guard(() -> tx(c -> {
            java.util.Map<UUID, SpawnerData> result = new java.util.HashMap<>();
            for (UUID id : ids.stream().distinct().sorted(java.util.Comparator.comparing(UUID::toString)).toList()) {
                SpawnerData s = lockSpawner(c, id);
                if (s == null) {
                    continue;
                }
                if (s.state() == ObjectState.ITEM && isEmpty(s.stored())) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "UPDATE sr_spawners SET state = 'STACKED', owner_uuid = NULL, owner_name = NULL WHERE id = ? AND state = 'ITEM'")) {
                        ps.setString(1, id.toString());
                        ps.executeUpdate();
                    }
                    event(c, SPAWNER, id, "STACKED", actor, null, s.stored(), "old item converted to a stackable item");
                    s = lockSpawner(c, id);
                }
                result.put(id, s);
            }
            return result;
        }), r -> {
            throw new IllegalStateException("Could not convert old spawner items: " + r);
        });
    }

    /** Nombre de spawners vides (empilables) de ce type en circulation. */
    public int countStacked(SpawnerKind kind) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM sr_spawners"
                    + " WHERE state = 'STACKED' AND mob_type = ? AND rarity = ? AND level = ?")) {
                ps.setString(1, kind.mobType());
                ps.setString(2, kind.rarity().name());
                ps.setInt(3, kind.level());
                try (ResultSet rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getInt(1);
                }
            }
        });
    }

    /** Un spawner est « vide » (empilable) s'il ne contient pas au moins un centime récupérable. */
    public static boolean isEmpty(BigDecimal stored) {
        return Production.claimable(stored).signum() == 0;
    }

    public Optional<SpawnerView> viewSpawner(UUID id) throws SQLException {
        return database.withConnection(c -> Optional.ofNullable(selectSpawner(c, id, false)).map(s -> {
            BigDecimal perMinute = settings.get().perMinute(s.mobType(), s.rarity(), s.level());
            BigDecimal live = s.placed() && !s.linked()
                    ? Production.capped(s.stored(), produced(s, clock.getAsLong()), max())
                    : s.stored();
            return new SpawnerView(s, live, perMinute);
        }));
    }

    public Optional<SpawnerData> findSpawnerAt(BlockPos pos) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT " + SPAWNER_COLUMNS + " FROM sr_spawners WHERE world = ? AND x = ? AND y = ? AND z = ?")) {
                setPos(ps, 1, pos);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(spawner(rs)) : Optional.empty();
                }
            }
        });
    }

    public List<SpawnerData> spawnersOf(UUID owner, int limit, int offset) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + SPAWNER_COLUMNS
                    + " FROM sr_spawners WHERE owner_uuid = ? AND state NOT IN ('MERGED', 'STACKED') ORDER BY created_at, id LIMIT ? OFFSET ?")) {
                ps.setString(1, owner.toString());
                ps.setInt(2, limit);
                ps.setInt(3, offset);
                List<SpawnerData> list = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(spawner(rs));
                    }
                }
                return list;
            }
        });
    }

    // ================================================================== collecteurs

    public CollectorResult createCollector(UUID owner, String ownerName, String actor, String reason) {
        UUID id = UUID.randomUUID();
        return guard(() -> tx(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "INSERT INTO sr_collectors (id, owner_uuid, owner_name, state, stored) VALUES (?, ?, ?, 'ITEM', 0)")) {
                ps.setString(1, id.toString());
                setUuid(ps, 2, owner);
                ps.setString(3, ownerName == null ? null : name(ownerName));
                ps.executeUpdate();
            }
            event(c, COLLECTOR, id, "CREATED", actor, null, null, reason);
            return new CollectorResult(Status.SUCCESS, lockCollector(c, id), 0);
        }), r -> new CollectorResult(r, null, 0));
    }

    /** Pose un collecteur (un seul par chunk) et y relie les spawners compatibles du chunk. */
    public CollectorResult placeCollector(UUID id, BlockPos pos, UUID player, String playerName) {
        long now = clock.getAsLong();
        try {
            return tx(c -> {
                CollectorData col = lockCollector(c, id);
                if (col == null) {
                    return new CollectorResult(Status.NOT_FOUND, null, 0);
                }
                if (col.state() != ObjectState.ITEM) {
                    return new CollectorResult(Status.INVALID_STATE, col, 0);
                }
                if (lockCollectorInChunk(c, pos) != null) {
                    return new CollectorResult(Status.CHUNK_TAKEN, col, 0);
                }
                if (positionTaken(c, pos)) {
                    return new CollectorResult(Status.LOCATION_TAKEN, col, 0);
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE sr_collectors SET state = 'PLACED', world = ?, x = ?, y = ?, z = ?, chunk_x = ?, chunk_z = ?,"
                                + " owner_uuid = ?, owner_name = ? WHERE id = ? AND state = 'ITEM'")) {
                    setPosWithChunk(ps, 1, pos);
                    ps.setString(7, player.toString());
                    ps.setString(8, name(playerName));
                    ps.setString(9, id.toString());
                    ps.executeUpdate();
                }
                event(c, COLLECTOR, id, "PLACED", playerName, pos, col.stored(), null);

                String ownerFilter = settings.get().linkMode() == SpawnersSettings.LinkMode.SAME_OWNER ? " AND owner_uuid = ?" : "";
                List<SpawnerData> toLink = new ArrayList<>();
                try (PreparedStatement ps = c.prepareStatement("SELECT " + SPAWNER_COLUMNS + " FROM sr_spawners"
                        + " WHERE world = ? AND chunk_x = ? AND chunk_z = ? AND state = 'PLACED' AND collector_id IS NULL"
                        + ownerFilter + " ORDER BY id FOR UPDATE")) {
                    ps.setString(1, pos.world());
                    ps.setInt(2, pos.chunkX());
                    ps.setInt(3, pos.chunkZ());
                    if (!ownerFilter.isEmpty()) {
                        ps.setString(4, player.toString());
                    }
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            toLink.add(spawner(rs));
                        }
                    }
                }
                BigDecimal total = zero();
                for (SpawnerData s : toLink) {
                    BigDecimal amount = Production.capped(s.stored(), produced(s, now), max());
                    total = total.add(amount);
                    try (PreparedStatement ps = c.prepareStatement(
                            "UPDATE sr_spawners SET stored = 0, last_update = ?, collector_id = ? WHERE id = ?")) {
                        ps.setLong(1, now);
                        ps.setString(2, id.toString());
                        ps.setString(3, s.id().toString());
                        ps.executeUpdate();
                    }
                    event(c, SPAWNER, s.id(), "LINKED", playerName, s.pos(), amount, "to collector " + id);
                }
                updateCollectorStored(c, id, Production.capped(col.stored(), total, max()));
                return new CollectorResult(Status.SUCCESS, lockCollector(c, id), toLink.size());
            });
        } catch (SQLIntegrityConstraintViolationException e) {
            return new CollectorResult(Status.CHUNK_TAKEN, null, 0);
        } catch (SQLException e) {
            return error("place collector " + id, e, r -> new CollectorResult(r, null, 0));
        }
    }

    /** Casse un collecteur : la production des spawners reliés est réglée, puis ils sont déliés. Il garde son argent. */
    public CollectorResult breakCollector(UUID id, BlockPos expectedPos, String actor) {
        return guard(() -> tx(c -> {
            CollectorData col = lockCollector(c, id);
            if (col == null) {
                return new CollectorResult(Status.NOT_FOUND, null, 0);
            }
            if (!col.placed()) {
                return new CollectorResult(Status.INVALID_STATE, col, 0);
            }
            if (expectedPos != null && !expectedPos.equals(col.pos())) {
                return new CollectorResult(Status.MISMATCH, col, 0);
            }
            long now = clock.getAsLong();
            List<SpawnerData> linked = lockLinked(c, id);
            BigDecimal total = settleLinked(c, linked, now, true);
            BigDecimal stored = Production.capped(col.stored(), total, max());
            try (PreparedStatement ps = c.prepareStatement(
                    "UPDATE sr_collectors SET state = 'ITEM', world = NULL, x = NULL, y = NULL, z = NULL, chunk_x = NULL,"
                            + " chunk_z = NULL, stored = ? WHERE id = ?")) {
                ps.setBigDecimal(1, stored);
                ps.setString(2, id.toString());
                ps.executeUpdate();
            }
            event(c, COLLECTOR, id, "BROKEN", actor, col.pos(), stored, linked.size() + " spawner(s) unlinked");
            return new CollectorResult(Status.SUCCESS, lockCollector(c, id), linked.size());
        }), r -> new CollectorResult(r, null, 0));
    }

    /** Récupère l'argent d'un collecteur posé (production des spawners reliés comprise) et le crédite au joueur. */
    public ClaimResult claimCollector(UUID id, UUID player, String playerName, UUID expectedOwner) {
        List<Runnable> afterCommit = new ArrayList<>();
        ClaimResult result = guard(() -> tx(c -> {
            CollectorData col = lockCollector(c, id);
            if (col == null) {
                return claim(Status.NOT_FOUND);
            }
            if (!col.placed()) {
                return claim(Status.INVALID_STATE);
            }
            if (expectedOwner != null && !expectedOwner.equals(col.owner())) {
                return claim(Status.NOT_OWNER);
            }
            long now = clock.getAsLong();
            BigDecimal stored = Production.capped(col.stored(), settleLinked(c, lockLinked(c, id), now, false), max());
            updateCollectorStored(c, id, stored);
            BigDecimal amount = Production.claimable(stored);
            if (amount.signum() <= 0) {
                return new ClaimResult(Status.NOTHING_TO_CLAIM, zero(), stored);
            }
            EconomyService.PendingDeposit deposit = economy.depositUpTo(c, player, amount,
                    TransactionType.COLLECTOR_CLAIM, playerName, "collector " + id);
            if (!deposit.result().success()) {
                return new ClaimResult(map(deposit.result().status()), zero(), stored);
            }
            BigDecimal remaining = stored.subtract(deposit.deposited());
            updateCollectorStored(c, id, remaining);
            event(c, COLLECTOR, id, "CLAIMED", playerName, col.pos(), deposit.deposited(), null);
            afterCommit.add(deposit.afterCommit());
            return new ClaimResult(Status.SUCCESS, deposit.deposited(), remaining);
        }), r -> claim(r));
        if (result.success()) {
            afterCommit.forEach(Runnable::run);
        }
        return result;
    }

    public Optional<CollectorView> viewCollector(UUID id) throws SQLException {
        return database.withConnection(c -> {
            CollectorData col = selectCollector(c, id, false);
            if (col == null) {
                return Optional.empty();
            }
            long now = clock.getAsLong();
            BigDecimal live = col.stored();
            BigDecimal perMinute = zero();
            int count = 0;
            if (col.placed()) {
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT " + SPAWNER_COLUMNS + " FROM sr_spawners WHERE collector_id = ? AND state = 'PLACED'")) {
                    ps.setString(1, id.toString());
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            SpawnerData s = spawner(rs);
                            live = live.add(produced(s, now));
                            perMinute = perMinute.add(settings.get().perMinute(s.mobType(), s.rarity(), s.level()));
                            count++;
                        }
                    }
                }
            }
            return Optional.of(new CollectorView(col, live.min(max()), count, perMinute));
        });
    }

    public Optional<CollectorData> findCollectorAt(BlockPos pos) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT " + COLLECTOR_COLUMNS + " FROM sr_collectors WHERE world = ? AND x = ? AND y = ? AND z = ?")) {
                setPos(ps, 1, pos);
                try (ResultSet rs = ps.executeQuery()) {
                    return rs.next() ? Optional.of(collector(rs)) : Optional.empty();
                }
            }
        });
    }

    public List<CollectorData> collectorsOf(UUID owner, int limit, int offset) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT " + COLLECTOR_COLUMNS
                    + " FROM sr_collectors WHERE owner_uuid = ? ORDER BY created_at, id LIMIT ? OFFSET ?")) {
                ps.setString(1, owner.toString());
                ps.setInt(2, limit);
                ps.setInt(3, offset);
                List<CollectorData> list = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(collector(rs));
                    }
                }
                return list;
            }
        });
    }

    // ================================================================== maintenance et traçabilité

    /**
     * Règle la production de tous les spawners posés avec les réglages actuels.
     * Appelé avant un rechargement de config.yml pour que les nouveaux taux ne s'appliquent pas au passé.
     *
     * @return nombre de spawners réglés
     */
    public int settleAll() throws SQLException {
        int count = 0;
        List<UUID> collectors = database.withConnection(c -> ids(c, "SELECT id FROM sr_collectors WHERE state = 'PLACED'"));
        for (UUID id : collectors) {
            count += tx(c -> {
                CollectorData col = lockCollector(c, id);
                if (col == null || !col.placed()) {
                    return 0;
                }
                List<SpawnerData> linked = lockLinked(c, id);
                updateCollectorStored(c, id, Production.capped(col.stored(),
                        settleLinked(c, linked, clock.getAsLong(), false), max()));
                return linked.size();
            });
        }
        List<UUID> loose = database.withConnection(c ->
                ids(c, "SELECT id FROM sr_spawners WHERE state = 'PLACED' AND collector_id IS NULL"));
        for (int i = 0; i < loose.size(); i += 200) {
            List<UUID> batch = loose.subList(i, Math.min(loose.size(), i + 200));
            count += tx(c -> {
                int n = 0;
                long now = clock.getAsLong();
                for (UUID id : batch) {
                    SpawnerData s = lockSpawner(c, id);
                    if (s != null && s.placed() && !s.linked()) {
                        updateSpawnerStored(c, id, Production.capped(s.stored(), produced(s, now), max()), now);
                        n++;
                    }
                }
                return n;
            });
        }
        return count;
    }

    /** Ajoute une ligne au journal (refus d'un objet dupliqué, incohérence…). */
    public void logEvent(String objectType, UUID objectId, String action, String actor, BlockPos pos, String details) {
        try {
            database.withConnection(c -> {
                event(c, objectType, objectId, action, actor, pos, null, details);
                return null;
            });
        } catch (SQLException e) {
            logger.log(Level.WARNING, "Could not log " + action + " for " + objectId, e);
        }
    }

    public List<Event> history(UUID objectId, int limit, int offset) throws SQLException {
        return database.withConnection(c -> {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT id, object_type, object_id, action, actor, world, x, y, z, amount, details, created_at"
                            + " FROM sr_spawner_events WHERE object_id = ? ORDER BY id DESC LIMIT ? OFFSET ?")) {
                ps.setString(1, objectId.toString());
                ps.setInt(2, limit);
                ps.setInt(3, offset);
                List<Event> list = new ArrayList<>();
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        list.add(new Event(rs.getLong(1), rs.getString(2), UUID.fromString(rs.getString(3)), rs.getString(4),
                                rs.getString(5), pos(rs, 6), rs.getBigDecimal(10), rs.getString(11),
                                rs.getTimestamp(12).toInstant()));
                    }
                }
                return list;
            }
        });
    }

    // ================================================================== internes

    @FunctionalInterface
    private interface LockedSpawnerWork<T> {
        T apply(Connection c, SpawnerData spawner, CollectorData collector) throws SQLException;
    }

    /** Verrouille le collecteur éventuel puis le spawner (ordre global), en recommençant si le lien a changé entre-temps. */
    private <T> T withCollectorLock(UUID spawnerId, LockedSpawnerWork<T> work) throws SQLException {
        for (int attempt = 0; attempt < 5; attempt++) {
            SpawnerData peek = database.withConnection(c -> selectSpawner(c, spawnerId, false));
            if (peek == null) {
                throw new MissingException();
            }
            UUID expected = peek.collectorId();
            Object result = tx(c -> {
                CollectorData collector = expected == null ? null : lockCollector(c, expected);
                SpawnerData s = lockSpawner(c, spawnerId);
                if (s == null) {
                    throw new MissingException();
                }
                if (!Objects.equals(s.collectorId(), expected)) {
                    return Retry.INSTANCE;
                }
                return work.apply(c, s, collector);
            });
            if (result != Retry.INSTANCE) {
                @SuppressWarnings("unchecked")
                T typed = (T) result;
                return typed;
            }
        }
        throw new SQLException("Could not lock spawner " + spawnerId + " (link kept changing)");
    }

    private enum Retry { INSTANCE }

    /** Identifiant inconnu : converti en NOT_FOUND par {@link #guard}. */
    private static final class MissingException extends SQLException {
    }

    @FunctionalInterface
    private interface SqlSupplier<T> {
        T get() throws SQLException;
    }

    /** Exécute et convertit les erreurs en statut, sans jamais laisser remonter d'exception. */
    private <T> T guard(SqlSupplier<T> work, java.util.function.Function<Status, T> onStatus) {
        try {
            return work.get();
        } catch (MissingException e) {
            return onStatus.apply(Status.NOT_FOUND);
        } catch (SQLException e) {
            return error("operation", e, onStatus);
        }
    }

    private <T> T error(String what, SQLException e, java.util.function.Function<Status, T> onStatus) {
        logger.log(Level.SEVERE, "Spawner " + what + " failed and was rolled back: " + e.getMessage(), e);
        return onStatus.apply(Status.ERROR);
    }

    /** Transaction avec nouvelle tentative en cas d'interblocage détecté par MariaDB. */
    private <T> T tx(SqlFunction<T> work) throws SQLException {
        for (int attempt = 1; ; attempt++) {
            try {
                return database.inTransaction(work);
            } catch (SQLTransactionRollbackException e) {
                if (attempt >= 3) {
                    throw e;
                }
            } catch (SQLException e) {
                if (e.getErrorCode() != 1213 || attempt >= 3) {
                    throw e;
                }
            }
        }
    }

    private BigDecimal produced(SpawnerData s, long now) {
        return Production.produced(settings.get().perMinute(s.mobType(), s.rarity(), s.level()), s.lastUpdate(), now);
    }

    /** Règle la production des spawners reliés (vers leur collecteur) ; les délie si demandé. */
    private BigDecimal settleLinked(Connection c, List<SpawnerData> linked, long now, boolean unlink) throws SQLException {
        BigDecimal total = zero();
        for (SpawnerData s : linked) {
            total = total.add(produced(s, now)).add(s.stored());
            try (PreparedStatement ps = c.prepareStatement("UPDATE sr_spawners SET stored = 0, last_update = ?"
                    + (unlink ? ", collector_id = NULL" : "") + " WHERE id = ?")) {
                ps.setLong(1, now);
                ps.setString(2, s.id().toString());
                ps.executeUpdate();
            }
        }
        return total;
    }

    private boolean canLink(CollectorData collector, UUID player) {
        return settings.get().linkMode() == SpawnersSettings.LinkMode.ANY || player.equals(collector.owner());
    }

    private BigDecimal max() {
        return settings.get().maxStored();
    }

    private static BigDecimal zero() {
        return BigDecimal.ZERO.setScale(Production.SCALE);
    }

    private static ClaimResult claim(Status status) {
        return new ClaimResult(status, zero(), zero());
    }

    private static Status map(fr.helix.spawnerrush.economy.model.Result.Status status) {
        return switch (status) {
            case BALANCE_LIMIT -> Status.BALANCE_LIMIT;
            case NO_ACCOUNT -> Status.NO_ACCOUNT;
            default -> Status.ERROR;
        };
    }

    private static String name(String name) {
        return name == null ? null : name.substring(0, Math.min(16, name.length()));
    }

    private void insertSpawner(Connection c, UUID id, String mobType, Rarity rarity, int level, UUID owner,
                               String ownerName, BigDecimal stored, long now, ObjectState state) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO sr_spawners"
                + " (id, mob_type, rarity, level, owner_uuid, owner_name, state, stored, last_update) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, id.toString());
            ps.setString(2, mobType);
            ps.setString(3, rarity.name());
            ps.setInt(4, level);
            // Un spawner vide (STACKED) n'appartient à personne tant qu'il n'est pas posé.
            boolean stacked = state == ObjectState.STACKED;
            setUuid(ps, 5, stacked ? null : owner);
            ps.setString(6, stacked ? null : name(ownerName));
            ps.setString(7, state.name());
            ps.setBigDecimal(8, stored);
            ps.setLong(9, now);
            ps.executeUpdate();
        }
    }

    /**
     * Verrouille jusqu'à {@code count} spawners vides de ce type. SKIP LOCKED : deux poses ou fusions simultanées
     * prennent des lignes différentes au lieu de s'attendre.
     */
    private List<SpawnerData> lockStacked(Connection c, SpawnerKind kind, int count, List<UUID> exclude) throws SQLException {
        String notIn = exclude.isEmpty() ? "" : " AND id NOT IN (" + String.join(", ", java.util.Collections.nCopies(exclude.size(), "?")) + ")";
        try (PreparedStatement ps = c.prepareStatement("SELECT " + SPAWNER_COLUMNS + " FROM sr_spawners"
                + " WHERE state = 'STACKED' AND mob_type = ? AND rarity = ? AND level = ?" + notIn
                + " ORDER BY id LIMIT ? FOR UPDATE SKIP LOCKED")) {
            int i = 1;
            ps.setString(i++, kind.mobType());
            ps.setString(i++, kind.rarity().name());
            ps.setInt(i++, kind.level());
            for (UUID id : exclude) {
                ps.setString(i++, id.toString());
            }
            ps.setInt(i, count);
            List<SpawnerData> list = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(spawner(rs));
                }
            }
            return list;
        }
    }

    private SpawnerData lockSpawner(Connection c, UUID id) throws SQLException {
        return selectSpawner(c, id, true);
    }

    private SpawnerData selectSpawner(Connection c, UUID id, boolean lock) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT " + SPAWNER_COLUMNS + " FROM sr_spawners WHERE id = ?" + (lock ? " FOR UPDATE" : ""))) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? spawner(rs) : null;
            }
        }
    }

    private CollectorData lockCollector(Connection c, UUID id) throws SQLException {
        return selectCollector(c, id, true);
    }

    private CollectorData selectCollector(Connection c, UUID id, boolean lock) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT " + COLLECTOR_COLUMNS + " FROM sr_collectors WHERE id = ?" + (lock ? " FOR UPDATE" : ""))) {
            ps.setString(1, id.toString());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? collector(rs) : null;
            }
        }
    }

    private CollectorData lockCollectorInChunk(Connection c, BlockPos pos) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + COLLECTOR_COLUMNS
                + " FROM sr_collectors WHERE world = ? AND chunk_x = ? AND chunk_z = ? AND state = 'PLACED' FOR UPDATE")) {
            ps.setString(1, pos.world());
            ps.setInt(2, pos.chunkX());
            ps.setInt(3, pos.chunkZ());
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? collector(rs) : null;
            }
        }
    }

    private List<SpawnerData> lockLinked(Connection c, UUID collectorId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT " + SPAWNER_COLUMNS
                + " FROM sr_spawners WHERE collector_id = ? AND state = 'PLACED' ORDER BY id FOR UPDATE")) {
            ps.setString(1, collectorId.toString());
            List<SpawnerData> list = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(spawner(rs));
                }
            }
            return list;
        }
    }

    private boolean positionTaken(Connection c, BlockPos pos) throws SQLException {
        for (String table : new String[] {"sr_spawners", "sr_collectors"}) {
            try (PreparedStatement ps = c.prepareStatement(
                    "SELECT 1 FROM " + table + " WHERE world = ? AND x = ? AND y = ? AND z = ? LIMIT 1")) {
                setPos(ps, 1, pos);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void updateSpawnerStored(Connection c, UUID id, BigDecimal stored, long now) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE sr_spawners SET stored = ?, last_update = ? WHERE id = ?")) {
            ps.setBigDecimal(1, stored);
            ps.setLong(2, now);
            ps.setString(3, id.toString());
            ps.executeUpdate();
        }
    }

    private static void updateCollectorStored(Connection c, UUID id, BigDecimal stored) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE sr_collectors SET stored = ? WHERE id = ?")) {
            ps.setBigDecimal(1, stored);
            ps.setString(2, id.toString());
            ps.executeUpdate();
        }
    }

    private static void event(Connection c, String type, UUID id, String action, String actor, BlockPos pos,
                              BigDecimal amount, String details) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO sr_spawner_events"
                + " (object_type, object_id, action, actor, world, x, y, z, amount, details) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
            ps.setString(1, type);
            ps.setString(2, id.toString());
            ps.setString(3, action);
            ps.setString(4, actor == null ? "SYSTEM" : actor.substring(0, Math.min(64, actor.length())));
            if (pos == null) {
                ps.setNull(5, Types.VARCHAR);
                ps.setNull(6, Types.INTEGER);
                ps.setNull(7, Types.INTEGER);
                ps.setNull(8, Types.INTEGER);
            } else {
                ps.setString(5, pos.world());
                ps.setInt(6, pos.x());
                ps.setInt(7, pos.y());
                ps.setInt(8, pos.z());
            }
            ps.setBigDecimal(9, amount);
            ps.setString(10, details == null ? null : details.substring(0, Math.min(255, details.length())));
            ps.executeUpdate();
        }
    }

    private static List<UUID> ids(Connection c, String sql) throws SQLException {
        List<UUID> list = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                list.add(UUID.fromString(rs.getString(1)));
            }
        }
        return list;
    }

    /** world, x, y, z à partir de l'index donné. */
    private static void setPos(PreparedStatement ps, int index, BlockPos pos) throws SQLException {
        ps.setString(index, pos.world());
        ps.setInt(index + 1, pos.x());
        ps.setInt(index + 2, pos.y());
        ps.setInt(index + 3, pos.z());
    }

    /** world, x, y, z, chunk_x, chunk_z à partir de l'index donné. */
    private static void setPosWithChunk(PreparedStatement ps, int index, BlockPos pos) throws SQLException {
        setPos(ps, index, pos);
        ps.setInt(index + 4, pos.chunkX());
        ps.setInt(index + 5, pos.chunkZ());
    }

    private static void setUuid(PreparedStatement ps, int index, UUID uuid) throws SQLException {
        if (uuid == null) {
            ps.setNull(index, Types.CHAR);
        } else {
            ps.setString(index, uuid.toString());
        }
    }

    private static BlockPos pos(ResultSet rs, int index) throws SQLException {
        String world = rs.getString(index);
        return world == null ? null : new BlockPos(world, rs.getInt(index + 1), rs.getInt(index + 2), rs.getInt(index + 3));
    }

    private static UUID uuid(String value) {
        return value == null ? null : UUID.fromString(value);
    }

    private static SpawnerData spawner(ResultSet rs) throws SQLException {
        return new SpawnerData(UUID.fromString(rs.getString(1)), rs.getString(2), Rarity.valueOf(rs.getString(3)), rs.getInt(4),
                uuid(rs.getString(5)), rs.getString(6), ObjectState.valueOf(rs.getString(7)), pos(rs, 8),
                rs.getBigDecimal(12), rs.getLong(13), uuid(rs.getString(14)));
    }

    private static CollectorData collector(ResultSet rs) throws SQLException {
        return new CollectorData(UUID.fromString(rs.getString(1)), uuid(rs.getString(2)), rs.getString(3),
                ObjectState.valueOf(rs.getString(4)), pos(rs, 5), rs.getBigDecimal(9));
    }
}
