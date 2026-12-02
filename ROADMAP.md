# Roadmap

Document vivant. Les éléments terminés passent dans le [CHANGELOG](CHANGELOG.md).

## Phase 0 — Initialisation ✅
- [x] Dépôt GitHub
- [x] Structure Gradle multimodule
- [x] README, CHANGELOG, ROADMAP
- [x] Site documentaire privé
- [x] CI (compilation + tests)
- [x] Dossiers pour les ressources graphiques

## Phase 1 — Socle et économie ✅
### SR-Core
- [x] Connexion MariaDB avec pool partagé
- [x] Gestion des configurations
- [x] Services communs (base de données, migrations, messages)
- [x] Démarrage et arrêt propres

### SR-Economy
- [x] Comptes économiques des joueurs
- [x] Soldes enregistrés dans MariaDB
- [x] Dépôts, retraits et transferts sécurisés
- [x] Historique des transactions
- [x] Intégration Vault
- [x] Placeholders PlaceholderAPI
- [x] Commandes `/balance`, `/pay`, `/baltop`, `/eco`
- [x] Une permission par commande
- [x] Solde initial configurable (0 par défaut)
- [x] Protection contre les soldes négatifs et la duplication d'argent
- [x] Validation en jeu par le fondateur (13/13, [rapport](docs/validation/phase-1.md))
- [x] Fusion de la PR #1 dans `main`

## Phase 2 — SR-Spawners & Collectors (en test)
- [x] Module indépendant `spawnerrush-spawners`
- [x] Obtention par drop naturel (100 % par kill éligible, sans Looting), exclusions, protection de 10 s
- [ ] Révision complète de l'équilibrage économique (production par rareté, multiplicateur de fusion)
- [x] Boss, raids et Trial Spawners isolés et configurables
- [x] Six raretés configurables (valeurs provisoires)
- [x] Production d'argent par horodatages (hors ligne, chunks déchargés)
- [x] Menu temporaire du spawner et récupération sécurisée
- [x] Fusion en table de craft (niveau supérieur, ×1,5)
- [x] Casse, vol et conservation des données
- [x] Collecteurs automatiques (un par chunk, volables)
- [x] Commandes d'administration, diagnostic et journal
- [x] Point d'intégration pour SR-Factions
- [x] Tests automatiques (57) et démarrage sur Paper
- [ ] Tests en jeu par le fondateur ([protocole](docs/validation/phase-2.md#5-protocole-de-tests-manuels))
- [ ] Équilibrage des valeurs provisoires
- [ ] Prix, recette et obtention définitive du collecteur
- [ ] Fusion de la PR de phase 2 (décision du fondateur)

## Phase 3 — Intégration graphique et suite du gameplay
À définir avec le fondateur.
- [ ] Interfaces finales du spawner et du collecteur (maquettes de la direction artistique, 54 cases, Oraxen)
- [ ] SR-Factions et autres modules
- [ ] Objets Oraxen et pack de ressources à partir des ressources validées
- [ ] Interfaces construites uniquement à partir des maquettes fournies par la direction artistique
