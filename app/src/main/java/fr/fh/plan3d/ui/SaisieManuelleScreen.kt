package fr.fh.plan3d.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fh.plan3d.floorplan.CleanOptions
import fr.fh.plan3d.floorplan.FloorplanCleaner
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Pt
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Saisie manuelle du contour : on touche chaque angle de la pièce sur une grille
 * (1 m en trait plein, 0,5 m en pointillé). Utilisable sans ARCore (niveau D) ou
 * pour corriger un scan.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaisieManuelleScreen(piece: Piece, onRetour: () -> Unit, onValider: () -> Unit) {
    val mesurer = rememberTextMeasurer()
    val sommets = remember { mutableStateListOf<Pt>() }
    // Retrouver le contour existant pour modification
    var initialise by remember { mutableStateOf(false) }
    if (!initialise && piece.murs.isNotEmpty()) {
        piece.murs.forEach { sommets.add(it.debut) }
        initialise = true
    }
    var message by remember { mutableStateOf<String?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Saisie manuelle · ${piece.nom}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onRetour) { Icon(Icons.Default.ArrowBack, contentDescription = "Retour") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond, titleContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Text(
                "Touchez chaque angle de la pièce dans l'ordre du tour, sur la grille (1 m).",
                Modifier.padding(12.dp), style = MaterialTheme.typography.bodySmall
            )
            Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
                Canvas(
                    Modifier.fillMaxSize().pointerInput(Unit) {
                        detectTapGestures { offset ->
                            val vue = vueGrille(size.width.toFloat(), size.height.toFloat())
                            val p = vue.plan(offset)
                            // Aimantation au demi-mètre le plus proche
                            val snap = Pt(Math.round(p.x * 2) / 2.0, Math.round(p.y * 2) / 2.0)
                            if (sommets.isEmpty() || hypot(snap.x - sommets.last().x, snap.y - sommets.last().y) > 0.1) {
                                sommets.add(snap)
                            }
                        }
                    }
                ) {
                    val vue = vueGrille(size.width, size.height)
                    // Grille
                    val pas = 0.5
                    var gx = -20.0
                    while (gx <= 20.0) {
                        val x = vue.sx(gx)
                        val plein = Math.abs(gx - Math.round(gx)) < 1e-6
                        drawLine(
                            if (plein) GrisNonVu.copy(alpha = 0.45f) else GrisNonVu.copy(alpha = 0.18f),
                            Offset(x, 0f), Offset(x, size.height),
                            strokeWidth = if (plein) 1.5f else 1f
                        )
                        gx += pas
                    }
                    var gy = -20.0
                    while (gy <= 20.0) {
                        val y = vue.sy(gy)
                        val plein = Math.abs(gy - Math.round(gy)) < 1e-6
                        drawLine(
                            if (plein) GrisNonVu.copy(alpha = 0.45f) else GrisNonVu.copy(alpha = 0.18f),
                            Offset(0f, y), Offset(size.width, y),
                            strokeWidth = if (plein) 1.5f else 1f
                        )
                        gy += pas
                    }
                    // Polygone en cours
                    if (sommets.isNotEmpty()) {
                        val pts = sommets.map { vue.ecran(it) }
                        val chemin = Path()
                        chemin.moveTo(pts.first().x, pts.first().y)
                        pts.drop(1).forEach { chemin.lineTo(it.x, it.y) }
                        if (pts.size >= 3) chemin.close()
                        drawPath(chemin, VertProfond, style = Stroke(5f))
                        pts.forEach { drawCircle(OrangePlan, radius = 7f, center = it) }
                        // Longueurs
                        for (i in pts.indices) {
                            val j = (i + 1) % pts.size
                            if (j == 0 && pts.size < 3) continue
                            val a = sommets[i]; val b = sommets[j]
                            val l = hypot(b.x - a.x, b.y - a.y)
                            val m = Offset((pts[i].x + pts[j].x) / 2f, (pts[i].y + pts[j].y) / 2f)
                            val styleCote = TextStyle(fontSize = 12.sp, color = VertProfond, fontWeight = FontWeight.Medium)
                            val t = mesurer.measure("${Math.round(l * 100)}", styleCote)
                            drawText(
                                t,
                                topLeft = Offset(m.x - t.size.width / 2f, m.y - t.size.height / 2f)
                            )
                        }
                    }
                }
            }
            message?.let { Text(it, Modifier.padding(horizontal = 14.dp), color = OrangePartiel, fontSize = 12.sp) }
            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(onClick = { if (sommets.isNotEmpty()) sommets.removeAt(sommets.size - 1) }) { Text("Retirer") }
                OutlinedButton(onClick = { sommets.clear() }) { Text("Effacer") }
                Button(
                    onClick = {
                        if (sommets.size < 3) {
                            message = "Il faut au moins 3 angles."
                        } else {
                            val res = FloorplanCleaner.nettoyerSommets(sommets.toList(), CleanOptions())
                            piece.murs.clear(); piece.murs.addAll(res.murs)
                            piece.corrections.clear(); piece.corrections.addAll(res.corrections)
                            piece.score = Evaluation.calculer(piece, ecartBouclageCm = res.ecartBouclageInitialCm)
                            onValider()
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Valider") }
            }
        }
    }
}

fun vueGrille(largeur: Float, hauteur: Float, echelle: Float = 70f): PlanVue {
    val centre = Pt(0.0, 0.0)
    val minX = -largeur.toDouble() / (2.0 * echelle)
    val maxY = hauteur.toDouble() / (2.0 * echelle)
    return PlanVue(echelle, 0f, 0f, minX, maxY)
}
