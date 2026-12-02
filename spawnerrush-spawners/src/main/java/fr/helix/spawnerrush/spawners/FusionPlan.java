package fr.helix.spawnerrush.spawners;

import fr.helix.spawnerrush.spawners.model.Rarity;
import fr.helix.spawnerrush.spawners.model.SpawnerKind;
import fr.helix.spawnerrush.spawners.storage.SpawnerService.MergeInput;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Règles de fusion dans une grille de craft (table de craft 3×3 ou grille 2×2 de l'inventaire), sans Bukkit.
 *
 * <p>Deux spawners identiques (type, rareté, niveau), et rien d'autre dans la grille :
 * <ul>
 *   <li>une seule case contenant une pile d'au moins 2 spawners empilables : 2 sont pris dans cette pile ;</li>
 *   <li>ou deux cases : 1 spawner est pris dans chacune (pile ou objet unique).</li>
 * </ul>
 * Exactement deux spawners sont consommés par fusion, quel que soit le type de clic.
 */
public final class FusionPlan {

    /** Contenu d'une case de la grille. {@code other} : objet qui n'est pas un spawner Spawner Rush. */
    public record Cell(int slot, int amount, UUID id, SpawnerKind stack, String mob, Rarity rarity, int level, boolean other) {

        public static Cell other(int slot, int amount) {
            return new Cell(slot, amount, null, null, null, null, 0, true);
        }

        public static Cell stack(int slot, int amount, SpawnerKind kind) {
            return new Cell(slot, amount, null, kind, kind.mobType(), kind.rarity(), kind.level(), false);
        }

        public static Cell unique(int slot, int amount, UUID id, String mob, Rarity rarity, int level) {
            return new Cell(slot, amount, id, null, mob, rarity, level, false);
        }
    }

    /** Quantité à retirer d'une case. */
    public record Take(int slot, int amount) {
    }

    private final List<Take> takes;
    private final List<MergeInput> inputs;
    private final String mob;
    private final Rarity rarity;
    private final int level;

    private FusionPlan(List<Take> takes, List<MergeInput> inputs, String mob, Rarity rarity, int level) {
        this.takes = takes;
        this.inputs = inputs;
        this.mob = mob;
        this.rarity = rarity;
        this.level = level;
    }

    /** Plan de fusion pour les cases non vides de la grille, ou null si la grille ne forme pas une fusion valide. */
    public static FusionPlan of(List<Cell> cells) {
        if (cells.stream().anyMatch(Cell::other) || cells.isEmpty() || cells.size() > 2) {
            return null;
        }
        List<Take> takes = new ArrayList<>();
        List<MergeInput> inputs = new ArrayList<>();
        if (cells.size() == 1) {
            Cell c = cells.get(0);
            if (c.stack() == null || c.amount() < 2) {
                return null; // un objet unique ne peut pas être fusionné avec lui-même
            }
            takes.add(new Take(c.slot(), 2));
            inputs.add(MergeInput.stacked(c.stack()));
            inputs.add(MergeInput.stacked(c.stack()));
        } else {
            for (Cell c : cells) {
                if (c.amount() < 1 || (c.id() != null && c.amount() != 1)) {
                    return null; // un objet unique empilé est forcément une copie
                }
                takes.add(new Take(c.slot(), 1));
                inputs.add(c.id() != null ? MergeInput.unique(c.id()) : MergeInput.stacked(c.stack()));
            }
            Cell a = cells.get(0);
            Cell b = cells.get(1);
            if (a.id() != null && a.id().equals(b.id())) {
                return null;
            }
            if (a.mob() == null || !a.mob().equals(b.mob()) || a.rarity() != b.rarity() || a.level() != b.level()) {
                return null;
            }
        }
        Cell first = cells.get(0);
        if (first.level() < 1 || first.level() == Integer.MAX_VALUE) {
            return null;
        }
        return new FusionPlan(List.copyOf(takes), List.copyOf(inputs), first.mob(), first.rarity(), first.level());
    }

    public List<Take> takes() {
        return takes;
    }

    public List<MergeInput> inputs() {
        return inputs;
    }

    public String mob() {
        return mob;
    }

    public Rarity rarity() {
        return rarity;
    }

    /** Niveau des deux spawners consommés. */
    public int level() {
        return level;
    }

    /** Niveau du spawner obtenu. */
    public int resultLevel() {
        return level + 1;
    }
}
