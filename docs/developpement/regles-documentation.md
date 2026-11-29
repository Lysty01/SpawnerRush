# Règles de documentation

Une fonctionnalité n'est terminée que lorsqu'elle est documentée, en **français**.

| Sujet | À documenter |
|-------|--------------|
| Commandes | Syntaxe, alias, description, permission |
| Permissions | Nœud, valeur par défaut, description |
| Configuration | Chaque clé, son type, sa valeur par défaut |
| Mécaniques | Fonctionnement en jeu |
| Économie | Sources, dépenses, règles de sécurité |
| Modifications | Entrée dans `CHANGELOG.md` |

## À chaque fonctionnalité

1. Mettre à jour la page du plugin dans `docs/plugins/` (plan : Commandes, Permissions, Configuration, Messages, Placeholders, Base de données).
2. Mettre à jour `docs/jeu/` si la mécanique ou l'économie change.
3. Ajouter l'entrée dans `CHANGELOG.md` et cocher la `ROADMAP.md`.
4. Mettre à jour et republier le site documentaire privé (`site/index.html`).
5. Ouvrir une Pull Request depuis une branche dédiée.
