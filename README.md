# Plan3D

Application Android de relevé de plans 2D et 3D par le téléphone (ARCore), 100 % locale.
Cahier des charges : [docs/SPEC.md](docs/SPEC.md). Notes de mise en oeuvre et limites : [docs/MISE_EN_OEUVRE.md](docs/MISE_EN_OEUVRE.md).

## Ce que fait l'application (v1.0.0)

- **Projets / niveaux / pièces** : arborescence logement > niveau > pièce, stockée en JSON dans le stockage privé de l'application.
- **Capture guidée ARCore** : caméra AR, suivi de mouvement, profondeur Raw Depth (distance médiane et taux de pixels fiables), plans détectés.
  - Moteur de guidage : règles G-01 à G-23 (suivi, vitesse, thermique, distance, mur uniforme, incidence, couverture des murs, angles, plafond, bouclage), anti-bavardage (tenue 2 s, hystérésis 1 s, voix espacée de 8 s), voix française (TTS), signaux sonores, aucune vibration pendant la capture.
  - Mini-carte de couverture (tronçons de 25 cm, états non vu / partiel / validé), jauge de progression, bulle de niveau.
  - Relevé des angles de la pièce (pose ARCore projetée au sol) puis calcul du contour.
- **Saisie manuelle** : contour pointé sur une grille (1 m / 0,5 m), utilisable sans ARCore (niveau D) ou pour corriger.
- **Nettoyage du plan 2D** : alignement global, orthogonalisation, parallélisme, fusion des segments colinéaires, suppression des segments < 10 cm, compensation de fermeture, traçabilité des corrections, propositions au-delà de 5 cm ou 3°.
- **Éditeur 2D** : déplacement des sommets, saisie d'une cote mesurée (recalcul à angles conservés + contrôle d'échelle), ajout d'ouvertures (porte, fenêtre, baie), épinglage de points d'intérêt, annuler/rétablir (50 niveaux), nettoyage.
- **Revue** : plan coté, surface, périmètre, hauteur, score de qualité sur 100 et ses composantes, nord et dispersion, contrôle d'échelle, avertissement légal.
- **Métré** : sol, plafond, murs bruts et nets, plinthes, périmètre, volume, ouvertures, points d'intérêt, règle de déduction des ouvertures, exports `metre.json` et CSV.
- **Exports** : PDF coté (cartouche, métré, rapport de relevé, avertissement), SVG, DXF, JSON natif (réimportable), CSV, glTF/GLB, OBJ + MTL, `metre.json`. Partage par le menu Android.
- **Vue 3D** : mode architectural (murs extrudés, ouvertures percées, sol, plafond) et maillage simplifié, caméra orbitale, vues dessus et maison de poupée.
- **Auto-update GitHub** : vérification horaire, téléchargement dans l'application, vérification SHA-256, installation guidée.

## Limites connues (v1.0.0)

Voir [docs/MISE_EN_OEUVRE.md](docs/MISE_EN_OEUVRE.md) pour le détail : ce qui est fait, ce qui est partiel, ce qui reste hors périmètre.

## Développement

```bash
export ANDROID_HOME=/opt/android-sdk
./gradlew testDebugUnitTest assembleRelease --no-daemon
```

- Kotlin 2.0.21, AGP 8.7.3, Compose Material 3, ARCore 1.58.0, minSdk 24.
- Signature : Fabrice Heuvrard (keystore `plan3d-release.keystore`, secrets GitHub `PLAN3D_*`).
- CI : tests unitaires, contrôle du nombre de tests, APK release signé, release roulante `latest` + `version.json`.
