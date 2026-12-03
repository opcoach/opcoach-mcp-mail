# Lecture IMAP et recherche

## Objectif

Définir la manière dont le serveur lit les messages, recherche dans les dossiers et limite les données retournées au modèle.

## Décisions retenues

- La lecture se fait via IMAP authentifié.
- Les messages sont référencés par mailbox et UID.
- Un profil peut définir plusieurs dossiers entrants.
- La recherche renvoie des résultats limités.
- Le corps complet d'un message n'est renvoyé que par `getMessage`.
- Les pièces jointes sont listées mais non téléchargées automatiquement.

## Comportement attendu

`searchMessages` accepte des filtres comme:

- dossier;
- expéditeur;
- destinataire;
- sujet contenant un texte;
- date minimale;
- date maximale inclusive;
- uniquement non lus;
- limite de résultats;
- curseur `beforeUid` pour paginer les résultats du plus récent au plus ancien.

Sans paramètre `mailbox`, `searchMessages` parcourt tous les dossiers définis dans `incoming.mailboxes`, fusionne les résultats par date de réception décroissante et applique la limite demandée. Chaque résultat contient le dossier `mailbox` dans lequel le message a été trouvé.

Si un seul dossier entrant est configuré, il est utilisé par défaut. La valeur historique reste `INBOX` lorsqu'aucune propriété `incoming.mailboxes` n'est présente.

`getMessage` récupère un message précis et applique les limites de taille configurées. Le contrat de référence de la version 1.1.0 est la [spécification 30 — formats et limites des corps](../../specifications/30_Message_Body_Formats_And_Limits.md), suivie dans l'[issue nº 7](https://github.com/opcoach/opcoach-mcp-mail/issues/7).

### Choix du format et compatibilité

- `bodyFormat: "text"` demande un texte lisible ; `"html"` demande le HTML ; `"both"` demande les deux.
- Lorsque `bodyFormat` est fourni, il détermine les formats retournés, quelle que soit la valeur de `includeHtml`.
- Sans `bodyFormat`, la sélection historique est conservée : `includeHtml` absent ou faux demande le texte ; vrai demande les deux.
- Une partie `text/plain` correctement décodée et non vide après normalisation des espaces est prioritaire. Sinon, le HTML complet sélectionné est interprété en texte avant toute limitation de sortie.
- Le serveur utilise un parseur HTML local et un formateur qui préservent les paragraphes, titres, listes et associations entre cellules de tableaux. Il décode les entités, conserve les accents, montants, devises et références, et exclut les scripts, styles, commentaires et contenus masqués reconnus. Aucun JavaScript n'est exécuté et aucune ressource externe n'est téléchargée. Il ne reproduit pas tout le moteur CSS d'un navigateur.

### Limites indépendantes

| Paramètre | Valeur par défaut | Plafond autorisé | Unité |
|---|---:|---:|---|
| `maxBodyBytes` | 12 000 | 100 000 | octets UTF-8 du texte retourné |
| `maxHtmlBytes` | 20 000 | 500 000 | octets UTF-8 du HTML retourné |

Les propriétés du profil `limits.maxBodyBytes` et `limits.maxHtmlBytes` permettent de changer les valeurs par défaut dans ces plafonds. Une demande explicite peut dépasser la valeur par défaut. Les paramètres invalides sont refusés avec une erreur `invalid_request` ; ils ne sont pas ramenés silencieusement au plafond. La limite HTML de sortie ne s'applique jamais au HTML utilisé pour produire le texte.

La propriété `limits.maxSourceBytes` protège séparément le traitement du message source : 10 Mio (10 485 760 octets) par défaut et au maximum, configurable à une valeur inférieure. Une taille MIME annoncée supérieure à cette limite, un dépassement des lectures réelles des parties textuelles ou une structure MIME excessive provoquent `message_source_too_large`, sans succès partiel. Une grosse pièce jointe peut donc faire refuser `getMessage` sur la taille annoncée, sans modifier les outils dédiés aux pièces jointes.

### Métadonnées de sortie

Les champs `textBody` et `htmlBody` restent présents, avec une chaîne vide pour un format non demandé ou absent. `bodyMetadata.textSource` indique `text/plain`, `html_conversion` ou `null`. Les objets `bodyMetadata.text` et `bodyMetadata.html` décrivent chacun `requested`, `available`, `truncated`, `originalBytes`, `returnedBytes` et `limitBytes`. Les tailles avant et après limitation portent sur les chaînes décodées, avant échappement JSON. Un format non demandé a une disponibilité et une taille d'origine inconnues (`null`).

Les limites ne coupent aucun caractère UTF-8 et n'ajoutent aucun marqueur au contenu. La réponse JSON reste valide et cohérente avec `structuredContent`. Le budget sérialisé de `getMessage` est de 4 000 000 octets ; un dépassement produit `response_too_large`.

## Points d'attention

- Les recherches doivent avoir une limite maximale.
- Les recherches sur période doivent rester non destructrices: elles renvoient des UID à inspecter ensuite avec `getMessage`.
- Pour continuer une recherche sans retraiter les messages déjà vus, le client passe le dernier UID reçu dans `beforeUid`.
- Avec plusieurs dossiers entrants, `beforeUid` exige un paramètre `mailbox`, car un UID IMAP n'est unique qu'à l'intérieur d'un dossier.
- Les noms de dossiers sont les noms IMAP complets renvoyés par `listMailboxes`, par exemple `INBOX.error_opcoach`. Ils ne doivent pas être déduits d'un alias d'adresse comme `error+error_opcoach`.
- Les dates de recherche sont les dates de réception IMAP. La borne `until` inclut toute la journée demandée.
- Les snippets ne doivent pas contenir plus de texte que nécessaire.
- Les corps HTML doivent être bornés.
- Les pièces jointes volumineuses doivent rester accessibles uniquement par demande explicite.
- Les UID sont préférés aux numéros de séquence IMAP, car ils sont plus stables.

## Exemples fictifs sans secrets

Exemple d'appel `getMessage`:

```json
{
  "mailbox": "INBOX",
  "uid": "12345",
  "bodyFormat": "both",
  "maxBodyBytes": 12000,
  "maxHtmlBytes": 100000
}
```

Exemple de résultat:

```json
{
  "ok": true,
  "data": {
    "uid": "12345",
    "subject": "Demande de devis",
    "textBody": "Bonjour, pouvez-vous me transmettre...",
    "attachments": [
      {
        "attachmentId": "part-2",
        "filename": "programme.pdf",
        "contentType": "application/pdf",
        "size": 102400
      }
    ]
  }
}
```
