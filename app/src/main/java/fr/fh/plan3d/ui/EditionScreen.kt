package fr.fh.plan3d.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fh.plan3d.floorplan.CleanOptions
import fr.fh.plan3d.floorplan.FloorplanCleaner
import fr.fh.plan3d.model.Correction
import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Poi
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import fr.fh.plan3d.scalecheck.ScaleCheck
import kotlin.math.hypot
import kotlin.math.min
import java.util.UUID

/**
 * Éditeur 2D : déplacer un sommet, corriger une cote (au mètre ou au laser),
 * ajouter des ouvertures et des points d'intérêt, annuler/rétablir.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditionScreen(piece: Piece, onRetour: () -> Unit) {
    val mesurer = rememberTextMeasurer()
    var murs by remember { mutableStateOf(piece.murs.toList()) }
    var ouvertures by remember { mutableStateOf(piece.ouvertures.toList()) }
    var points by remember { mutableStateOf(piece.pointsInteret.toList()) }
    var selection by remember { mutableStateOf<Int?>(null) }
    var epinglage by remember { mutableStateOf(false) }
    var taille by remember { mutableStateOf(IntSize.Zero) }
    val annuler = remember { ArrayDeque<List<Wall>>() }
    val retablir = remember { ArrayDeque<List<Wall>>() }
    var version by remember { mutableStateOf(0) }
    var dialogueCote by remember { mutableStateOf(false) }
    var dialogueOuverture by remember { mutableStateOf<String?>(null) }
    var dialoguePoi by remember { mutableStateOf<Pt?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    fun appliquerPiece() {
        piece.murs.clear(); piece.murs.addAll(murs)
        piece.ouvertures.clear(); piece.ouvertures.addAll(ouvertures)
        piece.pointsInteret.clear(); piece.pointsInteret.addAll(points)
        piece.score = Evaluation.calculer(piece)
    }

    fun pousserHistorique() {
        annuler.addLast(murs)
        while (annuler.size > 50) annuler.removeFirst()
        retablir.clear()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Éditeur · ${piece.nom}", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = { appliquerPiece(); onRetour() }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = "Retour")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond, titleContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
                Canvas(
                    Modifier.fillMaxSize()
                        .onSizeChanged { taille = it }
                        .pointerInput(murs, selection, epinglage) {
                            detectTapGestures { offset ->
                                val vue = calculerVue(murs, size.width.toFloat(), size.height.toFloat(), 46f)
                                val p = vue.plan(offset)
                                val idx = murLePlusProche(murs, vue, offset)
                                if (epinglage) {
                                    if (idx != null) {
                                        val mur = murs[idx]
                                        val proj = projeterSurMur(mur, p)
                                        dialoguePoi = proj
                                    }
                                } else {
                                    selection = idx
                                }
                            }
                        }
                        .pointerInput(murs) {
                            var sommet: Int? = null
                            detectDragGestures(
                                onDragStart = { offset ->
                                    val vue = calculerVue(murs, size.width.toFloat(), size.height.toFloat(), 46f)
                                    sommet = sommetLePlusProche(murs, vue, offset)
                                    if (sommet != null) pousserHistorique()
                                },
                                onDragEnd = { appliquerPiece() },
                                onDrag = { change, drag ->
                                    val s = sommet ?: return@detectDragGestures
                                    val vue = calculerVue(murs, size.width.toFloat(), size.height.toFloat(), 46f)
                                    val avant = murs[s].debut
                                    change.consume()
                                    val nouveau = Pt(avant.x + drag.x / vue.echelle, avant.y - drag.y / vue.echelle)
                                    val n = murs.size
                                    val precedent = murs[(s - 1 + n) % n]
                                    val courant = murs[s]
                                    murs = murs.toMutableList().also { liste ->
                                        liste[(s - 1 + n) % n] = precedent.copy(fin = nouveau)
                                        liste[s] = courant.copy(debut = nouveau)
                                    }
                                    version++
                                }
                            )
                        }
                ) {
                    val vue = calculerVue(murs, size.width, size.height, 46f)
                    val pieceTmp = piece.copy(
                        murs = murs.toMutableList(),
                        ouvertures = ouvertures.toMutableList(),
                        pointsInteret = points.toMutableList()
                    )
                    dessinerPiece(pieceTmp, vue, mesurer, sommetSelectionne = selection)
                    // Poignées de sommets
                    for (m in murs) {
                        drawCircle(OrangePlan, radius = 6f, center = vue.ecran(m.debut))
                    }
                }
            }

            message?.let {
                Text(it, Modifier.padding(horizontal = 14.dp), fontSize = 12.sp, color = OrangePartiel)
                Spacer(Modifier.height(4.dp))
            }

            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                OutlinedButton(onClick = {
                    val prec = annuler.removeLastOrNull()
                    if (prec != null) { retablir.addLast(murs); murs = prec; appliquerPiece(); version++ }
                }) { Text("Annuler") }
                OutlinedButton(onClick = {
                    val suiv = retablir.removeLastOrNull()
                    if (suiv != null) { annuler.addLast(murs); murs = suiv; appliquerPiece(); version++ }
                }) { Text("Rétablir") }
                Button(onClick = {
                    if (selection == null) message = "Touchez d'abord un mur."
                    else { message = null; dialogueCote = true }
                }) { Text("Cote") }
                OutlinedButton(onClick = {
                    if (selection == null) message = "Touchez d'abord un mur."
                    else { message = null; dialogueOuverture = "porte" }
                }) { Text("Ouverture") }
                FilterChip(selected = epinglage, onClick = { epinglage = !epinglage }, label = { Text("Épingler") })
                OutlinedButton(onClick = {
                    if (murs.size < 3) return@OutlinedButton
                    pousserHistorique()
                    val res = FloorplanCleaner.nettoyer(murs, CleanOptions())
                    murs = res.murs
                    piece.corrections.addAll(res.corrections)
                    appliquerPiece(); version++
                    message = "${res.corrections.size} correction(s) appliquée(s), ${res.propositions.size} à valider."
                }) { Text("Nettoyer") }
            }

            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(onClick = { appliquerPiece(); onRetour() }, modifier = Modifier.fillMaxWidth()) {
                    Text("Enregistrer")
                }
            }
        }
    }

    // Dialogue de saisie de cote
    if (dialogueCote) {
        val idx = selection
        val mur = idx?.let { murs.getOrNull(it) }
        if (mur != null) {
            var valeur by remember(mur.id) { mutableStateOf(String.format("%.0f", mur.longueur() * 100)) }
            var mesurerAuLaser by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { dialogueCote = false },
                title = { Text("Cote du mur") },
                text = {
                    Column {
                        Text("Longueur actuelle : ${String.format("%.0f cm", mur.longueur() * 100)}")
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            valeur, { valeur = it },
                            label = { Text("Longueur mesurée (cm)") }, singleLine = true
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "La longueur est appliquée en conservant la direction des autres murs ; le mur de fermeture absorbe l'écart.",
                            fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val cm = valeur.replace(',', '.').toDoubleOrNull()
                        if (cm == null || cm < 30.0 || cm > 5000.0) {
                            message = "Cote invalide : saisir une valeur entre 30 cm et 50 m."
                        } else {
                            pousserHistorique()
                            val nouvelleM = cm / 100.0
                            val ancienneM = mur.longueur()
                            murs = changerLongueur(murs, idx!!, nouvelleM)
                            val ecartPct = if (ancienneM > 0) (nouvelleM - ancienneM) / ancienneM * 100.0 else 0.0
                            if (java.lang.Math.abs(ecartPct) > 0.05) {
                                val res = ScaleCheck.depuisCoteMesuree(nouvelleM, ancienneM)
                                piece.echelle = fr.fh.plan3d.model.ScaleCheck(
                                    ecartPct = ecartPct,
                                    methode = if (mesurerAuLaser) "laser" else "cote_mesuree",
                                    statut = res.statut,
                                    cotesM = listOf(nouvelleM),
                                    theoriqueM = listOf(ancienneM)
                                )
                            }
                            piece.corrections.add(
                                Correction("saisie_cote", ancienneM * 100, nouvelleM * 100, true, "Cote saisie à la main")
                            )
                            appliquerPiece()
                            version++
                            dialogueCote = false
                        }
                    }) { Text("Appliquer") }
                },
                dismissButton = { TextButton(onClick = { dialogueCote = false }) { Text("Annuler") } }
            )
        } else {
            dialogueCote = false
        }
    }

    // Dialogue d'ajout d'ouverture
    val typeOuverture = dialogueOuverture
    val idxOuverture = selection
    if (typeOuverture != null && idxOuverture != null) {
        val mur = murs.getOrNull(idxOuverture)
        if (mur != null) {
            var type by remember { mutableStateOf(typeOuverture) }
            var largeur by remember { mutableStateOf(if (type == "fenetre") "120" else "83") }
            var hauteur by remember { mutableStateOf(if (type == "fenetre") "135" else "204") }
            var allege by remember { mutableStateOf(if (type == "fenetre") "95" else "0") }
            var position by remember {
                val l = (largeur.replace(',', '.').toDoubleOrNull() ?: 80.0) / 100.0
                mutableStateOf(String.format("%.0f", ((mur.longueur() - l).coerceAtLeast(0.0) / 2.0) * 100.0))
            }
            AlertDialog(
                onDismissRequest = { dialogueOuverture = null },
                title = { Text("Ajouter une ouverture") },
                text = {
                    Column {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("porte" to "Porte", "fenetre" to "Fenêtre", "baie" to "Baie").forEach { (code, libelle) ->
                                FilterChip(selected = type == code, onClick = {
                                    type = code
                                    when (code) {
                                        "fenetre" -> { largeur = "120"; hauteur = "135"; allege = "95" }
                                        "baie" -> { largeur = "200"; hauteur = "215"; allege = "0" }
                                        else -> { largeur = "83"; hauteur = "204"; allege = "0" }
                                    }
                                }, label = { Text(libelle) })
                            }
                        }
                        OutlinedTextField(largeur, { largeur = it }, label = { Text("Largeur (cm)") }, singleLine = true)
                        OutlinedTextField(hauteur, { hauteur = it }, label = { Text("Hauteur (cm)") }, singleLine = true)
                        OutlinedTextField(allege, { allege = it }, label = { Text("Allège (cm)") }, singleLine = true)
                        OutlinedTextField(position, { position = it }, label = { Text("Position depuis le début du mur (cm)") }, singleLine = true)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        val l = (largeur.replace(',', '.').toDoubleOrNull() ?: 80.0) / 100.0
                        val h = (hauteur.replace(',', '.').toDoubleOrNull() ?: 200.0) / 100.0
                        val a = (allege.replace(',', '.').toDoubleOrNull() ?: 0.0) / 100.0
                        val pos = (position.replace(',', '.').toDoubleOrNull() ?: 0.0) / 100.0
                        val bornee = pos.coerceIn(0.0, (mur.longueur() - l).coerceAtLeast(0.0))
                        ouvertures = ouvertures + Opening(
                            id = UUID.randomUUID().toString(),
                            murId = mur.id,
                            type = type,
                            positionM = bornee,
                            largeurM = l,
                            hauteurM = h,
                            allegeM = a
                        )
                        appliquerPiece(); version++
                        dialogueOuverture = null; message = null
                    }) { Text("Ajouter") }
                },
                dismissButton = { TextButton(onClick = { dialogueOuverture = null }) { Text("Annuler") } }
            )
        } else {
            dialogueOuverture = null
        }
    }

    // Dialogue d'épinglage d'un point d'intérêt
    dialoguePoi?.let { pt ->
        val idxMur = selection
        var type by remember { mutableStateOf("prise") }
        var hauteur by remember { mutableStateOf("110") }
        var note by remember { mutableStateOf("") }
        val types = listOf("prise", "interrupteur", "reseau", "radiateur", "tableau", "compteur", "eau", "robinet", "fumee", "luminaire", "defaut", "autre")
        AlertDialog(
            onDismissRequest = { dialoguePoi = null },
            title = { Text("Point d'intérêt") },
            text = {
                Column {
                    Text("Type", fontSize = 12.sp)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        types.forEach { t ->
                            FilterChip(selected = type == t, onClick = { type = t }, label = { Text(libellePoi(t), fontSize = 11.sp) })
                        }
                    }
                    OutlinedTextField(hauteur, { hauteur = it }, label = { Text("Hauteur au-dessus du sol (cm)") }, singleLine = true)
                    OutlinedTextField(note, { note = it }, label = { Text("Note (facultatif)") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val h = (hauteur.replace(',', '.').toDoubleOrNull() ?: 110.0) / 100.0
                    points = points + Poi(
                        id = UUID.randomUUID().toString(),
                        type = type,
                        x = pt.x, y = pt.y,
                        hauteurM = h,
                        murId = idxMur?.let { murs.getOrNull(it)?.id },
                        note = note,
                        date = piece.date
                    )
                    appliquerPiece(); version++
                    dialoguePoi = null
                    epinglage = false
                }) { Text("Épingler") }
            },
            dismissButton = { TextButton(onClick = { dialoguePoi = null }) { Text("Annuler") } }
        )
    }
}

fun libellePoi(type: String): String = when (type) {
    "prise" -> "Prise"
    "interrupteur" -> "Interrupteur"
    "reseau" -> "Prise réseau / TV"
    "radiateur" -> "Radiateur"
    "tableau" -> "Tableau électrique"
    "compteur" -> "Compteur"
    "eau" -> "Eau (arrivée/évacuation)"
    "robinet" -> "Robinet d'arrêt"
    "fumee" -> "Détecteur de fumée"
    "luminaire" -> "Point lumineux"
    "defaut" -> "Défaut"
    else -> "Autre"
}

fun sommetLePlusProche(murs: List<Wall>, vue: PlanVue, offset: Offset, rayonPx: Float = 44f): Int? {
    var meilleur: Int? = null
    var meilleureDistance = rayonPx
    murs.forEachIndexed { i, m ->
        val p = vue.ecran(m.debut)
        val d = hypot((p.x - offset.x).toDouble(), (p.y - offset.y).toDouble()).toFloat()
        if (d < meilleureDistance) { meilleureDistance = d; meilleur = i }
    }
    return meilleur
}

fun murLePlusProche(murs: List<Wall>, vue: PlanVue, offset: Offset, rayonPx: Float = 48f): Int? {
    var meilleur: Int? = null
    var meilleureDistance = rayonPx
    murs.forEachIndexed { i, m ->
        val a = vue.ecran(m.debut)
        val b = vue.ecran(m.fin)
        val d = distancePointSegment(offset, a, b).toFloat()
        if (d < meilleureDistance) { meilleureDistance = d; meilleur = i }
    }
    return meilleur
}

fun distancePointSegment(p: Offset, a: Offset, b: Offset): Double {
    val dx = b.x - a.x
    val dy = b.y - a.y
    val l2 = dx * dx + dy * dy
    if (l2 < 1e-6) return hypot((p.x - a.x).toDouble(), (p.y - a.y).toDouble())
    val t = (((p.x - a.x) * dx + (p.y - a.y) * dy) / l2).coerceIn(0f, 1f)
    val px = a.x + t * dx
    val py = a.y + t * dy
    return hypot((p.x - px).toDouble(), (p.y - py).toDouble())
}

fun projeterSurMur(mur: Wall, p: Pt): Pt {
    val vx = mur.fin.x - mur.debut.x
    val vy = mur.fin.y - mur.debut.y
    val l2 = vx * vx + vy * vy
    if (l2 < 1e-9) return mur.debut
    val t = (((p.x - mur.debut.x) * vx + (p.y - mur.debut.y) * vy) / l2).coerceIn(0.0, 1.0)
    return Pt(mur.debut.x + t * vx, mur.debut.y + t * vy)
}

/**
 * Change la longueur du mur [index] en conservant la direction de tous les autres murs.
 * On translate les sommets qui suivent le mur jusqu'au premier mur parallèle (le mur
 * opposé) : le rectangle reste un rectangle. Sans mur parallèle, le mur de fermeture
 * absorbe l'écart.
 */
fun changerLongueur(murs: List<Wall>, index: Int, nouvelleLongueurM: Double): List<Wall> {
    val n = murs.size
    if (index !in murs.indices || n < 3) return murs
    val mur = murs[index]
    val ancienne = mur.longueur()
    if (ancienne < 1e-9) return murs
    val delta = nouvelleLongueurM - ancienne
    val ux = (mur.fin.x - mur.debut.x) / ancienne
    val uy = (mur.fin.y - mur.debut.y) / ancienne
    val dx = ux * delta
    val dy = uy * delta

    // Premier mur parallèle au mur édité (en sautant le mur suivant, forcément adjacent).
    var m = -1
    for (step in 2 until n) {
        val j = (index + step) % n
        if (paralleles(murs[j], mur)) { m = j; break }
    }
    val aTranslatter = HashSet<Int>()
    if (m == -1) {
        for (step in 1 until n) aTranslatter.add((index + step) % n)
    } else {
        var step = 1
        while (true) {
            val vi = (index + step) % n
            aTranslatter.add(vi)
            if (vi == m) break
            step++
        }
    }
    val points = murs.map { it.debut }.toMutableList()
    for (i in aTranslatter) points[i] = Pt(points[i].x + dx, points[i].y + dy)
    return murs.indices.map { i ->
        murs[i].copy(debut = points[i], fin = points[(i + 1) % n])
    }
}

private fun paralleles(a: Wall, b: Wall): Boolean {
    var diff = Math.abs(a.angleDeg() - b.angleDeg()) % 180.0
    if (diff > 90.0) diff = 180.0 - diff
    return diff < 0.5
}
