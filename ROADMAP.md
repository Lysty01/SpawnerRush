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
- [ ] Fusion de la PR #1 (décision du fondateur)

## Phase 2 — Plugins de gameplay
À définir avec le fondateur. Chaque domaine devient son propre plugin, documenté sur le site.
- [ ] Spawners
- [ ] Autres modules à définir

## Phase 3 — Intégration graphique
- [ ] Objets Oraxen et pack de ressources à partir des ressources validées
- [ ] Interfaces construites uniquement à partir des maquettes fournies par la direction artistique
