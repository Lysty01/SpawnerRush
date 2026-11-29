package fr.helix.spawnerrush.economy.model;

import java.math.BigDecimal;
import java.util.UUID;

/** Compte économique d'un joueur. */
public record Account(UUID uuid, String name, BigDecimal balance) {
}
