# Contrat MCP et outils exposés

## Objectif

Définir le contrat public MCP de la v1 et les outils que les clients IA peuvent découvrir.

## Décisions retenues

La version 1.1.0 expose les outils suivants :

- `sendEmail`
- `listSendAttempts`
- `listMailboxes`
- `searchMessages`
- `getMessage`
- `getAttachment`
- `getAttachmentInfo`
- `saveAttachment`
- `moveMessage`
- `deleteMessage`

Les schemas MCP doivent rester compatibles avec Codex, Claude Desktop et les clients stricts:

- type racine `object`;
- pas de combinateur top-level;
- pas de schema ambigu;
- descriptions courtes et explicites.

## Comportement attendu

`sendEmail` envoie un message.

`listSendAttempts` consulte uniquement le [journal local des tentatives d’envoi](140-historique-envoi.md) du profil courant. Il ne lit pas le dossier « Envoyés » et ne peut pas purger le journal.

`listMailboxes` liste les dossiers disponibles.

`searchMessages` recherche des messages avec limites. Il accepte notamment un intervalle fermé de dates de réception avec `since` et `until`, au format `yyyy-MM-dd`, ainsi qu'un curseur `beforeUid` pour parcourir progressivement les résultats du plus récent au plus ancien.

`getMessage` lit un message précis par UID. Il accepte `bodyFormat` (`text`, `html`, `both`), prioritaire sur le paramètre historique `includeHtml`, ainsi que les limites indépendantes `maxBodyBytes` et `maxHtmlBytes` en octets UTF-8. Il renvoie les métadonnées de provenance et de troncature décrites dans la [spécification de lecture](070-lecture-imap-et-recherche.md).

`getAttachment` récupère explicitement une pièce jointe par identifiant.

`moveMessage` déplace un message précis par UID.

`deleteMessage` déplace un message précis par UID vers la corbeille configurée.

## Points d'attention

- Aucun tool ne doit encourager l'exfiltration massive de mails.
- Les résultats de recherche renvoient des métadonnées et un extrait, pas le contenu complet.
- Les pièces jointes ne sont jamais récupérées automatiquement.
- Les paramètres optionnels doivent avoir des valeurs par défaut prudentes.
- Les erreurs doivent être structurées et actionnables.

## Exemples fictifs sans secrets

Exemple d'appel `searchMessages`:

```json
{
  "mailbox": "INBOX",
  "unreadOnly": true,
  "subjectContains": "formation",
  "since": "2024-02-01",
  "until": "2024-02-29",
  "limit": 5,
  "beforeUid": "12345"
}
```

Exemple de réponse:

```json
{
  "ok": true,
  "data": {
    "messages": [
      {
        "uid": "12345",
        "subject": "Formation MCP",
        "from": "client@example.com",
        "snippet": "Bonjour, je souhaite recevoir le programme..."
      }
    ]
  }
}
```
