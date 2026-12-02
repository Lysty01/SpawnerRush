# Mécaniques

## Comptes économiques

- Un compte est créé à la **première connexion** du joueur, avec le solde initial configuré.
- Le pseudo est mis à jour à chaque connexion : `/pay` et `/eco` fonctionnent avec le pseudo actuel.
- Le compte reste après la déconnexion. On peut payer un joueur hors ligne s'il s'est déjà connecté.

## Paiements entre joueurs

1. Le joueur tape `/pay <joueur> <montant>`.
2. Le montant est vérifié : positif, 2 décimales maximum, au moins `pay.minimum-amount`.
3. Le transfert est fait en une seule transaction : le payeur doit avoir assez d'argent, et le destinataire ne doit pas dépasser le solde maximum.
4. Le payeur reçoit une confirmation avec son nouveau solde. Le destinataire, s'il est connecté, est prévenu.

## Classement

`/baltop` et les placeholders `top` lisent un classement gardé en mémoire et mis à jour toutes les 60 secondes (configurable). Un solde peut donc mettre jusqu'à une minute à apparaître dans le classement. Les comptes à 0 n'y figurent pas.

## Performance

- Les commandes interrogent MariaDB sur des threads dédiés : le thread principal du serveur n'attend jamais.
- Le solde des joueurs connectés est gardé en mémoire pour les placeholders et `/balance`.
- L'API Vault est synchrone par conception : un dépôt ou un retrait demandé par un autre plugin fait une courte transaction MariaDB sur le thread de ce plugin (environ 1 ms sur une base locale).

## Spawners

### Obtenir un spawner

1. Un joueur tue un mob listé dans `config.yml` (`mobs`).
2. Le mob doit être apparu naturellement. Les mobs issus de spawners, d'œufs, de la reproduction, de commandes, de golems construits, de divisions de slime, etc. ne donnent rien.
3. Cas isolés, désactivés par défaut : boss, mobs de raid, mobs de Trial Spawner.
4. Chaque kill éligible donne **exactement un spawner** du type du mob (100 %), quelle que soit sa rareté. Looting n'a aucun effet sur ce drop. La rareté ne sert plus qu'à la production et à la couleur.
5. Le spawner tombe au sol. Pendant 10 secondes, seul le tueur peut le ramasser (ni autre joueur, ni mob, ni entonnoir). Ensuite, n'importe qui peut le prendre.
6. Le spawner est enregistré en base dès sa création, avec un identifiant unique.

### Production

- Un spawner posé produit de l'argent en continu, **sans faire apparaître de mob**.
- Production par minute = production de base × 1,5^(niveau − 1). Niveau 1 : 5 $/min ; niveau 2 : 7,50 $ ; niveau 3 : 11,25 $ ; niveau 4 : 16,875 $.
- La production est calculée à partir de l'heure du dernier calcul, enregistrée en base. Elle continue quand le propriétaire est déconnecté ou le chunk déchargé, et aucun chunk n'est chargé pour cela.
- Pas de plafond de jeu ni de niveau maximum. Seule limite **technique** : 10^18 $ stockés par objet (la production d'un niveau très élevé est plafonnée à cette valeur).
- Un spawner sous forme d'objet ne produit rien.

### Menu du spawner (temporaire)

Clic droit sur un spawner : type, rareté, niveau, production par heure, argent stocké, raccordement à un collecteur, et un bouton pour récupérer l'argent. Ce menu est fonctionnel et temporaire : l'interface finale viendra des maquettes de la direction artistique.

La récupération crédite le solde du joueur (SR-Economy) dans la même transaction que la remise à zéro du spawner. Un double clic, deux joueurs en même temps ou un serveur qui plante ne peuvent pas faire payer deux fois. Les fractions de centime restent dans le spawner.

### Fusion

1. Dans une table de craft **ou dans la grille 2×2 de l'inventaire**, poser deux spawners du même type, de la même rareté et du même niveau, seuls dans la grille : une pile d'au moins 2 dans une case, ou un spawner dans deux cases.
2. Le résultat affiché est un aperçu du spawner de niveau supérieur : 2 × niveau 1 = 1 × niveau 2, 2 × niveau 2 = 1 × niveau 3, et ainsi de suite, **sans niveau maximum**.
3. En le prenant (clic, shift-clic, touche numérique, touche de lâcher…), **exactement deux spawners** sont retirés de la grille, puis la base vérifie et consomme deux spawners. Un shift-clic ne fait qu'une fusion à la fois ; le reste de la pile reste dans la grille pour la suivante.
4. Le nouveau spawner reçoit la somme de l'argent stocké des deux. Aucun coût supplémentaire. Vide, il s'empile avec les autres du même niveau.
5. Types, raretés ou niveaux différents, ou tout autre objet dans la grille : aucun aperçu, rien n'est consommé.
6. Si un des objets n'est pas valide (copie, déjà utilisé), la fusion est refusée et seuls les spawners encore valides sont rendus. Si le joueur se déconnecte pendant la fusion, le résultat est déposé à sa position, réservé à lui et protégé.

Note : au spawn, WorldGuard interdit l'utilisation des tables de craft ; la grille 2×2 de l'inventaire fonctionne partout.

### Empilement

- Les spawners vides du même type, de la même rareté et du même niveau s'empilent jusqu'à 64.
- Types, raretés ou niveaux différents ne s'empilent jamais.
- Un spawner qui contient de l'argent reste un objet individuel ; il s'empilera une fois vidé (posé, argent récupéré, puis cassé).
- Les anciens spawners (d'avant l'empilement) sont convertis automatiquement à la connexion, sans perte.

Il n'y a pas de bouton d'amélioration dans le menu.

### Casse et vol

- Un spawner se casse à la pioche (n'importe laquelle). Il redevient un objet qui garde son type, sa rareté, son niveau et son argent (objet empilable s'il est vide).
- N'importe quel joueur peut casser le spawner d'un autre, le ramasser et le reposer : il en devient le propriétaire, et l'argent stocké peut être récupéré après la pose.
- Les explosions ne détruisent pas les spawners et les collecteurs. Au sol, ils sont indestructibles (lave, cactus) et ne disparaissent pas.

## Collecteurs

- Objet spécial, obtenu pour l'instant avec `/srcollector give`. Le prix en boutique, la recette de craft et le collecteur offert à la création d'une faction restent à valider.
- **Un seul collecteur par chunk.**
- À la pose, il se relie aux spawners du chunk qui appartiennent à son propriétaire (réglage provisoire `collector.link-mode: SAME_OWNER`). Les spawners posés ensuite dans le chunk se relient automatiquement.
- L'argent déjà stocké dans les spawners reliés est transféré dans le collecteur, puis toute leur production y va, même hors ligne ou chunk déchargé.
- L'argent reste dans le collecteur : il n'est **jamais** versé sur le compte du joueur sans clic de sa part dans le menu du collecteur.
- Pas de niveau, pas de plafond de jeu.
- Un collecteur se casse et se vole comme un spawner : il garde son argent. Les spawners qui y étaient reliés se remettent à stocker leur propre argent.
- Casser un spawner relié envoie sa production en cours au collecteur. Le spawner devient alors un objet à 0 $.
