package fr.helix.spawnerrush.spawners;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.logging.Level;
import org.bukkit.plugin.Plugin;

/**
 * Travail base de données hors du thread principal, puis retour sur le thread principal pour toucher au monde.
 * Tient aussi la liste des objets « occupés » (opération en cours) pour ignorer les doubles clics et doubles actions.
 */
public final class Tasks {

    private final Plugin plugin;
    private final Executor executor;
    /** Accédé uniquement depuis le thread principal. */
    private final Set<UUID> busy = new HashSet<>();

    public Tasks(Plugin plugin, Executor executor) {
        this.plugin = plugin;
        this.executor = executor;
    }

    /**
     * Lance {@code work} sur l'exécuteur base de données, puis {@code then} sur le thread principal.
     * En cas d'exception, {@code onError} est appelé sur le thread principal.
     */
    public <T> void run(Callable<T> work, Consumer<T> then, Consumer<Exception> onError) {
        CompletableFuture.supplyAsync(() -> {
            try {
                return work.call();
            } catch (Exception e) {
                throw new java.util.concurrent.CompletionException(e);
            }
        }, executor).whenComplete((result, error) -> sync(() -> {
            if (error == null) {
                then.accept(result);
            } else {
                Exception cause = error.getCause() instanceof Exception e ? e : new RuntimeException(error);
                plugin.getLogger().log(Level.SEVERE, "Spawner task failed", cause);
                onError.accept(cause);
            }
        }));
    }

    public void sync(Runnable task) {
        if (!plugin.isEnabled()) {
            plugin.getLogger().warning("Plugin disabled: a world update after a database operation was skipped.");
            return;
        }
        if (plugin.getServer().isPrimaryThread()) {
            task.run();
        } else {
            plugin.getServer().getScheduler().runTask(plugin, task);
        }
    }

    /** Réserve un objet pour une opération. Faux si une opération est déjà en cours (double clic, double casse…). */
    public boolean acquire(UUID id) {
        return busy.add(id);
    }

    public void release(UUID id) {
        busy.remove(id);
    }

    public boolean isBusy(UUID id) {
        return busy.contains(id);
    }
}
