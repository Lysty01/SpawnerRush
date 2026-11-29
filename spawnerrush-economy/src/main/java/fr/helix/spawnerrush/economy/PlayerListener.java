package fr.helix.spawnerrush.economy;

import java.sql.SQLException;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/** Crée le compte et charge le solde à la connexion (thread asynchrone de Paper), le libère à la déconnexion. */
final class PlayerListener implements Listener {

    private final SpawnerRushEconomy plugin;
    private final EconomyService service;

    PlayerListener(SpawnerRushEconomy plugin, EconomyService service) {
        this.plugin = plugin;
        this.service = service;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onPreLogin(AsyncPlayerPreLoginEvent event) {
        if (event.getLoginResult() != AsyncPlayerPreLoginEvent.Result.ALLOWED) {
            return;
        }
        try {
            service.load(event.getUniqueId(), event.getName());
        } catch (SQLException e) {
            plugin.getLogger().log(Level.SEVERE, "Could not load economy account of " + event.getName(), e);
        }
    }

    /** Filet de sécurité si le chargement à la pré-connexion a échoué. */
    @EventHandler(priority = EventPriority.MONITOR)
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (service.cachedBalance(player.getUniqueId()).isEmpty()) {
            plugin.loadAsync(player);
        }
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        service.unload(event.getPlayer().getUniqueId());
    }
}
