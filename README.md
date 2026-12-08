# CajScanne — scanner de factures pour CAJ COMPTA

Application Android qui scanne les factures comme CamScanner, les lit **sur le téléphone**, puis produit le fichier d'import **CAJ_Achats / CAJ_Ventes** de CAJ COMPTA, avec son fichier de contrôle.

- Kotlin · Jetpack Compose (Material 3) · ML Kit (scanner de documents + reconnaissance de texte intégrée)
- Android 8.0 (API 26) et plus · interface en français
- **Aucun accès Internet** : la permission est retirée du manifeste ; factures, pièces et exports restent sur le téléphone.

## Ce que fait l'application

| Étape | Détail |
|---|---|
| Dossiers | Un dossier par société : raison sociale, MF, exercice, soumis au FODEC, taux FODEC, droit de timbre, taux de TVA (paramètres du classeur « suivis saisie »). |
| Scan | Scanner de documents Google : détection automatique des bords, recadrage, rotation, filtres (couleur, niveaux de gris, auto), nettoyage, plusieurs pages. Plusieurs pages = une facture, ou une facture par page (au choix). Import de PDF et de photos depuis le téléphone. Repli sur l'appareil photo si le scanner est indisponible. |
| Lecture | OCR sur le téléphone, puis lecture des champs de `factures.json` du skill factures-caj-compta : date, tiers, n°, MF, HT / TVA par taux (7, 13, 19 %), exonéré, FODEC, timbre, TTC ; achat ou vente reconnu au MF du dossier ; compte de charge proposé selon la nature (601 à 627). |
| Vérification | Fiche avec l'image (zoom), les champs modifiables, le calcul du classeur et les contrôles : date hors exercice, TVA lue ≠ calculée, TTC lu ≠ calculé, MF au format inattendu, compte proposé ou manquant, doublon. Compte validé = retenu pour ce fournisseur. |
| Export | Par type (achats / ventes), par mois ou pour l'exercice, seulement les factures non exportées : **CAJ_<Type>_<année>_<aaaammjj_hhmm>.xlsx**, **Controle_<Type>_….xlsx** et les pièces PDF (`date_tiers_n°.pdf`). Partage (WhatsApp, e-mail, Drive) ou copie dans *Téléchargements/CajScanne/<dossier>*. |

## Fichier CAJ identique au classeur

Les règles de `build.py` (skill factures-caj-compta) sont reprises telles quelles (`core/CajRules.kt`, `core/CajExport.kt`) :

- TVA = ARRONDI(HT × taux ; 3) ; ventes : HT × (1 + FODEC appliqué) × taux ;
- FODEC ventes = ARRONDI((HT7 + HT13 + HT19) × taux ; 3) ; timbre ventes = droit de timbre sauf « sans timbre » ;
- achats : base HT = HT + FODEC ; TTC = somme des colonnes ;
- feuille « Export Achats » / « Export Ventes », en-têtes en gras, dates au format court, montants `#,##0.000`, zéros laissés vides ;
- lignes en erreur gardées dans le contrôle mais pas dans le fichier CAJ.

`tests/compare.py` génère les mêmes factures avec `build.py` et avec CajScanne, puis compare les classeurs cellule par cellule (valeurs, formats, gras, couleurs, largeurs, volets figés) : aucune différence.

## Compiler

Le dépôt contient `.github/workflows/build-apk.yml` : chaque envoi sur GitHub compile l'APK et le publie dans **Releases** (`CajScanne.apk`).

En local : Android Studio Ladybug (2024.2) ou plus récent, **File › Open**, puis **Run ▶** ; ou `./gradlew assembleDebug`.

Tests du cœur (Kotlin pur, sans Android) :

```bash
kotlinc -d /tmp/caj app/src/main/java/app/cajscanne/core/*.kt tests/CoreTest.kt
kotlin -cp /tmp/caj CoreTestKt /tmp/cajtest
python3 tests/compare.py /tmp/cajtest <chemin>/factures-caj-compta/scripts/build.py
```

## Utilisation

1. Créez le dossier de la société (le MF sert à reconnaître les factures de vente).
2. Onglet **Achats** ou **Ventes** → **Scanner**. Cadrez la facture : le scanner détecte les bords. Validez.
3. La facture apparaît « Lecture… » puis avec son statut : **OK**, **À VÉRIFIER** ou **ERREUR**. Ouvrez-la pour corriger un champ ; l'enregistrement est automatique.
4. **Exporter** → choisissez la période → **Générer les fichiers** → **Partager** ou **Téléchargements**.
5. Dans CAJ COMPTA, importez `CAJ_Achats_….xlsx` / `CAJ_Ventes_….xlsx` comme les exports du classeur.

## Comparaison avec CamScanner

Analyse statique de `CamScanner.apk` (com.intsig.camscanner 7.30.5, SHA-256 `994de594…0353a1`) avec REA : 429 écrans, dont capture par lot, filtres, OCR, PDF (compression, fusion, signature, conversion Word/Excel), cartes d'identité, signature électronique, module « Invoice », synchronisation cloud ; nombreuses permissions (localisation, Bluetooth, gestion de tous les fichiers) et SDK publicitaires et de suivi. Aucun code de CamScanner n'est repris.

CajScanne se limite aux factures de la comptabilité : scan, lecture, contrôle et export CAJ, sans compte, sans cloud et sans publicité.

## Limites

- Le scanner de documents demande les services Google Play à jour (téléchargés par Play la première fois). Sans eux, l'application propose une simple photo.
- L'OCR intégré lit l'alphabet latin : les factures entièrement en arabe ne sont pas lues (saisie manuelle).
- La lecture est une proposition : vérifiez toujours les montants des factures « À VÉRIFIER » et « ERREUR ».
- Retenues à la source (CAJ_RS_…) : pas encore générées, comme dans le skill.
- La colonne « Code fournisseur » de l'export achats reste vide, comme la macro.
