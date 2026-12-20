# Plan3D : mise en oeuvre et limites (v1.0.0)

Carte honnête entre le cahier des charges (`docs/SPEC.md`) et ce que fait réellement l'application livrée.
Les numéros d'exigences sont ceux du cahier des charges.

## 1. Fait et testé

| Domaine | Exigences | État |
|---|---|---|
| Projets, niveaux, pièces | EF-30 à EF-33 | Fait. Stockage JSON local (`PlanStore`), arborescence projet > niveau > pièce, duplication/renommage/suppression. |
| Vérifications préalables | EF-34, EF-35 | Fait. Capacité A/B/C/D affichée (Depth API, Raw Depth, capteur de profondeur), caméra demandée au moment du besoin, micro et localisation jamais demandés. |
| Capture ARCore | EF-21, EF-22, EF-37 à EF-42 | Partiel : session ARCore (Raw Depth 16 bits + image de confiance, plans, lumière, pose), distance médiane et taux de pixels fiables au centre de l'image, guidage en temps réel, pause/terminer/annuler, mini-carte, progression. |
| Moteur de guidage | EF-06, EF-08 à EF-11, EF-15 à EF-20 | Fait pour les règles G-01 à G-23 et l'anti-bavardage (tenue 2 s, hystérésis 1 s, voix espacée de 8 s), texte, voix TTS, signaux sonores, aucune vibration, jauge. |
| Capteurs | EF-110 à EF-119 | Partiel : inclinaison (gravité ARCore), détection de choc, collecte du nord magnétique (rotation vector + norme du champ, mesure tous les mètres, filtre et dispersion). Non fait : calibration « 8 », déclinaison `GeomagneticField`, nord géographique. |
| Couverture | EF-01 à EF-05 | Fait : tronçons de 25 cm, états non vu / partiel / validé (3 observations, 2 positions à 30 cm, incidence < 60°, jonctions bas/haut), progression, prochain tronçon, angles validés. |
| Nettoyage du plan 2D | EF-60 à EF-67 | Fait : alignement global, orthogonalisation, parallélisme, fusion colinéaire, segments < 10 cm, compensation de fermeture, traçabilité, propositions au-delà des seuils. |
| Éditeur 2D | EF-70 à EF-74 | Fait : sommets déplaçables, cote saisie (angles conservés), ouvertures (porte / fenêtre / baie), annuler/rétablir 50 niveaux. Non fait : magnétisme 45°, calque texte libre. |
| Assemblage | EF-80 à EF-82 | Non fait (reporté). |
| Visualisation 3D | EF-85, EF-86 | Fait : architectural (ouvertures percées) et maillage simplifié, orbite, zoom, vue dessus, maison de poupée. Non fait : mode visite, mesure libre 3D. |
| Exports | EF-90 à EF-99 | Fait : PDF, PNG absent (SVG vectoriel à la place), SVG, DXF, glTF/GLB, OBJ/MTL, JSON natif réimportable, CSV, `metre.json`, partage Android. Non fait : PNG 300 dpi, IFC. |
| Score et rapport | EF-100 à EF-103 | Fait : score sur 100 et libellé, rapport dans le PDF, contrôle d'échelle dans le rapport. Partiel : incertitude par cote non calculée. |
| Contrôle d'échelle | EF-130 à EF-134 | Partiel : saisie d'une cote mesurée comparée à la cote scannée (contrôle et statut), pas de détection automatique de feuille A4. |
| Métré | EF-150 à EF-153 | Fait : toutes les quantités, règle de déduction, exports `metre.json` (schéma du § 7.15) et CSV. Non fait : totaux multi-pièces dans l'interface (le calcul existe), EF-154 passerelle devis (format seulement), EF-155. |
| Points d'intérêt | EF-160 à EF-164 | Fait : épinglage dans l'éditeur, 12 types, hauteur, note, symbole sur le plan, comptage dans le métré. Non fait : photo jointe, capture pendant le scan. |
| Comparaison avant/après | EF-170 à EF-174 | Module de calcul livré et testé (recalage rotation/translation, différences significatives), pas encore d'écran dédié. |
| Vérification AR | EF-140 à EF-144 | Non fait. |
| Télémètre laser, baromètre, IA, sync LAN | EF-180 à EF-214 | Modules de calcul livrés et testés (baromètre, validation d'adresse privée, contrôle d'échelle) ; pas d'écran ni de transport Bluetooth/SFTP. |

## 2. Écarts techniques assumés

- **Relevé du contour** : ARCore fournit la pose et la profondeur ; le contour de la pièce est relevé en pointant chaque angle (bouton « Relever un angle », position ARCore projetée au sol), puis nettoyé. L'extraction entièrement automatique des murs par RANSAC/TSDF (EF-45 à EF-53) n'est pas implémentée en v1.0.0.
- **Reconstruction TSDF / Marching Cubes (C++ NDK)** : non implémentée. Le mode « maillage » de la vue 3D affiche une extrusion simplifiée du contour.
- **Stockage** : JSON dans le stockage privé, pas Room/SQLite. Le format natif du § 10.4 est respecté (export/réimport).
- **Permission INTERNET** : déclarée par le SDK ARCore (exigence Google) et utilisée par l'auto-update. Aucun autre appel réseau : le relevé, les calculs et les exports sont locaux.
- **PDF** : générateur PDF 1.4 écrit en Kotlin pur (polices Type1 standard, encodage WinAnsi pour les accents), sans dépendance.
- **Vue 3D** : moteur de projection et de tri maison en Compose Canvas, pas SceneView/Filament.
- **Mode dégradé (niveau C)** : la saisie manuelle des angles sur grille remplace le pointage ARCore, le guidage n'est pas actif dans ce mode.

## 3. Ce qui n'est pas dans la v1.0.0

Mode dégradé guidé avec test d'intersection, capture ciblée (EF-43), détection de passage de porte (EF-44), assemblage des pièces (EF-80 à EF-83), vérification en réalité augmentée (EF-140 à EF-144), télémètre laser Bluetooth (EF-180 à EF-185), proposition de niveau par baromètre (EF-190 à EF-194), IA embarquée LiteRT (EF-200 à EF-206), synchronisation réseau local (EF-210 à EF-214), reconnaissance du mobilier (EF-56, hors v1 par le cahier des charges).

## 4. Tests

- Tests unitaires JVM : 186 tests dans 15 classes (nettoyage du plan, métré, exports, guidage, couverture, capteurs, contrôle d'échelle, comparaison, réseau local, PDF, 3D, score, consignes directionnelles).
- Vérification de l'APK publié : `aapt2 dump badging`, `apksigner verify --print-certs`, extraction des classes pour prouver la présence du code livré.
- Parcours réel sur l'émulateur Android (Waydroid, sans ARCore) : création d'un projet, pièce de démonstration, éditeur, métré, exports, paramètres, auto-update.
- La capture ARCore elle-même (caméra, profondeur, suivi) ne peut pas être exercée sur un émulateur sans caméra AR : elle est compilée et relue, mais reste à valider sur un téléphone compatible.

## 5. Correctifs v1.0.1

- **Aperçu caméra** : `Session.setDisplayGeometry(rotation, largeur, hauteur)` est désormais transmise à ARCore à chaque changement de surface ou de rotation (sans elle, `transformCoordinates2d` ne peut pas mapper la texture caméra : écran noir). Géométrie GL suspendue/reprise avec le cycle de vie de l'activité. Erreurs de shader et de liaison journalisées ; si aucune image n'est dessinée après 5 s, l'écran affiche les dernières lignes de diagnostic `ar/`.
- **Flèches de guidage** : grosses flèches animées superposées à l'image (avancer, reculer, tourner à gauche/droite, se retourner, viser plus haut/bas) et balise projetée sur la prochaine zone à filmer ; texte de consigne en pastille au-dessus des boutons.
- **Bouton Terminer** : ouvre toujours une boîte de dialogue. Avec moins de 3 angles, il propose la saisie manuelle au lieu de ne rien faire (l'ancien message d'info était écrasé toutes les 100 ms par le moteur de guidage).

## 6. Correctifs v1.0.2

- **Flèches toujours visibles** : elles n'étaient calculées qu'à partir de 3 angles relevés (et disparaissaient si le suivi ARCore était ponctuellement perdu). Désormais une consigne de repli s'affiche dès le début du scan : messages du moteur (reculez, avancez, visez plus bas/haut), seuils de profondeur (trop près / trop loin), téléphone trop incliné, sinon « Avancez vers le coin suivant, puis « Relever un angle » ».
- Flèches agrandies avec liseré sombre pour rester lisibles sur un mur clair ; code de la consigne journalisé (Diag `consigne`).
- Réglages > « Aperçu des flèches de guidage » : écran de démonstration des 8 flèches (utile pour comprendre le guidage sans lancer un scan).
