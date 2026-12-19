package fr.fh.plan3d.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Transformation plan (mètres, Y vers le haut) vers écran (pixels, Y vers le bas). */
data class PlanVue(
    val echelle: Float,
    val ox: Float,
    val oy: Float,
    val minX: Double,
    val maxY: Double
) {
    fun sx(x: Double): Float = ox + ((x - minX) * echelle).toFloat()
    fun sy(y: Double): Float = oy + ((maxY - y) * echelle).toFloat()
    fun ecran(p: Pt): Offset = Offset(sx(p.x), sy(p.y))
    fun plan(o: Offset): Pt = Pt(minX + (o.x - ox) / echelle, maxY - (o.y - oy) / echelle)
    fun px(m: Double): Float = (m * echelle).toFloat()
}

data class PlanOptions(
    val avecCotes: Boolean = true,
    val avecOuvertures: Boolean = true,
    val avecPoints: Boolean = true,
    val avecNord: Boolean = true,
    val avecSurface: Boolean = true,
    val mursEpais: Boolean = true,
    val couleurMur: Color = VertProfond
)

fun calculerVue(murs: List<Wall>, largeur: Float, hauteur: Float, marge: Float = 56f): PlanVue {
    if (murs.isEmpty()) return PlanVue(100f, marge, marge, 0.0, 1.0)
    var minX = Double.MAX_VALUE
    var maxX = -Double.MAX_VALUE
    var minY = Double.MAX_VALUE
    var maxY = -Double.MAX_VALUE
    for (m in murs) {
        for (p in listOf(m.debut, m.fin)) {
            minX = min(minX, p.x); maxX = max(maxX, p.x)
            minY = min(minY, p.y); maxY = max(maxY, p.y)
        }
    }
    val largeurM = max(maxX - minX, 0.5)
    val hauteurM = max(maxY - minY, 0.5)
    val echelle = min((largeur - 2 * marge) / largeurM, (hauteur - 2 * marge) / hauteurM).toFloat()
    val dessinL = largeurM * echelle
    val dessinH = hauteurM * echelle
    val ox = ((largeur - dessinL) / 2.0).toFloat()
    val oy = ((hauteur - dessinH) / 2.0).toFloat()
    return PlanVue(echelle.coerceAtLeast(1f), ox, oy, minX, maxY)
}

/** Dessine le plan 2D d'une pièce (murs, ouvertures, cotes, points, nord). */
fun DrawScope.dessinerPiece(
    piece: Piece,
    vue: PlanVue,
    mesurer: TextMeasurer,
    options: PlanOptions = PlanOptions(),
    sommetSelectionne: Int? = null
) {
    val couleurMur = options.couleurMur
    val epaisseurMur = if (options.mursEpais) max(4f, vue.px(0.10)) else 2.5f

    // Murs
    piece.murs.forEachIndexed { index, mur ->
        val a = vue.ecran(mur.debut)
        val b = vue.ecran(mur.fin)
        if (mur.statut == "extrapole") {
            drawLine(
                couleurMur,
                a, b,
                strokeWidth = epaisseurMur,
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f))
            )
        } else {
            drawLine(couleurMur, a, b, strokeWidth = epaisseurMur)
        }
        if (sommetSelectionne == index) {
            drawCircle(OrangePlan, radius = 12f, center = a, style = Stroke(3f))
        }
    }

    // Ouvertures
    if (options.avecOuvertures) {
        for (o in piece.ouvertures) {
            val mur = piece.mur(o.murId) ?: continue
            val l = mur.longueur()
            if (l < 1e-6) continue
            val p1 = mur.pointA(o.positionM.coerceIn(0.0, l))
            val p2 = mur.pointA((o.positionM + o.largeurM).coerceIn(0.0, l))
            val e1 = vue.ecran(p1)
            val e2 = vue.ecran(p2)
            when (o.type) {
                "porte" -> {
                    // Efface le mur sur la largeur de la porte, puis arc de débattement
                    drawLine(Color.White, e1, e2, strokeWidth = epaisseurMur + 4f)
                    val dx = e2.x - e1.x
                    val dy = e2.y - e1.y
                    val longueur = hypot(dx, dy)
                    val nx = -dy / longueur
                    val ny = dx / longueur
                    val hinge = e1
                    val boutOuvert = Offset(e1.x + nx * longueur, e1.y + ny * longueur)
                    drawLine(couleurMur, hinge, boutOuvert, strokeWidth = 2.5f)
                    val rect = androidx.compose.ui.geometry.Rect(
                        left = min(hinge.x, hinge.x + nx * longueur) - longueur * 0f,
                        top = min(hinge.y, hinge.y + ny * longueur),
                        right = max(hinge.x, hinge.x + nx * longueur),
                        bottom = max(hinge.y, hinge.y + ny * longueur)
                    )
                    // Arc simplifié : quart de cercle entre e2 et boutOuvert
                    val chemin = Path()
                    val angleDebut = Math.toDegrees(kotlin.math.atan2((e2.y - hinge.y).toDouble(), (e2.x - hinge.x).toDouble()))
                    val angleFin = Math.toDegrees(kotlin.math.atan2((boutOuvert.y - hinge.y).toDouble(), (boutOuvert.x - hinge.x).toDouble()))
                    chemin.arcTo(
                        rect = androidx.compose.ui.geometry.Rect(hinge, longueur),
                        startAngleDegrees = angleDebut.toFloat(),
                        sweepAngleDegrees = normaliserSweep(angleFin - angleDebut),
                        forceMoveTo = false
                    )
                    drawPath(chemin, OrangePlan, style = Stroke(2f))
                }
                "fenetre", "baie" -> {
                    drawLine(Color.White, e1, e2, strokeWidth = epaisseurMur + 2f)
                    val dx = e2.x - e1.x
                    val dy = e2.y - e1.y
                    val longueur = hypot(dx, dy).coerceAtLeast(1f)
                    val nx = -dy / longueur * (epaisseurMur * 0.28f)
                    val ny = dx / longueur * (epaisseurMur * 0.28f)
                    drawLine(VertClair, Offset(e1.x + nx, e1.y + ny), Offset(e2.x + nx, e2.y + ny), strokeWidth = 2f)
                    drawLine(VertClair, Offset(e1.x - nx, e1.y - ny), Offset(e2.x - nx, e2.y - ny), strokeWidth = 2f)
                }
                else -> {
                    drawLine(OrangePartiel, e1, e2, strokeWidth = epaisseurMur + 1f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
                }
            }
        }
    }

    // Points d'intérêt
    if (options.avecPoints) {
        for (p in piece.pointsInteret) {
            val c = vue.ecran(Pt(p.x, p.y))
            drawCircle(if (p.statut == "propose") GrisNonVu else OrangePlan, radius = 6f, center = c)
            drawCircle(Color.White, radius = 2.5f, center = c)
        }
    }

    // Cotes
    if (options.avecCotes) {
        val style = TextStyle(fontSize = 11.sp, color = couleurMur, fontWeight = FontWeight.Medium)
        for (mur in piece.murs) {
            val a = vue.ecran(mur.debut)
            val b = vue.ecran(mur.fin)
            val dx = b.x - a.x
            val dy = b.y - a.y
            val l = hypot(dx, dy).coerceAtLeast(1f)
            val nx = -dy / l
            val ny = dx / l
            val milieu = Offset((a.x + b.x) / 2f + nx * 18f, (a.y + b.y) / 2f + ny * 18f)
            val texte = "${Math.round(mur.longueur() * 100)}"
            val mesure = mesurer.measure(texte, style)
            drawText(mesure, topLeft = Offset(milieu.x - mesure.size.width / 2f, milieu.y - mesure.size.height / 2f))
        }
    }

    // Surface au centre
    if (options.avecSurface && piece.murs.size >= 3) {
        var cx = 0.0
        var cy = 0.0
        for (m in piece.murs) { cx += m.debut.x; cy += m.debut.y }
        cx /= piece.murs.size; cy /= piece.murs.size
        val style = TextStyle(fontSize = 15.sp, color = couleurMur, fontWeight = FontWeight.SemiBold)
        val texte = String.format("%.2f m²", piece.surfaceM2()).replace('.', ',')
        val mesure = mesurer.measure(texte, style)
        val c = vue.ecran(Pt(cx, cy))
        drawText(mesure, topLeft = Offset(c.x - mesure.size.width / 2f, c.y - mesure.size.height / 2f))
    }

    // Flèche du nord
    if (options.avecNord) {
        val nord = piece.nord
        if (nord != null) {
            val theta = Math.toRadians(nord.angleAxeXDeg)
            val centre = Offset(42f, 42f)
            val rayon = 22f
            // Nord dans le repère du plan : (cos theta, sin theta), Y plan vers le haut -> Y écran vers le bas
            val nx = (cos(theta) * rayon).toFloat()
            val ny = (-sin(theta) * rayon).toFloat()
            val pointe = Offset(centre.x + nx, centre.y + ny)
            drawLine(couleurMur, Offset(centre.x - nx, centre.y - ny), pointe, strokeWidth = 3f)
            drawCircle(couleurMur, radius = 3f, center = pointe)
            val style = TextStyle(fontSize = 10.sp, color = couleurMur, fontWeight = FontWeight.Bold)
            val lettre = "N"
            val mesure = mesurer.measure(lettre, style)
            drawText(mesure, topLeft = Offset(pointe.x + nx * 0.25f - 3f, pointe.y + ny * 0.25f - 8f))
        }
    }
}

private fun normaliserSweep(delta: Double): Float {
    var d = delta
    while (d <= -180.0) d += 360.0
    while (d > 180.0) d -= 360.0
    return d.toFloat()
}
