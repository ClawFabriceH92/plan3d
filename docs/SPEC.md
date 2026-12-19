# Cahier des charges — Application Android de relevé de plans 2D et 3D par le téléphone

| Élément | Valeur |
|---|---|
| Nom de code | Plan3D (nom définitif à choisir) |
| Version du document | 1.1 (ajout des § 7.13 à 7.21 : contrôle d'échelle, vérification en réalité augmentée, métré, points d'intérêt, comparaison avant/après, télémètre laser, baromètre, IA embarquée, synchronisation locale) |
| Date | 19/12/2026 |
| Porteur du projet | Fabrice Heuvrard |
| Plateforme | Android (smartphones compatibles ARCore) |
| Statut | Document de cadrage, à valider avant développement |

---

## 0. Hypothèse de départ et conventions

**Hypothèse retenue** : l'application sert à relever des **espaces intérieurs** (une pièce, puis un logement complet pièce par pièce) avec la caméra du téléphone, et à produire :

1. un **plan 2D coté et propre** (murs droits, angles nets, portes, fenêtres, surfaces) ;
2. un **modèle 3D** de l'espace (version « architecturale » épurée et version « maillage texturé » brute) ;
3. pendant la capture, un **guidage en temps réel** qui dit à l'utilisateur quoi faire pour améliorer le plan : avancer, reculer, aller à gauche, à droite, tourner, viser plus haut ou plus bas, aller derrière un meuble, ralentir, revenir au point de départ, etc.

Le scan d'**objets isolés** (un meuble, une pièce mécanique) et le relevé de **façades extérieures** sont hors périmètre de la version 1 (voir § 15).

**Conventions du document**

- Priorités selon la méthode MoSCoW : **M** = indispensable (Must), **S** = important (Should), **C** = souhaitable (Could), **W** = pas dans cette version (Won't).
- Chaque exigence porte un identifiant (EF-xx pour les exigences fonctionnelles, ENF-xx pour les non fonctionnelles) afin de pouvoir la tracer en recette.
- Les **valeurs numériques de seuils** (distances, vitesses, pourcentages) sont des **valeurs initiales à calibrer** pendant le prototype. Elles ne sont pas des faits établis ; elles seront ajustées après les tests du § 12.
- Les **objectifs de précision** du § 8 sont des **cibles de recette**, pas des garanties. La précision réelle dépend du téléphone et de la pièce ; elle sera mesurée.

---

## 1. Objectifs

| N° | Objectif | Indicateur de réussite |
|---|---|---|
| O1 | Obtenir un plan 2D exploitable d'une pièce sans mètre ruban | Plan coté généré pour 100 % des pièces du jeu de test (§ 12) |
| O2 | Plan « propre » : lisible comme un plan d'architecte, sans traits tremblés | Murs droits, angles orthogonalisés quand ils le sont dans la réalité, aucun segment parasite < 10 cm |
| O3 | Guider l'utilisateur pour qu'un non-spécialiste réussisse son scan du premier coup | ≥ 80 % des testeurs novices obtiennent un plan « validé » au premier essai |
| O4 | Fonctionner entièrement hors ligne, sans envoi de données | Aucun appel réseau pendant capture, calcul et export (vérifié par analyse du trafic) |
| O5 | Exporter vers les outils courants | PDF, SVG, DXF, glTF/GLB, OBJ, JSON, CSV fonctionnels (§ 7.10) |

---

## 2. Contraintes techniques vérifiées (état de l'art au 19/12/2026)

Ces faits encadrent tout le reste du cahier des charges. Ils proviennent de la documentation officielle de Google (sources au § 16).

### 2.1 ARCore et la profondeur

- La **Depth API** d'ARCore produit des images de profondeur. Google annonce des estimations de 0 à 65 m, mais **les résultats les plus précis sont obtenus entre 0,5 m et environ 5 m** de la surface visée. → C'est la base de la règle de distance du guidage (§ 5.3).
- La profondeur est calculée principalement **par le mouvement** (« depth from motion ») : l'algorithme compare des images prises sous des angles différents pendant que l'utilisateur bouge. **Des données de profondeur valides n'existent qu'après que l'utilisateur a commencé à déplacer le téléphone.** → Le guidage doit faire bouger l'utilisateur, latéralement de préférence, et pas seulement pivoter sur place.
- Si le téléphone possède un **capteur temps de vol (ToF)**, ARCore fusionne automatiquement ses données ; cela donne de la profondeur même sans mouvement et améliore les surfaces peu texturées.
- **Les surfaces sans relief ni motif, comme les murs blancs, donnent une profondeur imprécise.** C'est la difficulté principale d'un relevé d'intérieur. → Règles de guidage dédiées (§ 5.3, message G-09).
- La **Raw Depth API** fournit une profondeur non lissée, plus précise mais ne couvrant pas tous les pixels, accompagnée d'une **image de confiance** (8 bits par pixel, 0 = confiance minimale, 255 = maximale). Google cite la reconstruction 3D et la mesure parmi ses usages, et son coût de calcul est environ la moitié de celui de la Depth API complète. → L'application utilise la **Raw Depth** pour la reconstruction et la confiance pour filtrer et pour piloter le guidage.
- La Depth API **n'est pas disponible sur tous les téléphones compatibles ARCore** et doit être activée explicitement. Selon Google, en novembre 2026, plus de 85 % des appareils actifs la prennent en charge. → Prévoir un mode dégradé (§ 7.2, EF-07).
- ARCore exige au minimum **Android 7.0** pour les appareils de la liste officielle, certains modèles demandant une version plus récente.

### 2.2 Plans et suivi

- ARCore détecte des **plans horizontaux orientés vers le haut** (sol, table), **horizontaux orientés vers le bas** (plafond) et **verticaux** (murs).
- Les plans verticaux sont **plus difficiles à détecter** : ils réfléchissent la lumière et sont souvent d'une seule couleur. ARCore s'appuie sur des points caractéristiques pour trouver les plans, donc un mur blanc sans texture peut ne pas être détecté correctement.
- Quand le suivi échoue, ARCore donne une raison (`TrackingFailureReason`) : `EXCESSIVE_MOTION` (mouvement trop rapide), `INSUFFICIENT_FEATURES` (scène sans détails), `INSUFFICIENT_LIGHT` (éclairage insuffisant, ou caméra désactivée dans les réglages sur Android 12 et plus), `CAMERA_UNAVAILABLE` (caméra utilisée par une autre application), `BAD_STATE` (problème interne). → Chaque raison a un message de guidage dédié (§ 9).

### 2.3 Rendu 3D

- **Sceneform** (ancienne bibliothèque 3D de Google) est **archivé depuis le 28/07/2020** et en lecture seule : **ne pas l'utiliser**.
- **SceneView** est une bibliothèque open source de 3D et de réalité augmentée pour Android, compatible Jetpack Compose et reposant sur Filament (moteur de rendu de Google) et ARCore. → Choix retenu pour la visualisation (§ 10).

### 2.4 Référence concurrente (pour situer l'ambition)

- Sur iPhone et iPad, Apple fournit **RoomPlan**, qui utilise la caméra **et le scanner LiDAR** pour produire un plan 3D d'une pièce avec ses dimensions et les types de meubles. **Il n'existe pas d'équivalent système sur Android**, et la plupart des téléphones Android n'ont pas de LiDAR : l'application doit donc compenser par un **guidage plus exigeant** et par un **post-traitement de « nettoyage » du plan** plus poussé.

### 2.5 Capteurs de mouvement et boussole

- **Le suivi d'ARCore utilise déjà l'accéléromètre et le gyroscope** : le suivi de mouvement combine les images de la caméra et les mesures de la centrale inertielle (IMU). Il s'agit d'odométrie visuelle-inertielle. → L'application **ne recalcule pas** la position à partir de l'accéléromètre (une double intégration dérive vite). Elle s'appuie sur la pose d'ARCore et n'utilise les capteurs bruts que pour les usages du § 5.7.
- La centrale inertielle rend la **gravité observable** : la verticale est connue, ce qui garantit des murs verticaux et un sol horizontal dans le modèle.
- **Google recommande d'éviter les vibrations (retour haptique) dans les applications AR**, car elles peuvent perturber l'estimation de la pose par ARCore. → **Aucune vibration pendant la capture** (§ 5.6).
- **La boussole (magnétomètre) est peu fiable en intérieur** : les matériaux du bâtiment (armatures métalliques, béton armé) déforment fortement le champ magnétique terrestre. Une étude citée par des chercheurs de Carnegie Mellon fait état d'**erreurs médianes de cap pouvant atteindre 17° en intérieur**, et parfois plus de 40°. → La boussole sert à **orienter le plan vers le nord et à aider l'assemblage des pièces**, avec contrôle de fiabilité. **Elle ne sert jamais à corriger les angles des murs** (§ 5.7).

### 2.6 Outils de test

- L'**API Recording & Playback** d'ARCore enregistre une session (vidéo, données des capteurs inertiels et métadonnées) dans un fichier MP4, puis la rejoue comme un flux caméra en direct. Google précise que les résultats peuvent différer légèrement entre l'enregistrement et chaque relecture. → Utilisée pour les tests de non-régression (§ 12).

---

## 3. Utilisateurs cibles et cas d'usage

| Profil | Besoin type | Niveau technique |
|---|---|---|
| Particulier | Plan de son logement pour un projet de travaux, d'ameublement ou de déménagement | Novice |
| Professionnel non géomètre (agent immobilier, artisan, décorateur, expert) | Plan rapide pour un devis, une annonce ou un rapport | Intermédiaire |
| Utilisateur avancé | Export DXF ou 3D pour retravailler dans un logiciel de DAO ou de 3D | Avancé |

**Avertissement à afficher dans l'application et sur chaque export** : les surfaces et cotes sont **indicatives**. Le relevé ne constitue **pas un mesurage au sens de la loi Carrez** ni un relevé de géomètre.

---

## 4. Parcours utilisateur (vue d'ensemble)

```
Accueil
 └─ Nouveau projet (ex. « Appartement Asnières »)
     └─ Nouveau niveau (ex. « RDC »)
         └─ Nouvelle pièce (ex. « Séjour »)
             1. Vérification préalable (compatibilité, lumière, permissions)
             2. Initialisation (balayage du sol)
             2b. Contrôle d'échelle avec une feuille A4 (§ 7.13)
             3. Capture guidée (murs, angles, ouvertures, plafond)
                + épinglage des points d'intérêt (§ 7.16)
             4. Bouclage (retour au point de départ)
             5. Calcul (reconstruction + nettoyage du plan)
             5b. Vérification : murs calculés superposés à la caméra (§ 7.14)
             6. Revue : plan 2D + 3D + score de qualité + zones à reprendre
                + métré (§ 7.15), cotes laser (§ 7.18)
                ├─ Reprendre une zone (capture ciblée)  → retour en 3
                ├─ Corriger à la main (éditeur 2D)
                └─ Valider la pièce
     └─ Assemblage des pièces en plan de niveau
     └─ Export (PDF, SVG, DXF, glTF/GLB, OBJ, JSON, CSV)
```

---

## 5. Le moteur de guidage (cœur de l'application)

Le moteur de guidage analyse en continu la capture et indique **une seule action à la fois**, la plus utile pour améliorer le plan. C'est la fonction qui distingue l'application ; elle est décrite en détail.

### 5.1 Données d'entrée du moteur (calculées à chaque image traitée)

| Signal | Source | Usage |
|---|---|---|
| État de suivi + raison d'échec | `Camera.getTrackingState()`, `getTrackingFailureReason()` | Messages de suivi perdu |
| Pose de la caméra (position + orientation) | `Camera.getPose()` | Direction des flèches, vitesse, couverture |
| Vitesse linéaire (m/s) et angulaire (°/s) | Dérivée des poses successives, lissée sur 0,5 s | Message « plus lentement » |
| Distance médiane à la surface visée (m) | Raw Depth, pixels de confiance ≥ seuil, zone centrale de l'image (40 % × 40 %) | Messages « reculez » / « approchez-vous » |
| Taux de pixels de profondeur fiables (%) | Image de confiance de la Raw Depth | Détection des murs uniformes |
| Luminosité moyenne | Estimation de lumière ARCore (`LightEstimate`) | Message « éclairage insuffisant » |
| Carte de couverture | Grille 2D du sol (cellules de 10 cm) + état de chaque segment de mur | Choix de la prochaine zone à filmer |
| Angle d'incidence sur la surface | Angle entre l'axe de visée et la normale du plan visé | Message « filmez plus de face » |
| Dérive estimée | Écart de position au retour sur une zone déjà vue | Message de bouclage |
| Température du téléphone | API Android d'état thermique | Pause préventive |
| Inclinaison du téléphone (tangage, roulis) | Vecteur gravité (accéléromètre, via ARCore et le capteur de gravité Android) | Consignes haut/bas, bulle de niveau (§ 5.7 A) |
| Accélération linéaire (chocs) | Capteur d'accélération linéaire Android | Alerte précoce G-06, rejet d'images floues (§ 5.7 B) |
| Cap magnétique + norme du champ + précision signalée | Capteur de rotation Android, magnétomètre | Orientation nord, contrôle de fiabilité (§ 5.7 C) |

### 5.2 La carte de couverture

- **EF-01 (M)** La pièce est représentée en vue de dessus par une grille du sol de cellules de 10 cm × 10 cm et par la liste des segments de murs détectés.
- **EF-02 (M)** Chaque segment de mur est découpé en tronçons de 25 cm. Chaque tronçon a un état :
  - **Non vu** (gris) : aucune donnée de profondeur fiable ;
  - **Partiel** (orange) : données présentes mais confiance moyenne < seuil, ou une seule direction d'observation ;
  - **Validé** (vert) : au moins N observations fiables (N = 3 par défaut) depuis au moins 2 positions séparées d'au moins 30 cm, avec un angle d'incidence < 60°.
- **EF-03 (M)** Un tronçon est validé sur toute sa hauteur utile : bas du mur (jonction avec le sol) **et** haut du mur (jonction avec le plafond). Les deux jonctions sont indispensables pour la hauteur sous plafond et pour les plinthes ou angles masqués.
- **EF-04 (M)** Chaque **angle** de la pièce (intersection de deux murs) est un objectif distinct : il est « validé » quand les deux murs adjacents sont validés sur au moins 50 cm de part et d'autre de l'angle.
- **EF-05 (M)** La mini-carte est affichée en permanence dans un coin de l'écran (vue de dessus, position et orientation de l'utilisateur sous forme de flèche, tronçons colorés).

### 5.3 Règles de guidage

**Principe de priorité.** À chaque instant, le moteur évalue toutes les règles ci-dessous dans l'ordre. **La première règle déclenchée est la seule affichée.** Les problèmes de suivi passent avant les problèmes de qualité, qui passent avant les consignes de couverture.

**Anti-bavardage (EF-06, M)**
- Un message reste affiché au moins **2 s**, sauf s'il est remplacé par un message de priorité supérieure.
- Un message ne disparaît que si sa condition est fausse pendant **1 s** continue (hystérésis), pour éviter le clignotement.
- Le même message vocal n'est pas répété plus d'une fois toutes les **8 s**.

**Tableau des règles (valeurs initiales à calibrer)**

| Priorité | Code | Condition de déclenchement | Consigne donnée |
|---|---|---|---|
| 1 | G-01 | Suivi perdu, raison `EXCESSIVE_MOTION` | « Plus lentement. Revenez doucement vers la dernière zone filmée. » |
| 1 | G-02 | Suivi perdu, raison `INSUFFICIENT_LIGHT` | « Pas assez de lumière : allumez la pièce ou ouvrez les volets. » |
| 1 | G-03 | Suivi perdu, raison `INSUFFICIENT_FEATURES` | « Rien de reconnaissable ici : visez une zone avec des objets, un angle ou une prise. » |
| 1 | G-04 | Suivi perdu, raison `CAMERA_UNAVAILABLE` | « La caméra est utilisée par une autre application. » |
| 1 | G-05 | Suivi perdu, raison `BAD_STATE` | « Problème technique. Le scan va redémarrer depuis la dernière étape sauvegardée. » |
| 2 | G-06 | Vitesse angulaire > 45 °/s ou vitesse linéaire > 0,6 m/s pendant > 0,3 s, **ou choc détecté par l'accéléromètre** (§ 5.7) | « Plus lentement. » + son grave |
| 2 | G-07 | Température : état thermique « sévère » ou plus | « Le téléphone chauffe : pause de 30 secondes recommandée. » |
| 3 | G-08 | Distance médiane à la surface visée < 0,5 m | « **Reculez** d'un pas. » + flèche vers l'arrière |
| 3 | G-09 | Taux de pixels fiables < 25 % alors que la surface visée est à moins de 5 m | « Ce mur est trop uniforme. Filmez-le **en biais** en incluant l'angle, le sol ou un objet posé contre lui. » |
| 3 | G-10 | Distance médiane à la surface visée > 5 m | « **Avancez** vers le mur. » + flèche vers l'avant |
| 3 | G-11 | Angle d'incidence > 60° sur le tronçon ciblé | « Mettez-vous **plus en face** du mur. » + flèche latérale |
| 3 | G-12 | L'utilisateur pivote sur place (déplacement < 10 cm en 3 s) alors que la profondeur n'est pas encore fiable | « **Décalez-vous d'un pas sur le côté** tout en visant le mur. » |
| 4 | G-13 | Tronçons « non vus » ou « partiels » restant sur le mur le plus proche | Flèche vers ce tronçon + « Filmez la partie **à gauche / à droite** du mur. » |
| 4 | G-14 | Jonction sol-mur non validée sur le tronçon ciblé | « Visez **plus bas**, jusqu'au sol. » |
| 4 | G-15 | Jonction mur-plafond non validée sur le tronçon ciblé | « Visez **plus haut**, jusqu'au plafond. » |
| 4 | G-16 | Angle de pièce non validé | Flèche vers l'angle + « Filmez cet **angle** en vous plaçant face à lui, à environ 2 m. » |
| 4 | G-17 | Zone masquée détectée (meuble entre l'utilisateur et le mur, cf. § 5.5) | « Le mur est caché par un meuble. **Passez derrière** ou filmez **par-dessus** le meuble. » |
| 4 | G-18 | Ouverture probable (porte ou fenêtre) non encore mesurée | « Filmez la **porte de face**, encadrement entier visible. » |
| 4 | G-23 | Téléphone pointé vers le sol (inclinaison mesurée par l'accéléromètre < −60° sous l'horizontale) pendant > 3 s, alors que des murs restent à filmer | « **Relevez le téléphone** vers les murs. » |
| 5 | G-22 | Mesure du nord impossible au point actuel (contrôle de fiabilité du § 5.7 non satisfait) | « Boussole perturbée ici : le nord sera mesuré à un autre endroit. » (message discret, sans voix) |
| 5 | G-19 | Tous les murs validés, bouclage pas encore fait | « **Revenez au point de départ** pour refermer le plan. » + flèche vers le point de départ |
| 5 | G-20 | Bouclage fait, plafond insuffisamment couvert | « Pour finir, visez le **plafond** en faisant le tour de la pièce. » |
| 6 | G-21 | Tout est validé | « Scan complet ! Vous pouvez terminer. » + son aigu double |

### 5.4 Calcul de la direction à indiquer (devant, derrière, gauche, droite, haut, bas, tourner)

- **EF-08 (M)** La **zone cible** est choisie ainsi :
  1. Parmi les objectifs non validés (tronçons, angles, ouvertures, jonctions), retenir ceux du mur le plus proche de l'utilisateur ;
  2. À défaut, l'objectif non validé le plus proche en distance de marche (distance euclidienne au sol en v1) ;
  3. Ne pas changer de cible tant que la cible courante n'est pas validée, ou que l'utilisateur ne s'en éloigne pas de plus de 3 m pendant plus de 5 s (stabilité).
- **EF-09 (M)** Pour la cible, le moteur calcule une **position de prise de vue recommandée** : à une distance de la surface comprise entre **1,5 et 3 m** (milieu de la plage optimale de 0,5 à 5 m), dans l'axe de la normale du mur, ± 30°.
- **EF-10 (M)** Le vecteur « position actuelle → position recommandée » est exprimé dans le repère de la caméra (ARCore suit la convention OpenGL : la caméra regarde vers −Z, +X à droite, +Y en haut). On en déduit :
  - composante avant/arrière dominante → **« Avancez »** / **« Reculez »** ;
  - composante latérale dominante → **« Décalez-vous à gauche / à droite »** ;
  - si la position est bonne mais la cible hors champ → **« Tournez à gauche / à droite »** (rotation autour de l'axe vertical) ou **« Visez plus haut / plus bas »** (inclinaison) ;
  - si la cible est **derrière** l'utilisateur (angle > 120° avec l'axe de visée) → **« Retournez-vous »**.
- **EF-11 (M)** Une composante n'est annoncée que si elle dépasse **0,3 m** en translation ou **15°** en rotation, pour éviter les micro-consignes.

### 5.5 Détection des zones masquées (meubles)

- **EF-12 (S)** Un tronçon de mur est « masqué » si, depuis au moins 3 positions différentes, la profondeur mesurée dans sa direction est inférieure d'au moins **30 cm** à la distance attendue du plan du mur. L'objet détecté est enregistré comme obstacle (boîte englobante).
- **EF-13 (S)** Le guidage propose alors une position recommandée **décalée latéralement ou en hauteur** pour voir le mur derrière l'obstacle (« passez derrière », « filmez par-dessus en levant le téléphone »).
- **EF-14 (S)** Si le mur reste invisible (meuble collé au mur), le moteur l'accepte comme **mur extrapolé** : il prolonge le plan du mur à partir des parties visibles et marque le tronçon en hachuré sur le plan (« caché, extrapolé »).

### 5.6 Modalités de restitution du guidage

- **EF-15 (M)** **Texte** en bandeau haut, 2 lignes maximum, police ≥ 18 sp, fort contraste.
- **EF-16 (M)** **Flèche 3D** en réalité augmentée, ancrée dans la scène, qui pointe vers la position recommandée ou la cible ; **zones à filmer surlignées** directement sur l'image (voile orange sur les tronçons partiels, contour gris sur les non vus).
- **EF-17 (M)** **Mini-carte** (EF-05) avec la cible clignotante.
- **EF-18 (S)** **Voix** (synthèse vocale Android, en français, désactivable) pour pouvoir filmer sans lire l'écran.
- **EF-19 (M)** **Aucune vibration pendant la capture**, puisque Google indique qu'elles peuvent perturber le suivi (§ 2.5). Elles sont remplacées par de **brefs signaux sonores** (désactivables) : son grave = alerte (trop vite), son aigu double = objectif validé. Les vibrations ne sont autorisées qu'en dehors de la session AR (écrans de revue, éditeur).
- **EF-20 (S)** **Jauge de progression** globale de la pièce (% d'objectifs validés).

### 5.7 Utilisation de l'accéléromètre, du gyroscope et de la boussole

**Rappel (§ 2.5)** : ARCore fusionne déjà caméra, accéléromètre et gyroscope pour calculer la position. L'application ne refait pas ce calcul. Elle exploite ces capteurs pour quatre usages complémentaires.

**A. Verticale et niveau (accéléromètre, via la gravité)**

- **EF-110 (M)** Le repère de la pièce a son axe vertical aligné sur la gravité fournie par ARCore. Les murs sont contraints à la verticale (tolérance ± 2°) lors de l'extraction du modèle (EF-51) ; un mur hors de cette tolérance est signalé comme « non vertical » (soupente, mur de doublage incliné) au lieu d'être redressé de force.
- **EF-111 (M)** **Inclinaison du téléphone** (tangage et roulis) calculée en continu à partir du vecteur gravité. Elle alimente :
  - les consignes « visez plus haut » / « visez plus bas » (G-14, G-15) et « relevez le téléphone » (G-23) ;
  - une **petite bulle de niveau** à l'écran pendant les phases où un cadrage droit compte (photo de face d'une porte, G-18).
- **EF-112 (S)** Contrôle de **planéité du sol** : si la pente du plan de sol détecté dépasse 1 % par rapport à l'horizontale, la pièce est marquée « sol en pente » dans le rapport. C'est une information, pas une correction.

**B. Détection des chocs et des gestes brusques (accéléromètre brut)**

- **EF-113 (M)** Lecture du capteur d'accélération linéaire Android (gravité retirée). Un pic au-delà d'un seuil (valeur initiale 4 m/s², à calibrer) déclenche G-06 avant même qu'ARCore ne perde le suivi, ce qui permet d'anticiper.
- **EF-114 (S)** Un choc détecté pendant l'acquisition d'une image clé fait **rejeter cette image** de la reconstruction (image probablement floue).

**C. Orientation du plan vers le nord (boussole)**

- **EF-115 (M)** Le cap magnétique est lu via le capteur de rotation Android combinant magnétomètre, accéléromètre et gyroscope. Il est converti dans le repère ARCore : à chaque mesure, on enregistre le couple (cap magnétique du téléphone ; orientation du téléphone dans le repère de la pièce). La différence donne l'**angle entre l'axe X de la pièce et le nord magnétique**.
- **EF-116 (M)** **Contrôle de fiabilité**, puisque la boussole est perturbée en intérieur (§ 2.5) :
  - les mesures sont prises **automatiquement en au moins 5 points de la pièce** distants d'au moins 1 m (pendant la capture normale, sans action de l'utilisateur) ;
  - on rejette les mesures où la **norme du champ magnétique** s'écarte de plus de 15 % de la médiane des mesures de la pièce (signe d'une perturbation locale : radiateur, enceinte, poutre métallique) ;
  - on rejette les mesures pour lesquelles Android signale une précision du capteur faible ou non fiable ;
  - l'orientation retenue est la **moyenne circulaire** des mesures restantes. On calcule leur dispersion (écart-type circulaire) ;
  - si la dispersion dépasse **10°** (valeur initiale à calibrer), le nord est affiché « **approximatif** » ; si moins de 3 mesures sont valides, le nord est déclaré « **indisponible** » (G-22) et l'utilisateur peut le saisir à la main dans l'éditeur.
- **EF-117 (S)** Si Android signale une précision faible, l'application propose **avant la capture** la calibration habituelle (mouvement en « 8 » du téléphone), avec une animation.
- **EF-118 (M)** **Nord magnétique ou nord géographique** : par défaut, le plan indique le **nord magnétique**. L'application ne demande pas la permission de localisation (EF-35). Pour obtenir le nord géographique, l'utilisateur peut saisir la commune ou des coordonnées ; l'application calcule alors la déclinaison magnétique avec le modèle intégré à Android (classe `GeomagneticField`), entièrement hors ligne.
- **EF-119 (M)** La boussole **ne modifie jamais la géométrie** de la pièce (angles, longueurs) : seule la pose ARCore fait foi pour la forme. La boussole ne donne que l'orientation globale du dessin.
- **EF-120 (M)** Sur le plan 2D et dans le PDF : **flèche du nord** avec la mention « N magnétique » ou « N géographique », et « approximatif » le cas échéant, plus la valeur de la dispersion dans le rapport de relevé (EF-103). Option d'affichage : plan orienté nord en haut, ou plan calé sur les murs (EF-62) avec la flèche nord en rotation.

**D. Aide à l'assemblage des pièces (boussole + gyroscope)**

- **EF-121 (S)** Quand deux pièces ont été scannées dans des **sessions séparées**, leur orientation au nord fiable sert de **première estimation de rotation** pour les assembler (EF-80). L'accrochage par les portes communes affine ensuite la position. Si les deux orientations « fiables » diffèrent de plus de 10° de l'orientation obtenue par les portes, l'application le signale et c'est l'accrochage par les portes qui l'emporte.
- **EF-122 (S)** Pour un logement entier, le nord calculé pour chaque pièce est comparé : les pièces dont le nord s'écarte de plus de 15° de la médiane du logement sont signalées (pièce probablement perturbée magnétiquement). Le logement utilise alors la médiane des pièces fiables.

**E. Ce que l'application ne fait pas avec ces capteurs (et pourquoi)**

- Elle ne calcule pas les distances par double intégration de l'accéléromètre (dérive rapide ; ARCore fait mieux en combinant caméra et IMU).
- Elle ne corrige pas les angles entre murs avec la boussole (erreurs de cap en intérieur trop importantes, § 2.5).
- Elle ne fait pas vibrer le téléphone pendant la capture (§ 2.5).

---

## 6. Données produites par la capture

- **EF-21 (M)** Pour chaque image clé retenue : pose de la caméra, paramètres intrinsèques, image couleur (JPEG, 1 image clé tous les 15 cm de déplacement ou 10° de rotation), image Raw Depth 16 bits et image de confiance 8 bits.
- **EF-22 (M)** Les plans ARCore détectés (type, polygone, pose) et les points caractéristiques.
- **EF-23 (S)** Option « enregistrer la session » via l'API Recording & Playback (MP4) pour pouvoir **recalculer** la pièce plus tard avec un algorithme amélioré, et pour le support.
- **EF-24 (M)** Sauvegarde incrémentale toutes les 10 s : un arrêt brutal (appel entrant, batterie) ne fait pas perdre plus de 10 s de capture.

---

## 7. Exigences fonctionnelles détaillées

### 7.1 Gestion des projets

- **EF-30 (M)** Arborescence : **Projet** (logement, bâtiment) > **Niveau** (RDC, R+1…) > **Pièce**.
- **EF-31 (M)** Pour chaque pièce : nom, type (séjour, chambre, cuisine, SdB, WC, couloir, autre), date du relevé, téléphone utilisé, score de qualité.
- **EF-32 (M)** Dupliquer, renommer, supprimer (avec confirmation) un projet ou une pièce.
- **EF-33 (S)** Notes texte et photos rattachées à une pièce ou à un point précis du plan (épinglées).

### 7.2 Vérifications préalables

- **EF-34 (M)** Au premier lancement : vérifier la compatibilité ARCore, la prise en charge de la Depth API et de la Raw Depth, puis la présence d'un capteur ToF. Afficher le **niveau de capacité** du téléphone :
  - **Niveau A** : Raw Depth + ToF → précision maximale attendue ;
  - **Niveau B** : Raw Depth sans ToF (profondeur par le mouvement) → précision bonne, guidage plus exigeant sur les murs uniformes ;
  - **Niveau C** : ARCore sans Depth API → **mode dégradé** (EF-07) ;
  - **Niveau D** : pas d'ARCore → l'application l'indique clairement et propose seulement la saisie manuelle du plan.
- **EF-07 (M)** **Mode dégradé (niveau C)** : l'utilisateur pointe et touche chaque angle au sol (comme une application de mesure classique, par test d'intersection avec le plan du sol détecté). Le moteur de guidage reste actif (suivi, lumière, vitesse, ordre des angles), sans maillage 3D texturé. Le plan 2D et le modèle 3D « architectural » (murs extrudés) restent produits.
- **EF-35 (M)** Permissions demandées au moment du besoin, avec une explication : caméra (obligatoire) ; micro (**jamais** demandé) ; localisation (**jamais** demandée).
- **EF-36 (M)** Écran de conseils avant le premier scan (30 s maximum, passable) : allumer la lumière, ouvrir les portes intérieures, tenir le téléphone à deux mains, avancer lentement, ne pas filmer un miroir de face.

### 7.3 Initialisation

- **EF-37 (M)** Étape « Balayez le sol » jusqu'à détection d'un plan horizontal vers le haut d'au moins 1 m² ; cette surface fixe le **niveau du sol** (référence Z = 0) et l'orientation du repère de la pièce.
- **EF-38 (M)** Le **point de départ** est enregistré (ancre ARCore) et matérialisé à l'écran par un repère au sol ; il sert au bouclage (G-19).
- **EF-39 (S)** Proposer à l'utilisateur de partir d'un **angle de la pièce** (meilleure qualité de bouclage), avec la consigne « Placez-vous dans un angle, dos au mur ».

### 7.4 Capture guidée

- **EF-40 (M)** Le moteur du § 5 est actif pendant toute la capture.
- **EF-41 (M)** Boutons : Pause / Reprendre, Terminer, Annuler. « Terminer » est possible à tout moment, mais si des objectifs ne sont pas validés, un avertissement liste ce qui manque (« 2 angles et 1 porte non relevés »).
- **EF-42 (M)** Aperçu temps réel du maillage en cours de construction, superposé à l'image (couleur selon la confiance), désactivable.
- **EF-43 (S)** **Capture ciblée** : depuis l'écran de revue, l'utilisateur touche une zone rouge ou orange du plan ; l'application relance la capture en se recalant sur la pièce déjà scannée (relocalisation sur le nuage de points existant), et le guidage ne vise que cette zone.
- **EF-44 (C)** Détection automatique du passage par une porte vers une autre pièce, avec proposition « Vous entrez dans une nouvelle pièce : la scanner à la suite ? ».

### 7.5 Reconstruction 3D

- **EF-45 (M)** Fusion volumétrique **TSDF** (fonction de distance signée tronquée) des images Raw Depth filtrées par confiance (pixels de confiance < seuil ignorés ; seuil initial 128/255), à partir des poses ARCore. Taille de voxel initiale : **2 cm** (paramétrable entre 1 et 4 cm), troncature 4 fois la taille de voxel.
- **EF-46 (M)** Extraction du maillage par **Marching Cubes**, puis simplification (décimation) pour viser moins de 300 000 triangles par pièce, avec texture issue des images clés.
- **EF-47 (S)** Mise à jour incrémentale du maillage pendant la capture (blocs de voxels modifiés seulement), pour l'aperçu temps réel (EF-42).
- **EF-48 (M)** Le calcul final (après « Terminer ») tourne en tâche de fond avec une barre de progression ; durée cible < 60 s pour une pièce de 20 m² sur un téléphone de niveau A ou B haut de gamme.

### 7.6 Extraction du modèle « architectural »

À partir du maillage et des plans ARCore, l'application construit un modèle structuré : sol, plafond, murs, ouvertures.

- **EF-50 (M)** **Sol et plafond** : plans horizontaux dominants (ARCore + ajustement RANSAC sur le maillage). Hauteur sous plafond = distance sol-plafond, mesurée en plusieurs points ; si l'écart dépasse 3 cm, le plafond est signalé comme non plan (pente, poutre, soupente).
- **EF-51 (M)** **Murs** : détection des plans verticaux par RANSAC sur le maillage (normales horizontales ± 5°), fusion avec les plans verticaux ARCore, regroupement des plans coplanaires (écart angulaire < 3°, écart de distance < 3 cm).
- **EF-52 (M)** **Contour au sol** : intersection des plans de murs avec le plan du sol → polygone fermé. Les murs non vus entre deux murs vus sont **prolongés** jusqu'à leur intersection, et le segment est marqué « extrapolé ».
- **EF-53 (M)** **Ouvertures** : une zone du plan d'un mur sans surface sur une région rectangulaire est candidate :
  - touche le sol, hauteur entre 1,90 m et 2,30 m, largeur entre 0,60 m et 1,60 m → **porte** ;
  - ne touche pas le sol, avec un appui (allège) entre 0,40 m et 1,40 m → **fenêtre** ;
  - touche le sol et hauteur > 2,00 m, largeur > 1,60 m → **baie / porte-fenêtre** ;
  - sinon → **ouverture** générique, à qualifier par l'utilisateur.
  Ces fourchettes sont des **heuristiques** à ajuster en test.
- **EF-54 (S)** Détection des **vitres et miroirs** : surfaces où la profondeur est incohérente (profondeur « derrière » le plan du mur) → la zone est marquée « surface réfléchissante » et exclue du calcul du mur.
- **EF-55 (C)** Détection des éléments fixes : radiateurs, poteaux, cheminée, marches (boîtes englobantes).
- **EF-56 (W)** Reconnaissance du mobilier par intelligence artificielle : hors v1.

### 7.7 Plan 2D « propre » (règles de nettoyage)

Le plan brut est toujours un peu tordu. Les règles suivantes le rendent lisible, **sans fausser les cotes**.

- **EF-60 (M)** **Orthogonalisation** : si deux murs adjacents forment un angle compris entre 87° et 93°, l'angle est forcé à 90°. Le réglage est paramétrable (tolérance de 0 à 5°, 3° par défaut) et peut être désactivé pour les pièces réellement biaisées.
- **EF-61 (M)** **Parallélisme** : murs dont l'orientation diffère de moins de 3° → rendus parallèles.
- **EF-62 (M)** **Alignement global** : l'orientation dominante de la pièce est calée sur les axes du dessin (murs horizontaux et verticaux à l'écran).
- **EF-63 (M)** **Fusion des segments colinéaires** et **suppression des segments < 10 cm** (artefacts).
- **EF-64 (M)** **Fermeture du polygone** : écart résiduel au bouclage réparti sur l'ensemble des segments (compensation), jamais concentré sur un seul mur.
- **EF-65 (M)** **Traçabilité** : chaque correction automatique est enregistrée (avant/après, en cm et en degrés). Si une correction dépasse **5 cm** sur une cote ou **3°** sur un angle, elle n'est pas appliquée automatiquement : elle est proposée à l'utilisateur.
- **EF-66 (M)** **Représentation graphique normalisée** :
  - murs en trait épais (épaisseur affichée : 10 cm par défaut pour les murs extérieurs de la pièce, ou épaisseur réelle mesurée entre deux pièces assemblées, EF-81) ;
  - portes : symbole d'arc de débattement (sens d'ouverture choisi par l'utilisateur, défaut vers l'intérieur) ;
  - fenêtres : double trait dans l'épaisseur du mur ;
  - cotes : longueur intérieure de chaque mur, en cm, arrondie au cm ; cotes des ouvertures (largeur, et hauteur ou allège en info-bulle) ;
  - surface au sol de la pièce (m², 2 décimales), périmètre (m), hauteur sous plafond (m) ;
  - tronçons extrapolés en pointillés, zones masquées hachurées.
- **EF-67 (M)** Échelle graphique et **flèche du nord** (EF-120) ; mise en page imprimable au 1/50 ou au 1/100.

### 7.8 Éditeur 2D (correction manuelle)

- **EF-70 (M)** Déplacer un sommet, déplacer un mur parallèlement à lui-même, ajouter ou supprimer un sommet.
- **EF-71 (M)** **Saisir une cote mesurée** : l'utilisateur touche un mur et tape la valeur relevée au mètre ou au télémètre laser ; le plan se recalcule en conservant les angles. L'écart avec la valeur scannée est affiché et enregistré (utile pour mesurer la précision réelle).
- **EF-72 (M)** Ajouter, modifier ou supprimer une porte, une fenêtre ou une ouverture (type, largeur, hauteur, allège, sens d'ouverture).
- **EF-73 (M)** Annuler / rétablir (50 niveaux minimum).
- **EF-74 (S)** Magnétisme (angles à 90° et 45°, alignement sur les autres murs).
- **EF-75 (S)** Calque de texte libre (étiquettes).

### 7.9 Assemblage des pièces

- **EF-80 (M)** Assembler les pièces d'un même niveau : glisser-déposer et rotation, avec **accrochage automatique** des portes communes (une porte de la pièce A face à une porte de même largeur, ± 5 cm, dans la pièce B).
- **EF-81 (S)** Si deux pièces sont scannées dans une **même session continue** (EF-44), leur position relative vient directement du suivi ARCore : l'épaisseur du mur mitoyen est alors **mesurée** et non supposée.
- **EF-82 (S)** Calcul de la surface totale du niveau (somme des pièces) et affichage des écarts de fermeture entre pièces.
- **EF-83 (C)** Plusieurs niveaux superposés (empilement par hauteur sous plafond + épaisseur de plancher saisie).

### 7.10 Visualisation 3D

- **EF-85 (M)** Deux modes : **Architectural** (murs extrudés à partir du plan 2D propre, ouvertures percées, couleurs neutres) et **Maillage texturé** (reconstruction brute).
- **EF-86 (M)** Navigation tactile : orbite, zoom, panoramique ; vue de dessus ; vue « maison de poupée » (plafond masqué).
- **EF-87 (S)** Mode « visite » à hauteur d'œil.
- **EF-88 (S)** Mesure libre en 3D (toucher deux points → distance).

### 7.11 Exports

| ID | Format | Contenu | Priorité |
|---|---|---|---|
| EF-90 | **PDF** | Plan 2D coté par pièce et par niveau, cartouche (projet, date, échelle, avertissement « cotes indicatives »), tableau des surfaces, A4 ou A3, 1/50 ou 1/100 | M |
| EF-91 | **PNG** | Image du plan 2D (300 dpi) | M |
| EF-92 | **SVG** | Plan 2D vectoriel, calques séparés (murs, ouvertures, cotes, textes) | M |
| EF-93 | **DXF** | Plan 2D pour logiciels de DAO, en mètres, calques nommés (MURS, PORTES, FENETRES, COTES, TEXTES) | S |
| EF-94 | **glTF / GLB** | Modèle 3D (architectural et/ou maillage texturé) | M |
| EF-95 | **OBJ + MTL** | Modèle 3D, maillage texturé | S |
| EF-96 | **JSON** | Modèle natif complet (géométrie, ouvertures, métadonnées, historique des corrections), réimportable | M |
| EF-97 | **CSV** | Tableau des pièces : nom, surface, périmètre, hauteur, nombre d'ouvertures | M |
| EF-98 | **IFC** | Format BIM | W (v2) |

- **EF-99 (M)** Partage par le menu de partage Android (aucun service en ligne propre à l'application).

### 7.12 Score de qualité et rapport

- **EF-100 (M)** Score de qualité par pièce sur 100, composé de : % de tronçons validés (40 %), % d'angles validés (20 %), confiance moyenne de la profondeur (15 %), écart de bouclage (15 %), part de murs extrapolés (10 %, en négatif).
- **EF-101 (M)** Libellé : ≥ 85 « Excellent », 70 à 84 « Bon », 50 à 69 « À compléter », < 50 « Insuffisant ». Un plan « Insuffisant » ne peut pas être exporté en PDF sans confirmation.
- **EF-102 (S)** **Incertitude estimée** par cote (± cm), affichée en info-bulle, calculée à partir de l'écart-type des points du mur autour du plan ajusté et de l'écart de bouclage.
- **EF-103 (S)** Rapport de relevé (une page dans le PDF) : téléphone, niveau de capacité, durée du scan, score, liste des corrections automatiques et manuelles.

### 7.13 Contrôle d'échelle avec une feuille A4

But : vérifier **avant le scan** que le téléphone mesure juste, en mesurant un objet de taille connue. Une feuille A4 mesure 210 × 297 mm et se trouve partout.

- **EF-130 (S)** Après l'initialisation (EF-37), l'application propose « Posez une feuille A4 à plat au sol, dans la lumière, puis visez-la ». L'étape est recommandée et peut être passée.
- **EF-131 (S)** **Détection automatique** de la feuille : recherche d'un quadrilatère clair sur le plan du sol (détection de contours dans l'image caméra), puis projection de ses 4 coins sur le plan du sol par test d'intersection ARCore. **Solution de repli** : l'utilisateur touche les 4 coins à l'écran.
- **EF-132 (S)** Calcul des deux côtés et des deux diagonales mesurés, comparés aux valeurs théoriques (210 mm, 297 mm et diagonale de 363,7 mm). Résultat :
  - écart ≤ 1 % → « Échelle correcte » ;
  - 1 % < écart ≤ 3 % → « Échelle approximative » : le scan reste possible, l'écart est noté dans le rapport ;
  - écart > 3 % → « Le téléphone mesure mal ici » : refaire l'initialisation en bougeant davantage, ou changer d'endroit. Le scan reste possible après confirmation.
  (Seuils initiaux à calibrer.)
- **EF-133 (S)** **Variante** : à la place de la feuille A4, l'utilisateur peut saisir une longueur mesurée au mètre ou au laser entre deux points qu'il touche à l'écran (par exemple la largeur d'une porte).
- **EF-134 (S)** L'écart mesuré alimente l'incertitude affichée sur les cotes (EF-102) et le rapport de relevé (EF-103).
- **EF-135 (C)** Option avancée « appliquer une correction d'échelle » : multiplie toutes les longueurs de la pièce par le facteur mesuré. Elle est **désactivée par défaut**, car un écart local sur une feuille ne prouve pas que toute la pièce est faussée dans la même proportion ; l'utilisateur doit la confirmer.

### 7.14 Vérification en réalité augmentée (plan superposé à la caméra)

But : voir immédiatement si le plan calculé colle à la réalité, avant de quitter la pièce.

- **EF-140 (S)** Après « Terminer », la session ARCore **reste active** pendant le calcul (en arrière-plan) ; si le suivi est perdu, l'application se recale sur la pièce déjà scannée (relocalisation, comme pour EF-43).
- **EF-141 (S)** Une fois le calcul terminé, le bouton « Vérifier sur place » affiche en **filaire** par-dessus l'image caméra : arêtes des murs, contour du sol, jonctions avec le plafond, encadrements des ouvertures.
- **EF-142 (S)** Chaque mur est **coloré selon l'écart** entre le mur calculé et la profondeur mesurée en direct (médiane des écarts sur les pixels de confiance élevée) : vert ≤ 2 cm, orange de 2 à 5 cm, rouge > 5 cm (seuils initiaux à calibrer).
- **EF-143 (S)** Toucher un mur orange ou rouge lance directement la **capture ciblée** de ce mur (EF-43), puis le recalcul.
- **EF-144 (C)** Les cotes s'affichent sur les murs en réalité augmentée, pour comparer avec un mètre ruban sur place.

### 7.15 Métré automatique

But : obtenir les quantités utiles pour un devis de travaux.

- **EF-150 (S)** Pour chaque pièce, calcul de :

  | Quantité | Définition retenue | Unité |
  |---|---|---|
  | Surface de sol | Surface du polygone du plan propre | m² |
  | Surface de plafond | Égale à la surface de sol si le plafond est plan (EF-50) ; sinon surface du maillage du plafond | m² |
  | Surface de murs brute | Somme, pour chaque mur, de sa longueur × sa hauteur | m² |
  | Surface de murs nette | Surface brute − surfaces des ouvertures déduites (EF-151) | m² |
  | Linéaire de plinthes | Périmètre − largeurs des ouvertures qui touchent le sol | m |
  | Périmètre | Longueur totale des murs | m |
  | Volume | Surface de sol × hauteur moyenne sous plafond | m³ |
  | Ouvertures | Nombre et dimensions des portes, fenêtres, baies | u, m |

- **EF-151 (S)** Règle de déduction des ouvertures **paramétrable** : toutes déduites (par défaut), ou seulement celles dont la surface dépasse un seuil saisi par l'utilisateur, pour s'adapter aux habitudes de métré de chaque métier.
- **EF-152 (S)** Totaux par niveau et par projet ; sélection libre de pièces pour un sous-total (ex. « peinture chambres seulement »).
- **EF-153 (S)** Exports : tableau dans le PDF, CSV, et fichier **`metre.json`** à format documenté (schéma JSON publié avec l'application, unités explicites, version du format).
- **EF-154 (S)** **Passerelle vers l'application de devis pour artisans** (projet distinct du porteur) : le fichier `metre.json` est conçu comme format d'échange entre les deux applications. Il est envoyé par le menu de partage Android ; si l'application de devis est installée, elle apparaît comme destination. Le schéma est défini en commun dans les deux cahiers des charges.
- **EF-155 (C)** Prise en compte des points d'intérêt dans le métré (nombre de prises, d'interrupteurs, de radiateurs, § 7.16).

Extrait du format `metre.json` :

```json
{
  "format": "plan3d-metre",
  "version": 1,
  "unites": { "longueur": "m", "surface": "m2", "volume": "m3" },
  "projet": "Appartement",
  "regle_deduction_ouvertures": { "mode": "toutes" },
  "pieces": [{
    "nom": "Séjour", "niveau": "RDC",
    "sol_m2": 21.37, "plafond_m2": 21.37,
    "murs_brut_m2": 46.87, "murs_net_m2": 43.56,
    "plinthes_m": 17.77, "perimetre_m": 18.60, "volume_m3": 53.85,
    "ouvertures": [
      { "type": "porte", "largeur_m": 0.83, "hauteur_m": 2.04 },
      { "type": "fenetre", "largeur_m": 1.20, "hauteur_m": 1.35, "allege_m": 0.95 }
    ],
    "points_interet": { "prise": 6, "interrupteur": 2, "radiateur": 1 },
    "incertitude_relative_pct": 3
  }]
}
```

### 7.16 Points d'intérêt épinglés

But : repérer sur le plan les éléments utiles pour des travaux ou un état des lieux.

- **EF-160 (S)** Types prédéfinis : prise électrique, interrupteur, prise réseau/TV, radiateur, tableau électrique, compteur (eau, électricité, gaz), arrivée ou évacuation d'eau, robinet d'arrêt, détecteur de fumée, point lumineux, défaut (fissure, tache, humidité), autre (texte libre).
- **EF-161 (S)** **Pendant la capture** : bouton « Épingler » ; l'utilisateur vise l'élément avec le réticule central ; la position 3D est obtenue par test d'intersection sur la profondeur ARCore. Une photo est prise automatiquement à ce moment. Le guidage est mis en pause pendant l'épinglage (2 s maximum).
- **EF-162 (S)** **Après la capture** : ajout possible en touchant le plan 2D ou le modèle 3D, photo facultative depuis la galerie de l'application.
- **EF-163 (S)** Attributs : type, position, mur de rattachement, **hauteur par rapport au sol** (calculée), photo(s), note, date.
- **EF-164 (S)** Représentation : symbole normalisé par type sur le plan 2D, légende dans le PDF, liste des points avec vignettes photo en annexe du PDF, calque `POINTS` dans le DXF et le SVG, entrées dans le JSON et le CSV.
- **EF-165 (C)** Mode « état des lieux » : liste des défauts avec photo, pièce, mur et note, exportée en PDF séparé.

### 7.17 Comparaison avant/après

But : rescanner une pièce plus tard (après travaux, en fin de bail) et voir ce qui a changé.

- **EF-170 (C)** L'utilisateur choisit deux relevés de la même pièce (ou crée un nouveau relevé « à comparer avec » un ancien).
- **EF-171 (C)** **Recalage automatique** des deux plans : recherche de la rotation et de la translation qui superposent au mieux les segments de murs (balayage des rotations, puis ajustement fin par moindres carrés sur les lignes de murs). **Repli** : l'utilisateur désigne 3 angles correspondants dans chaque plan.
- **EF-172 (C)** Différences détectées et listées : mur déplacé (écart > 3 cm), mur ajouté ou supprimé, ouverture ajoutée, supprimée ou redimensionnée (écart > 3 cm), variation de surface, de hauteur, points d'intérêt ajoutés ou supprimés.
- **EF-173 (C)** Une différence plus petite que l'**incertitude combinée** des deux relevés (EF-102) est signalée « non significative », pour ne pas présenter un bruit de mesure comme un changement réel.
- **EF-174 (C)** Affichage superposé : ancien plan en gris, nouveau en bleu, éléments supprimés en rouge, ajoutés en vert ; export d'un PDF comparatif.

### 7.18 Télémètre laser Bluetooth

But : remplacer une cote scannée par une cote mesurée au laser, plus précise.

- **EF-180 (C)** Connexion en **Bluetooth Low Energy** à un télémètre laser compatible. Les permissions Bluetooth ne sont demandées qu'au moment où l'utilisateur active la fonction.
- **EF-181 (C)** Architecture par **adaptateurs** : un module par famille de télémètres. **Aucune compatibilité n'est promise à l'avance** : la liste des modèles pris en charge sera établie pendant le développement, selon que le fabricant documente son protocole ou fournit un kit de développement dont la licence permet l'usage. À vérifier modèle par modèle.
- **EF-182 (C)** **Mesure guidée** : l'application met un mur en surbrillance et affiche « Mesurez ce mur d'angle à angle avec le laser ». La valeur reçue est attribuée à ce mur. (L'application ne sait pas où vise le laser, qui est un appareil séparé : c'est donc l'utilisateur qui désigne le mur, jamais une attribution automatique.)
- **EF-183 (C)** Dans l'éditeur, la saisie de cote (EF-71) accepte une valeur reçue du laser à la place d'une valeur tapée.
- **EF-184 (C)** Une cote laser est marquée « mesure laser » sur le plan et dans le JSON. Son incertitude est celle déclarée pour l'appareil (saisie par l'utilisateur, 2 mm par défaut). Les autres cotes sont recalculées en conservant les angles (EF-71).
- **EF-185 (C)** **Contrôle de cohérence** : si plusieurs cotes laser rendent le polygone impossible à fermer (écart de fermeture > 2 cm), l'application le signale et indique la cote la plus probablement fausse (celle dont l'écart à la valeur scannée est le plus grand).

### 7.19 Changement d'étage détecté par le baromètre (expérimental)

But : aider à classer les pièces par niveau dans une maison à étages. **Fonction expérimentale, à valider en lot de test.**

- **EF-190 (C)** Active uniquement si le téléphone possède un capteur de pression.
- **EF-191 (C)** L'application n'utilise **que des différences de pression relatives** mesurées à peu de temps d'intervalle, jamais la pression absolue. Des travaux de recherche ont montré que la pression absolue est un mauvais indicateur de l'étage, alors que la différence de pression entre deux niveaux est exploitable.
- **EF-192 (C)** La pression est enregistrée au début et à la fin de chaque relevé de pièce. Quand l'utilisateur commence une nouvelle pièce, l'application compare avec la pièce précédente et **propose** le niveau (« même niveau », « un niveau au-dessus », « un niveau en dessous »). **L'utilisateur confirme toujours** ; aucune affectation automatique sans validation.
- **EF-193 (C)** Les variations lentes (météo, ventilation) sont compensées en comparant uniquement des mesures séparées de moins de 10 minutes (valeur initiale à calibrer) ; au-delà, la proposition n'est pas faite.
- **EF-194 (C)** La pression ne sert **jamais** à calculer une hauteur dans le modèle 3D (la hauteur entre niveaux reste saisie ou mesurée).

### 7.20 Détection des points d'intérêt par IA embarquée

But : proposer automatiquement les prises, interrupteurs, radiateurs, etc., que l'utilisateur n'a plus qu'à valider.

- **EF-200 (C)** Moteur d'inférence **LiteRT** (anciennement TensorFlow Lite), qui exécute les modèles entièrement sur le téléphone.
- **EF-201 (C)** Modèle de détection d'objets entraîné sur les classes du § 7.16 (prise, interrupteur, prise réseau/TV, radiateur, tableau électrique, compteur, détecteur de fumée, point lumineux) et, en aide, sur les encadrements de portes et de fenêtres (pour conforter EF-53).
- **EF-202 (C)** Exécution sur les **images clés seulement** (EF-21), en tâche de fond, jamais sur chaque image, pour ne pas dégrader le suivi ni le guidage (ENF-03, ENF-04).
- **EF-203 (C)** Chaque détection est positionnée en 3D (profondeur au centre de la boîte détectée) et regroupée si elle est vue sur plusieurs images (fusion des détections distantes de moins de 10 cm).
- **EF-204 (C)** Les détections apparaissent comme **points « proposés »** (symbole en pointillés) ; elles ne deviennent des points d'intérêt qu'après validation par l'utilisateur (valider / corriger le type / supprimer). Seuil de confiance initial : 0,6, à calibrer.
- **EF-205 (C)** Taille du modèle < 20 Mo ; aucune image n'est envoyée hors du téléphone (ENF-02).
- **EF-206 (C)** Jeu de données d'entraînement : images annotées par le projet ; si un modèle pré-entraîné public est utilisé comme base, **vérifier sa licence** avant intégration.
- **EF-56** (reconnaissance du mobilier) reste hors v1.

### 7.21 Synchronisation avec un serveur du réseau local (option)

But : sauvegarder automatiquement les projets sur un serveur personnel (par exemple un serveur Debian à domicile ou au cabinet), sans aucun service en ligne.

- **EF-210 (C)** **Deux variantes de l'application** compilées à partir du même code :
  - **« Hors ligne »** (variante par défaut, celle publiée en premier) : aucune permission réseau, conforme à ENF-01 ;
  - **« Réseau local »** : déclare la permission Internet et, pour les versions d'Android qui l'exigent, la **permission d'accès au réseau local**. Sur Android, toute application qui a la permission Internet peut joindre les appareils du réseau local ; depuis Android 17, les applications qui ciblent cette version doivent en plus demander la permission `ACCESS_LOCAL_NETWORK` à l'exécution.
- **EF-211 (C)** Dans la variante « Réseau local », le code **refuse toute destination hors réseau privé** : seules les adresses privées (10.0.0.0/8, 172.16.0.0/12, 192.168.0.0/16) et locales sont acceptées ; une adresse publique est rejetée avec un message explicite.
- **EF-212 (C)** Protocoles : **SFTP** ou **WebDAV sur HTTPS**, au choix de l'utilisateur. Identifiants stockés dans le coffre de clés Android (Keystore), jamais en clair.
- **EF-213 (C)** Sens de synchronisation : **téléphone → serveur** par défaut (sauvegarde), déclenchée à la main ou à chaque validation de pièce quand le téléphone est sur le Wi-Fi désigné. Synchronisation dans les deux sens : W (hors v1).
- **EF-214 (C)** Contenu envoyé : JSON natif, plans exportés, maillages ; sessions MP4 en option (volumineuses).

---

## 8. Objectifs de précision (cibles de recette, à vérifier en test)

Ces valeurs sont des **objectifs à atteindre et à mesurer**, pas des performances garanties. Elles seront confirmées ou révisées après le prototype (lot 1).

| Mesure | Niveau A (ToF) | Niveau B (sans ToF) | Niveau C (dégradé) |
|---|---|---|---|
| Longueur d'un mur de 1 à 6 m | écart ≤ 2 % ou ≤ 3 cm | écart ≤ 3 % ou ≤ 5 cm | écart ≤ 5 % ou ≤ 8 cm |
| Hauteur sous plafond | ≤ 3 cm | ≤ 5 cm | non mesurée automatiquement (saisie) |
| Surface d'une pièce de 10 à 30 m² | ≤ 3 % | ≤ 5 % | ≤ 8 % |
| Largeur d'une porte | ≤ 3 cm | ≤ 5 cm | ≤ 5 cm (saisie assistée) |

Référence de mesure en recette : **télémètre laser** de précision ± 2 mm ou meilleure.

---

## 9. Catalogue des messages (textes définitifs à valider)

Règles de rédaction : phrases courtes, impératif, vouvoiement, **un seul verbe d'action** par message, direction toujours exprimée par rapport à l'utilisateur (« à votre gauche »), jamais en points cardinaux.

| Code | Texte écran | Texte voix | Icône | Signal sonore (pas de vibration, § 2.5) |
|---|---|---|---|---|
| G-01 | Plus lentement | « Plus lentement, revenez doucement. » | Tortue | Son grave |
| G-02 | Pas assez de lumière | « Allumez la lumière. » | Ampoule | — |
| G-03 | Visez une zone avec des détails | « Visez un angle ou un objet. » | Œil barré | — |
| G-06 | Plus lentement | « Plus lentement. » | Tortue | Son grave |
| G-08 | Reculez d'un pas | « Reculez. » | Flèche bas | — |
| G-09 | Mur trop uniforme : filmez-le en biais avec l'angle | « Filmez ce mur en biais. » | Mur + flèche oblique | — |
| G-10 | Avancez vers le mur | « Avancez. » | Flèche haut | — |
| G-11 | Placez-vous plus en face | « Mettez-vous face au mur. » | Flèche latérale | — |
| G-12 | Décalez-vous d'un pas sur le côté | « Faites un pas de côté. » | Pas latéral | — |
| G-13 | Filmez la partie à gauche / à droite | « À gauche » / « À droite » | Flèche | — |
| G-14 | Visez plus bas, jusqu'au sol | « Plus bas. » | Flèche bas | — |
| G-15 | Visez plus haut, jusqu'au plafond | « Plus haut. » | Flèche haut | — |
| G-16 | Filmez cet angle | « Filmez l'angle. » | Angle | — |
| G-17 | Mur caché : passez derrière ou visez par-dessus | « Passez derrière le meuble. » | Meuble | — |
| G-18 | Filmez la porte de face | « Filmez la porte. » | Porte | — |
| G-19 | Revenez au point de départ | « Revenez au départ. » | Cible | — |
| G-20 | Visez le plafond en faisant le tour | « Le plafond, pour finir. » | Plafond | — |
| G-21 | Scan complet ! | « C'est terminé. » | Coche | Son aigu double |
| G-22 | Boussole perturbée ici : le nord sera mesuré à un autre endroit de la pièce | « Boussole perturbée. » | Boussole barrée | — |
| G-23 | Relevez le téléphone vers les murs | « Relevez le téléphone. » | Téléphone incliné | — |
| — | Objectif validé (sans texte, simple confirmation) | — | Coche brève | Son aigu double |

---

## 10. Architecture technique

### 10.1 Choix technologiques

| Couche | Choix | Justification |
|---|---|---|
| Langage | **Kotlin** (application) + **C++ via NDK** (calculs lourds) | Performance de la fusion TSDF et du Marching Cubes |
| Interface | **Jetpack Compose** (Material 3) | Standard Android actuel |
| Réalité augmentée | **SDK ARCore** (Java/Kotlin), Raw Depth activée | Seule brique Android fournissant suivi, plans et profondeur (§ 2) |
| Rendu 3D et AR | **SceneView** (Filament), version stable la plus récente au démarrage du projet | Compatible Compose ; Sceneform est archivé |
| Reconstruction | Module C++ maison (TSDF à blocs de voxels + Marching Cubes) ; **Open3D compilé pour Android à évaluer** en lot 1 (licence MIT) | Open3D fournit TSDF et extraction de maillage, mais son poids et sa compilation pour Android sont à vérifier |
| Géométrie 2D | Module Kotlin (RANSAC, intersection de plans, nettoyage) | Logique métier propre à l'application |
| Stockage | **Room** (SQLite) pour les métadonnées + fichiers binaires dans le stockage privé de l'application | Hors ligne, privé |
| PDF | `android.graphics.pdf.PdfDocument` | API Android native, pas de dépendance |
| DXF / SVG / OBJ / glTF | Écrivains maison (formats texte ou documentés) ; glTF via la bibliothèque d'export la plus légère compatible | Peu de dépendances |
| Voix | `TextToSpeech` Android (voix française du système) | Hors ligne si la voix est installée |
| Tâches longues | Coroutines Kotlin + `WorkManager` pour le calcul final | Survit à la mise en arrière-plan |

### 10.2 Découpage en modules

```
app/                 Écrans Compose, navigation, thèmes
core-model/          Modèle de données (Projet, Niveau, Pièce, Mur, Ouverture, Score)
capture/             Session ARCore, collecte images clés, Raw Depth, sauvegarde incrémentale
guidance/            Moteur de guidage : signaux, carte de couverture, règles, sélection de cible
sensors/             Accéléromètre, gravité, capteur de rotation, boussole : inclinaison, chocs, nord, fiabilité
reconstruction/      (NDK) TSDF, Marching Cubes, décimation, texture
floorplan/           Extraction sol/plafond/murs/ouvertures, nettoyage, cotes
editor2d/            Éditeur de plan (Canvas Compose), annuler/rétablir
viewer3d/            Visualisation SceneView, modes architectural et maillage
export/              PDF, PNG, SVG, DXF, glTF/GLB, OBJ, JSON, CSV
scalecheck/          Contrôle d'échelle A4 ou cote de référence (§ 7.13)
arverify/            Superposition du plan calculé sur la caméra (§ 7.14)
metre/               Métré et format d'échange metre.json (§ 7.15)
poi/                 Points d'intérêt, photos, état des lieux (§ 7.16)
compare/             Recalage et comparaison avant/après (§ 7.17)
laser/               Adaptateurs Bluetooth pour télémètres (§ 7.18)
levels/              Proposition de niveau par le baromètre (§ 7.19)
ml/                  Détection par IA embarquée, LiteRT (§ 7.20)
sync/                Synchronisation réseau local, variante « Réseau local » uniquement (§ 7.21)
storage/             Room, fichiers, migrations
testing/             Rejeu de sessions MP4 (Recording & Playback), jeux de référence
```

### 10.3 Chaîne de traitement

```
Caméra + capteurs ─► ARCore (pose, plans, Raw Depth + confiance, lumière)
        │
        ├─► guidance/ (≤ 100 ms par cycle) ─► Texte + flèche AR + mini-carte + voix
        │
        └─► capture/ (images clés) ─► reconstruction/ TSDF incrémentale ─► aperçu maillage
                                            │
                              « Terminer »  ▼
                         Maillage final + texture
                                            │
                                            ▼
                         floorplan/ : sol, plafond, murs, ouvertures
                                            │
                                            ▼
                         Nettoyage (§ 7.7) ─► Plan 2D propre + Modèle 3D architectural
                                            │
                                            ▼
                         Score de qualité ─► Revue ─► Éditeur / Capture ciblée / Export
```

### 10.4 Modèle de données (extrait du JSON natif)

```json
{
  "format": "plan3d",
  "version": 1,
  "projet": { "id": "uuid", "nom": "Appartement", "cree_le": "2026-12-19T10:00:00Z" },
  "niveaux": [{
    "id": "uuid", "nom": "RDC", "altitude_m": 0.0,
    "pieces": [{
      "id": "uuid", "nom": "Séjour", "type": "sejour",
      "hauteur_m": 2.52, "surface_m2": 21.37, "perimetre_m": 18.6,
      "score": { "total": 88, "troncons_valides_pct": 96, "angles_valides_pct": 100 },
      "transform_niveau": [1,0,0,0, 0,1,0,0, 0,0,1,0, 0,0,0,1],
      "nord": {
        "reference": "magnetique",
        "angle_axe_x_deg": 37.5,
        "dispersion_deg": 6.2,
        "mesures_valides": 7,
        "statut": "fiable",
        "declinaison_deg": null
      },
      "sol_pente_pct": 0.4,
      "murs": [{
        "id": "uuid", "debut": [0.0, 0.0], "fin": [4.12, 0.0],
        "longueur_m": 4.12, "incertitude_m": 0.03,
        "statut": "mesure", "epaisseur_m": 0.10,
        "corrections": [{ "type": "orthogonalisation", "angle_deg": 1.4, "deplacement_m": 0.011 }]
      }],
      "ouvertures": [{
        "id": "uuid", "mur_id": "uuid", "type": "porte",
        "position_m": 0.85, "largeur_m": 0.83, "hauteur_m": 2.04, "allege_m": 0.0,
        "sens_ouverture": "interieur_gauche"
      }],
      "fichiers": { "maillage": "mesh.glb", "session": "session.mp4" }
    }]
  }]
}
```

Unités : **mètres** pour toutes les longueurs stockées, **degrés** pour les angles affichés ; affichage en cm sur le plan.

---

## 11. Exigences non fonctionnelles

| ID | Exigence | Priorité |
|---|---|---|
| ENF-01 | **100 % hors ligne** : la variante « Hors ligne » ne déclare aucune permission réseau. Seule la variante optionnelle « Réseau local » (§ 7.21) accède au réseau, et uniquement à des adresses privées | M |
| ENF-02 | **Confidentialité** : aucune donnée collectée, aucun outil d'analyse d'audience, aucune publicité ; les images restent dans le stockage privé de l'application jusqu'à un export volontaire | M |
| ENF-03 | Latence du guidage (événement → message affiché) **≤ 200 ms** | M |
| ENF-04 | Fluidité de l'aperçu caméra : pas de baisse perceptible pendant la capture ; la fusion TSDF ne doit pas bloquer le fil d'affichage | M |
| ENF-05 | Calcul final d'une pièce de 20 m² **< 60 s** (téléphone haut de gamme de niveau A ou B), **< 180 s** (milieu de gamme) | S |
| ENF-06 | Espace disque : **< 150 Mo par pièce** avec session MP4, **< 40 Mo** sans | S |
| ENF-07 | Gestion thermique : surveillance de l'état thermique, baisse de la résolution de fusion puis pause (G-07) | M |
| ENF-08 | Robustesse : reprise après interruption (appel, mise en arrière-plan) sans perte au-delà de 10 s (EF-24) | M |
| ENF-09 | Accessibilité : guidage vocal, contrastes AA, compatibilité TalkBack pour les écrans hors capture | S |
| ENF-10 | Langue : français en v1, textes externalisés (`strings.xml`) pour traduction ultérieure | M |
| ENF-11 | Version Android minimale : **Android 7.0 (API 24)**, alignée sur le minimum ARCore ; version cible : la dernière API exigée par Google Play au moment de la publication. Si la cible est Android 17 (API 37) ou plus, la variante « Réseau local » doit gérer la permission `ACCESS_LOCAL_NETWORK` (EF-210) | M |
| ENF-12 | Qualité du code : tests unitaires des modules `floorplan/` et `guidance/` (couverture ≥ 70 %), analyse statique (ktlint, detekt) | S |
| ENF-13 | Taille de l'APK/AAB : < 80 Mo (hors données téléchargées) | S |

---

## 12. Recette et tests

### 12.1 Matrice d'appareils (minimum)

| Profil | Exemple de critère | Objectif |
|---|---|---|
| Niveau A | Téléphone avec capteur ToF et Depth API | Valider la précision maximale |
| Niveau B haut de gamme | Depth API, sans ToF, processeur récent | Cas le plus courant |
| Niveau B milieu de gamme | Depth API, sans ToF, processeur moyen | Performances et thermique |
| Niveau C | ARCore sans Depth API | Mode dégradé |

Les modèles exacts seront choisis dans la liste officielle des appareils ARCore au démarrage du projet.

### 12.2 Jeu de pièces de référence

Au moins **8 pièces**, mesurées au télémètre laser avant les tests :

1. Pièce rectangulaire simple, murs texturés (papier peint, tableaux) ;
2. Pièce rectangulaire, **murs blancs nus** ;
3. Pièce en L ;
4. Pièce avec un angle non droit (mur biais) ;
5. Pièce encombrée (armoire et canapé contre les murs) ;
6. Salle de bains (carrelage, **miroir**, petite surface) ;
7. Couloir étroit (< 1,20 m) ;
8. Pièce avec baie vitrée et plafond en pente.

### 12.3 Protocole

- Chaque pièce est scannée **3 fois par appareil**, par **au moins 2 personnes** dont 1 novice.
- Chaque session est enregistrée en MP4 (Recording & Playback) : les sessions servent ensuite de **tests de non-régression** automatisés (rejeu, puis comparaison des cotes obtenues aux cotes de référence). Comme ARCore peut donner des résultats légèrement différents à chaque relecture, les comparaisons se font avec une tolérance, pas à l'identique.
- Mesures relevées : écarts de cotes (§ 8), surface, détection des ouvertures (vrais et faux positifs), durée du scan, nombre de messages de guidage, score de qualité, avis de l'utilisateur (échelle de 1 à 5 sur la clarté des consignes).

### 12.4 Critères d'acceptation du guidage

- **CA-G1** Chaque règle G-01 à G-23 se déclenche dans sa situation de test (scénarios provoqués : bouger vite, éteindre la lumière, filmer un mur blanc à 30 cm, se placer à 6 m, etc.).
- **CA-G2** Aucun clignotement de message (changement de message plus d'une fois par seconde) sur l'ensemble des sessions.
- **CA-G3** Les directions annoncées sont correctes dans ≥ 95 % des cas contrôlés (« Reculez » quand il faut reculer, etc.).
- **CA-G4** Les novices atteignent le message G-21 sans aide extérieure dans ≥ 80 % des scans de pièces simples (1, 2, 3).

### 12.5 Critères d'acceptation des capteurs

- **CA-S1** Nord : pour chaque pièce de référence, le nord affiché est comparé à une mesure faite **à l'extérieur du bâtiment** avec une boussole de référence, reportée sur un mur de façade. Objectif : écart ≤ 10° quand le statut est « fiable ». Aucun statut « fiable » ne doit être affiché avec un écart > 20° (le contrôle EF-116 doit l'empêcher).
- **CA-S2** Perturbation provoquée (téléphone posé près d'un radiateur en fonte ou d'une enceinte) : la mesure est rejetée dans ≥ 90 % des essais.
- **CA-S3** Chocs : un tapotement franc sur le téléphone déclenche G-06 en moins de 200 ms, et l'image clé correspondante est écartée.
- **CA-S4** Aucune vibration n'est émise entre le début et la fin d'une session de capture (vérification sur toutes les sessions de test).

### 12.6 Critères d'acceptation des fonctions ajoutées (v1.1 et v1.2)

- **CA-N1** Contrôle A4 : feuille détectée automatiquement dans ≥ 90 % des essais sous un éclairage normal ; écart affiché cohérent (à ± 1 mm près) avec une mesure manuelle des coins dans le même essai.
- **CA-N2** Vérification AR : sur une pièce où l'on a volontairement faussé un mur de 10 cm dans le plan, ce mur s'affiche en rouge dans 100 % des essais.
- **CA-N3** Métré : quantités recalculées à la main (tableur) sur les pièces de référence ; écart nul sur les formules (seule la géométrie peut différer, pas le calcul). Le fichier `metre.json` est validé par son schéma.
- **CA-N4** Points d'intérêt : hauteur par rapport au sol à ± 3 cm d'une mesure au mètre pour 10 prises et interrupteurs.
- **CA-N5** Avant/après : sur deux relevés d'une pièce inchangée, aucune différence « significative » signalée ; après déplacement d'un meuble collé au mur seulement, aucun mur signalé comme déplacé.
- **CA-N6** Télémètre laser : pour chaque modèle déclaré compatible, 20 mesures reçues sans perte ni erreur d'attribution.
- **CA-N7** Baromètre : dans une maison à deux niveaux, la proposition de niveau est juste dans ≥ 90 % des changements de pièce ; aucune proposition n'est faite au-delà du délai EF-193.
- **CA-N8** IA embarquée : sur un jeu de test annoté distinct du jeu d'entraînement, précision ≥ 80 % et rappel ≥ 70 % pour les prises et interrupteurs (cibles initiales) ; aucune baisse mesurable de la latence du guidage (ENF-03).
- **CA-N9** Synchronisation : toute tentative vers une adresse publique est refusée (test avec une adresse publique et un nom de domaine Internet) ; l'analyse du manifeste de la variante « Hors ligne » ne montre aucune permission réseau.

---

## 13. Découpage en lots

| Lot | Contenu | Livrable | Critère de passage |
|---|---|---|---|
| **Lot 0 — Faisabilité** (2 à 3 semaines) | Session ARCore + Raw Depth, fusion TSDF basique, maillage affiché ; évaluation d'Open3D sur Android | APK de démonstration | Maillage reconnaissable d'une pièce sur un téléphone de niveau B |
| **Lot 1 — Capture guidée** | Moteur de guidage complet (§ 5), carte de couverture, sauvegarde incrémentale, enregistrement MP4 | APK « capture » | CA-G1 à CA-G3 |
| **Lot 2 — Plan 2D** | Extraction des murs et ouvertures, nettoyage (§ 7.7), cotes, score, éditeur 2D, export PDF, PNG, SVG, CSV | APK « plan » | Objectifs du § 8 atteints sur les pièces 1, 2, 3 et 4 |
| **Lot 3 — 3D et exports** | Modèle architectural, visualisation, exports glTF/GLB, OBJ, DXF, JSON | APK « complet pièce » | Fichiers ouverts sans erreur dans un logiciel de DAO et un visualiseur glTF |
| **Lot 4 — Logement** | Projets multi-pièces, assemblage, capture ciblée, mode dégradé | Version 1.0 | Recette complète du § 12 |
| **Lot 5 — Fiabilité et métier** | Contrôle d'échelle A4 (§ 7.13), vérification en réalité augmentée (§ 7.14), métré et `metre.json` (§ 7.15), points d'intérêt (§ 7.16) | Version 1.1 | CA-N1 à CA-N4 |
| **Lot 6 — Options avancées** | Comparaison avant/après (§ 7.17), télémètre laser (§ 7.18), baromètre (§ 7.19), IA embarquée (§ 7.20), synchronisation locale (§ 7.21) | Version 1.2 | CA-N5 à CA-N9 |

---

## 14. Risques et parades

| Risque | Probabilité | Impact | Parade |
|---|---|---|---|
| Murs blancs mal reconstruits (limite documentée par Google) | Élevée | Élevé | Règle G-09, filmer en biais avec l'angle, privilégier les plans ARCore et les jonctions sol/plafond pour positionner le mur, saisie de cote (EF-71) |
| Dérive du suivi sur une grande pièce ou un couloir | Moyenne | Élevé | Bouclage obligatoire (G-19), compensation répartie (EF-64), capture ciblée |
| Miroirs et vitres créant des « fausses pièces » | Moyenne | Moyen | EF-54, conseil avant scan (EF-36) |
| Surchauffe et ralentissement sur milieu de gamme | Moyenne | Moyen | ENF-07, résolution de voxel adaptative |
| Écarts entre appareils Android (qualité de la profondeur) | Élevée | Moyen | Niveaux de capacité A à D, objectifs de précision par niveau (§ 8) |
| Poids ou portage d'Open3D sur Android trop coûteux | Moyenne | Moyen | Implémentation TSDF maison (algorithme bien documenté) |
| Évolutions de l'API ARCore ou de SceneView | Faible à moyenne | Moyen | Isolation dans `capture/` et `viewer3d/`, versions figées et montées de version testées par rejeu MP4 |
| Boussole faussée en intérieur (armatures, appareils électriques) | Élevée | Faible (n'affecte que la flèche du nord et l'aide à l'assemblage) | Contrôle de fiabilité EF-116, statut « approximatif / indisponible », saisie manuelle, boussole jamais utilisée pour la géométrie (EF-119) |
| Vibrations perturbant le suivi ARCore | Moyenne si on en utilise | Moyen | Aucune vibration pendant la capture (EF-19), signaux sonores à la place |
| Protocoles Bluetooth des télémètres non documentés ou sous licence restrictive | Élevée | Faible (fonction optionnelle) | Architecture par adaptateurs, liste de compatibilité établie par test, saisie manuelle toujours possible |
| Dérive du baromètre (météo, ventilation, ouverture de fenêtres) | Moyenne | Faible | Différences relatives sur une courte durée (EF-193), proposition toujours validée par l'utilisateur |
| Fausses détections de l'IA (prise confondue avec un interrupteur, etc.) | Moyenne | Faible | Points « proposés » à valider (EF-204), seuil de confiance réglable |
| Évolution des règles Android sur le réseau local | Moyenne | Faible | Variante « Hors ligne » sans réseau par défaut ; gestion de `ACCESS_LOCAL_NETWORK` dans la variante réseau |
| Utilisateur qui prend les surfaces pour des surfaces légales | Moyenne | Élevé (juridique) | Avertissement permanent (§ 3) sur l'écran et sur chaque export |

---

## 15. Hors périmètre de la v1 et évolutions possibles

- Scan d'objets isolés (mode « objet » : tour à 360° autour d'un objet) — v2.
- Relevé de façades et d'extérieurs — non prévu.
- Reconnaissance automatique du mobilier par IA — v2.
- Export IFC (BIM) — v2.
- Plusieurs niveaux avec escaliers — v2 (EF-83 en « souhaitable »).
- Synchronisation cloud ou partage collaboratif — non prévu (contraire à ENF-01).
- Calcul automatique de surfaces réglementaires (Carrez, surface habitable) — non prévu : les règles d'exclusion (hauteur < 1,80 m, etc.) demandent une validation professionnelle.

---

## 16. Sources

- Google, ARCore — Depth API (portée, plage optimale de 0,5 à 5 m, profondeur par le mouvement, ToF, murs blancs) : https://developers.google.com/ar/develop/depth
- Google, ARCore — Raw Depth API (Android, Java) : https://developers.google.com/ar/develop/java/depth/raw-depth
- Google, ARCore — Raw Depth API (Android NDK, format de l'image de confiance 0-255) : https://developers.google.com/ar/develop/c/depth/raw-depth
- Google, ARCore — Concepts fondamentaux (plans horizontaux et verticaux, murs blancs) : https://developers.google.com/ar/discover/concepts
- Google, ARCore — Conception, plans verticaux plus difficiles à détecter : https://developers.google.com/ar/design/content/content-placement
- Google, ARCore — Référence `ArPlaneType` (sol, plafond, mur) : https://developers.google.com/ar/reference/c/group/plane
- Google, ARCore — Référence `TrackingFailureReason` : https://developers.google.com/ar/reference/java/com/google/ar/core/TrackingFailureReason
- Google, ARCore — Appareils compatibles (Android 7.0 minimum, part des appareils compatibles avec la Depth API en novembre 2026) : https://developers.google.com/ar/devices
- Google, ARCore — Recording & Playback API : https://developers.google.com/ar/develop/java/recording-and-playback/developer-guide
- Google, dépôt Sceneform archivé le 28/07/2020 : https://github.com/google-ar/sceneform-android-sdk/releases/tag/v1.16.0
- SceneView (3D et AR pour Android, Compose, Filament, ARCore) : https://github.com/sceneview/sceneview
- Open3D — intégration RGB-D et volumes TSDF : https://www.open3d.org/docs/latest/tutorial/pipelines/rgbd_integration.html
- Apple — RoomPlan (caméra + LiDAR, iPhone et iPad) : https://developer.apple.com/augmented-reality/roomplan
- Google, ARCore — Considérations de performance (suivi caméra + IMU, éviter le retour haptique) : https://developers.google.com/ar/develop/runtime
- « Instant Visual Odometry Initialization for Mobile AR », arXiv:2107.14659 (rôle de l'IMU : gravité et échelle observables) : https://arxiv.org/pdf/2107.14659
- Revue « A review of smartphones based indoor positioning: challenges and applications », arXiv:2006.02251 (boussole perturbée en intérieur par les matériaux du bâtiment) : https://arxiv.org/pdf/2006.02251
- Google, LiteRT (anciennement TensorFlow Lite), inférence sur l'appareil : https://tensorflow.org/lite et https://developers.google.com/edge/litert/overview
- Android Developers, « Local network permission » (accès au réseau local avec la permission Internet, `ACCESS_LOCAL_NETWORK` pour les applications ciblant Android 17) : https://developer.android.com/privacy-and-security/local-network-permission
- Microsoft Research, étude sur le baromètre des smartphones et la détection d'étage (HotMobile 2014) : https://microsoft.com/en-us/research/wp-content/uploads/2016/02/hotmobile14b.pdf
- Carnegie Mellon University, article « Headio » (erreurs médianes de cap jusqu'à 17° en intérieur, parfois plus de 40°) : https://users.ece.cmu.edu/~zhengs/MySite/attachments/ubi1115.pdf

Consultation des sources : 19/12/2026.
