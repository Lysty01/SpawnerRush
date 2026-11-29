# Rapport de validation — Phase 1 (SR-Core + SR-Economy)

| | |
|---|---|
| Date | 2026-11-29 |
| Version | 0.2.0-SNAPSHOT |
| Pull Request | [#1](https://github.com/Lysty01/SpawnerRush/pull/1), code validé au commit `fcd1920` (contenu identique à celui testé) |
| Environnement | Serveur de développement local : Paper 1.21.11 (build 132), Java 21, MariaDB 11.4.14, LuckPerms 5.5.93, Vault 1.7.3, PlaceholderAPI 2.12.3 |
| Testeurs | Fondateur, avec deux vrais comptes Minecraft : compte A (administrateur via LuckPerms, non op) et compte B (joueur standard) |
| Verdict | **Validée** : 13 tests manuels sur 13 réussis, aucun bug constaté |

## 1. Tests automatisés

| Test | Résultat |
|------|----------|
| CI GitHub Actions, MariaDB 11.4 | ✅ 26 réussis, 0 ignoré, 0 échec |
| Mêmes 26 tests contre la MariaDB du serveur de dev (`update-plugins.bat`) | ✅ |
| Démarrage du serveur : 5 plugins actifs, aucune erreur dans la console | ✅ |
| Fournisseur Vault (`/vault-info` → `Economy: SpawnerRush-Economy`) | ✅ |
| Placeholders (`papi parse`) | ✅ |
| Commandes `/eco`, `/balance`, `/baltop` depuis la console | ✅ |
| Persistance après redémarrage | ✅ |
| Profils LuckPerms : admin → droits admin, joueur standard → aucun droit admin | ✅ |

## 2. Tests manuels en jeu (fondateur)

| # | Test | Résultat |
|---|------|----------|
| M1 | Connexion MariaDB | ✅ |
| M2 | Création automatique des comptes, solde initial 0 $ | ✅ |
| M3 | Ajout d'argent (`/eco give`) | ✅ |
| M4 | Retrait d'argent (`/eco take`) | ✅ |
| M5 | Protection contre les soldes négatifs | ✅ |
| M6 | Classement économique (`/baltop`) | ✅ |
| M7 | Historique des transactions (`/eco history`) | ✅ |
| M8 | Commandes administratives bloquées sans permission (LuckPerms) | ✅ |
| M9 | Placeholders `%sreco_balance%` et `%sreco_rank%` | ✅ |
| M10 | Persistance des soldes après redémarrage | ✅ |
| M11 | Paiement de 5 000 $ entre deux joueurs : notifications des deux côtés, masse monétaire conservée, classement mis à jour | ✅ |
| M12 | Refus des paiements négatifs, supérieurs au solde et à soi-même | ✅ |
| M13 | Placeholders dans un scoreboard temporaire (solde formaté, brut, abrégé, rang, top 3), sur Lunar Client 1.21.11 | ✅ |

## 3. Contrôle des données

Vérification directe de la base `spawnerrush_dev` après les tests manuels :

| Opération enregistrée | Montant |
|-----------------------|---------|
| `ADMIN_GIVE` | + 10 000,00 $ |
| `ADMIN_TAKE` | − 2 500,00 $ |
| `PAY` (compte A → compte B) | 5 000,00 $ (neutre) |
| **Masse monétaire attendue** | **7 500,00 $** |
| **Somme réelle des soldes** | **7 500,00 $** ✅ |

Les paiements refusés (supérieurs au solde, négatif, à soi-même) n'ont laissé aucune écriture en base. La console du serveur ne contient aucune erreur pendant la session de test.

## 4. Scoreboard temporaire de test (placeholders)

Scoreboard provisoire, uniquement sur le serveur de développement, pour vérifier l'affichage des placeholders. **Ce n'est pas l'interface définitive** : l'interface de Spawner Rush sera conçue par la direction artistique.

| Élément | Valeur |
|---------|--------|
| Outil | TAB 6.2.1 (gratuit, open source, GitHub officiel), installé seulement sur le serveur de dev |
| Lignes affichées | `%sreco_balance%`, `%sreco_balance_raw%`, `%sreco_balance_short%`, `%sreco_rank%`, `%sreco_top_1..3_name%` / `_balance%` |
| Chargement de TAB sur Paper 1.21.11 | ✅ sans erreur (support natif 1.21.11) |
| Résolution des placeholders par PlaceholderAPI | ✅ données réelles |
| Affichage en jeu (Lunar Client 1.21.11) : solde formaté, brut, abrégé, rang et top 3 corrects | ✅ validé par le fondateur |
| Retrait de TAB et du scoreboard du serveur de dev après le test | ✅ fichiers supprimés, TAB ne se charge plus au prochain démarrage |

## 5. Points connus (non bloquants)

- Le classement (`/baltop`, `%sreco_rank%`, `%sreco_top_…%`) se met à jour toutes les 60 secondes : c'est voulu, et configurable.
- Pour un joueur hors ligne, `%sreco_balance%` n'est connu que s'il est dans le classement en cache.
- Le pilote MariaDB télécharge environ 3 Mo de bibliothèques annexes au premier démarrage.

## Conclusion

La phase 1 répond au cahier des charges : socle SR-Core léger et sans gameplay, SR-Economy complet (comptes, persistance, transactions sécurisées, historique, Vault, PlaceholderAPI, commandes et permissions), aucune interface graphique. La Pull Request #1 peut être fusionnée sur décision du fondateur.
