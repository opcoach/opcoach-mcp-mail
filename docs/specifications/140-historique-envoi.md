# Historique des tentatives d’envoi (1.1.0)

Suivi : [issue GitHub #2](https://github.com/opcoach/opcoach-mcp-mail/issues/2).

## Périmètre

Le journal local couvre les appels à `sendEmail` qui atteignent le service, y compris les rejets lors de la préparation du message. Il ne contient ni les envois d’autres clients, ni les requêtes rejetées par le schéma MCP avant l’appel au service. L’ancien journal d’audit n’est pas importé : il ne permet pas de reconstituer le résultat SMTP de façon fiable.

Chaque tentative a un identifiant stable et une date UTC. Le journal conserve des métadonnées bornées : jusqu’à cinq destinataires directs et leur nombre total, l’objet, l’identifiant du message accepté lorsqu’il est disponible, le résultat SMTP et le résultat de la copie IMAP. Il ne conserve ni corps, ni pièces jointes, ni identifiants de connexion, ni destinataires en copie cachée, ni texte brut d’une erreur distante.

## Résultats

- **Accepté** : le SMTP a confirmé l’envoi. Cela ne garantit pas la livraison. Une copie IMAP en échec n’annule pas ce résultat.
- **Échec** : le message n’a pas été accepté, par exemple validation locale, connexion, authentification ou refus SMTP explicite. Le code de réponse SMTP est affiché s’il est connu.
- **Incertain** : l’application n’a pas pu confirmer le résultat, par exemple interruption après le début de la transmission, acceptation partielle ou arrêt du processus avant l’écriture du résultat. La tentative peut encore être en cours. Aucun renvoi automatique.

L’entrée est créée avant l’envoi. Si cette écriture échoue, le message ne part pas. Une erreur de journalisation après acceptation SMTP ne doit pas être présentée comme un échec d’envoi.

## Manager web

Une icône d’horloge et le nombre de tentatives figurent en bout de ligne de chaque profil. Le bouton ouvre un dialogue pour ce profil, sans quitter la configuration en cours. Le journal est consultable même lorsque le serveur du profil est arrêté.

Le dialogue présente une ligne par tentative : date et heure, destinataires, objet et résultat SMTP. Les en-têtes sont triables ; par défaut, la date la plus récente apparaît en premier. Un filtre affiche les échecs et résultats incertains. Le motif et le code SMTP, si connus, sont consultables dans la ligne. La copie dans « Envoyés » n’a pas de colonne : elle peut être vérifiée dans la boîte.

La corbeille d’une ligne supprime immédiatement cette seule entrée. La corbeille en haut demande confirmation et purge l’historique entier du profil, quels que soient les filtres. Ces actions ne modifient ni la boîte mail ni le journal d’audit général. Si une tentative est supprimée pendant son exécution, sa fin ne recrée pas l’entrée.

## MCP et stockage

`listSendAttempts` est un outil en lecture seule, limité au profil du serveur. Il accepte une période UTC inclusive (`since`, `until`), un filtre `status` (`accepted`, `failed`, `uncertain`), une taille de page (`limit`, de 1 à 25) et le `cursor` renvoyé par la page précédente. Les résultats sont classés du plus récent au plus ancien. Aucun outil de purge MCP ni API REST publique.

Le journal est local, distinct pour chaque fichier de configuration de profil, dans le répertoire voisin `<fichier>.send-history`. Il n’est pas inclus dans l’export et n’est pas purgé automatiquement. Le manager utilise des routes protégées par son jeton pour ouvrir, trier et purger le dialogue.
