package fr.helix.spawnerrush.spawners;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import fr.helix.spawnerrush.spawners.FusionPlan.Cell;
import fr.helix.spawnerrush.spawners.FusionPlan.Take;
import fr.helix.spawnerrush.spawners.model.Rarity;
import fr.helix.spawnerrush.spawners.model.SpawnerKind;
import fr.helix.spawnerrush.spawners.storage.SpawnerService.MergeInput;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Règles de la grille de fusion (régression : fusion depuis des piles, consommation exacte de deux spawners). */
class FusionPlanTest {

    private static final SpawnerKind Z1 = new SpawnerKind("ZOMBIE", Rarity.COMMON, 1);
    private static final SpawnerKind Z2 = new SpawnerKind("ZOMBIE", Rarity.COMMON, 2);

    @Test
    void twoFromASingleStackGiveTheNextLevel() {
        FusionPlan plan = FusionPlan.of(List.of(Cell.stack(4, 64, Z1)));
        assertNotNull(plan);
        assertEquals(List.of(new Take(4, 2)), plan.takes(), "exactly two taken from the stack of 64");
        assertEquals(List.of(MergeInput.stacked(Z1), MergeInput.stacked(Z1)), plan.inputs());
        assertEquals(2, plan.resultLevel());
    }

    @Test
    void oneFromEachOfTwoCells() {
        FusionPlan plan = FusionPlan.of(List.of(Cell.stack(0, 10, Z2), Cell.stack(8, 1, Z2)));
        assertNotNull(plan);
        assertEquals(List.of(new Take(0, 1), new Take(8, 1)), plan.takes());
        assertEquals(3, plan.resultLevel(), "2 x T2 = T3");
    }

    @Test
    void uniqueSpawnerWithMoneyCanBeMergedWithAStackedOne() {
        UUID id = UUID.randomUUID();
        FusionPlan plan = FusionPlan.of(List.of(Cell.unique(1, 1, id, "ZOMBIE", Rarity.COMMON, 1), Cell.stack(2, 5, Z1)));
        assertNotNull(plan);
        assertEquals(List.of(MergeInput.unique(id), MergeInput.stacked(Z1)), plan.inputs());
    }

    @Test
    void noLevelMaximum() {
        SpawnerKind high = new SpawnerKind("ZOMBIE", Rarity.COMMON, 250);
        assertEquals(251, FusionPlan.of(List.of(Cell.stack(0, 2, high))).resultLevel());
    }

    @Test
    void incompatibleGridsGiveNothing() {
        UUID id = UUID.randomUUID();
        assertNull(FusionPlan.of(List.of()), "empty grid");
        assertNull(FusionPlan.of(List.of(Cell.stack(0, 1, Z1))), "a single spawner");
        assertNull(FusionPlan.of(List.of(Cell.stack(0, 1, Z1), Cell.stack(1, 1, Z2))), "different levels");
        assertNull(FusionPlan.of(List.of(Cell.stack(0, 1, Z1),
                Cell.stack(1, 1, new SpawnerKind("SKELETON", Rarity.COMMON, 1)))), "different types");
        assertNull(FusionPlan.of(List.of(Cell.stack(0, 1, Z1),
                Cell.stack(1, 1, new SpawnerKind("ZOMBIE", Rarity.RARE, 1)))), "different rarities");
        assertNull(FusionPlan.of(List.of(Cell.stack(0, 1, Z1), Cell.stack(1, 1, Z1), Cell.stack(2, 1, Z1))), "three cells");
        assertNull(FusionPlan.of(List.of(Cell.stack(0, 2, Z1), Cell.other(1, 1))), "another item in the grid");
        assertNull(FusionPlan.of(List.of(Cell.unique(0, 1, id, "ZOMBIE", Rarity.COMMON, 1),
                Cell.unique(1, 1, id, "ZOMBIE", Rarity.COMMON, 1))), "the same unique spawner twice (copy)");
        assertNull(FusionPlan.of(List.of(Cell.unique(0, 2, id, "ZOMBIE", Rarity.COMMON, 1), Cell.stack(1, 1, Z1))),
                "a stacked unique item is a copy");
        assertNull(FusionPlan.of(List.of(Cell.unique(0, 1, id, "ZOMBIE", Rarity.COMMON, 1))), "unique item alone");
    }
}
