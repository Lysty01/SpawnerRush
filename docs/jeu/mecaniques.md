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

Les mécaniques de gameplay (spawners, etc.) seront documentées ici dès leur développement.
