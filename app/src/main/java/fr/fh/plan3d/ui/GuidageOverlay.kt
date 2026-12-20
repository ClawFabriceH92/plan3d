package fr.fh.plan3d.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fh.plan3d.capture.ArSnapshot
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.V3

/**
 * Superposition de guidage : grosses flèches animées indiquant l'action à faire
 * (avancer, tourner, se retourner…) et balise projetée sur la zone à filmer.
 */
@Composable
fun SaisieFleches(
    snapshot: ArSnapshot,
    consigne: Consigne?,
    modifier: Modifier = Modifier,
    margeTexteBas: androidx.compose.ui.unit.Dp = 148.dp
) {
    if (consigne == null || consigne.sens == SensFleche.AUCUNE) return
    val transition = rememberInfiniteTransition(label = "fleches")
    val pulse by transition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(650, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )
    Box(modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) {
            dessinerFleches(consigne.sens, pulse)
            // Balise ancrée sur la cible quand elle est dans le champ
            val cible = consigne.cible
            if (cible != null) {
                val ecran = projeter(snapshot, cible, size.width, size.height)
                if (ecran != null) dessinerBalise(ecran, pulse)
            }
        }
        Box(
            Modifier.align(Alignment.BottomCenter)
                .padding(bottom = margeTexteBas, start = 24.dp, end = 24.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xCC101418))
        ) {
            Text(
                consigne.texte,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
            )
        }
    }
}

private const val VERT = 0xFF7CE38B
private const val ORANGE = 0xFFFFB020

internal fun DrawScope.dessinerFleches(sens: SensFleche, pulse: Float) {
    val vert = Color(VERT)
    val orange = Color(ORANGE)
    val w = size.width
    val h = size.height
    val taille = w * 0.15f
    when (sens) {
        SensFleche.AVANT ->
            trioCentre(w * 0.5f, h * 0.62f, taille, 0f, vert, pulse)
        SensFleche.ARRIERE ->
            trioCentre(w * 0.5f, h * 0.62f, taille, 180f, orange, pulse)
        SensFleche.GAUCHE ->
            trioCentre(w * 0.20f, h * 0.50f, taille, -90f, vert, pulse)
        SensFleche.DROITE ->
            trioCentre(w * 0.80f, h * 0.50f, taille, 90f, vert, pulse)
        SensFleche.HAUT ->
            trioCentre(w * 0.5f, h * 0.34f, taille, 0f, orange, pulse)
        SensFleche.BAS ->
            trioCentre(w * 0.5f, h * 0.62f, taille, 180f, orange, pulse)
        SensFleche.TOURNE_GAUCHE ->
            arcFleche(w * 0.22f, h * 0.50f, w * 0.16f, -150f, vert, pulse)
        SensFleche.TOURNE_DROITE ->
            arcFleche(w * 0.78f, h * 0.50f, w * 0.16f, 150f, vert, pulse)
        SensFleche.DEMI_TOUR ->
            arcFleche(w * 0.5f, h * 0.50f, w * 0.20f, 240f, orange, pulse)
        SensFleche.AUCUNE -> Unit
    }
}

private fun DrawScope.trioCentre(cx: Float, cy: Float, taille: Float, angleDeg: Float, couleur: Color, pulse: Float) {
    val ecart = taille * 0.62f
    rotate(angleDeg, pivot = Offset(cx, cy)) {
        for (i in -1..1) {
            val alpha = when (i) {
                -1 -> pulse * 0.45f
                0 -> pulse * 0.8f
                else -> pulse
            }
            chevron(cx, cy - i * ecart, taille, couleur, alpha)
        }
    }
}

private fun DrawScope.chevron(cx: Float, cy: Float, taille: Float, couleur: Color, alpha: Float) {
    val path = Path()
    path.moveTo(cx - taille * 0.5f, cy + taille * 0.22f)
    path.lineTo(cx, cy - taille * 0.22f)
    path.lineTo(cx + taille * 0.5f, cy + taille * 0.22f)
    // Liseré sombre pour rester lisible sur un mur clair ou sombre
    drawPath(
        path,
        Color(0x99000000),
        alpha = alpha,
        style = Stroke(width = taille * 0.34f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
    drawPath(
        path,
        couleur,
        alpha = alpha,
        style = Stroke(width = taille * 0.17f, cap = StrokeCap.Round, join = StrokeJoin.Round)
    )
}

/** Arc fléché : sweepDeg > 0 = arc anti-horaire (vers la gauche à l'écran). */
private fun DrawScope.arcFleche(cx: Float, cy: Float, rayon: Float, sweepDeg: Float, couleur: Color, pulse: Float) {
    val alpha = 0.4f + 0.6f * pulse
    val largeur = rayon * 0.22f
    drawArc(
        color = couleur,
        startAngle = 90f - sweepDeg / 2f,
        sweepAngle = sweepDeg,
        useCenter = false,
        topLeft = Offset(cx - rayon, cy - rayon),
        size = Size(rayon * 2f, rayon * 2f),
        alpha = alpha,
        style = Stroke(width = largeur, cap = StrokeCap.Round)
    )
    // Pointe de flèche à l'extrémité de l'arc
    val finRad = Math.toRadians((90f - sweepDeg / 2f + sweepDeg).toDouble())
    val px = cx + (rayon * Math.cos(finRad)).toFloat()
    val py = cy + (rayon * Math.sin(finRad)).toFloat()
    val sens = if (sweepDeg >= 0) 1f else -1f
    val tx = -Math.sin(finRad).toFloat() * sens
    val ty = Math.cos(finRad).toFloat() * sens
    val nx = -ty
    val ny = tx
    val t = rayon * 0.45f
    val path = Path().apply {
        moveTo(px + tx * t, py + ty * t)
        lineTo(px + nx * t * 0.7f, py + ny * t * 0.7f)
        lineTo(px - nx * t * 0.7f, py - ny * t * 0.7f)
        close()
    }
    drawPath(path, couleur, alpha = alpha)
}

private fun DrawScope.dessinerBalise(p: Offset, pulse: Float) {
    val couleur = Color(VERT)
    drawCircle(couleur, radius = 26f * pulse + 10f, center = p, alpha = 0.35f)
    drawCircle(couleur, radius = 16f, center = p, alpha = 0.95f, style = Stroke(width = 4f))
    drawCircle(couleur, radius = 5f, center = p, alpha = 0.95f)
    // Petit chevron au-dessus de la balise
    chevron(p.x, p.y - 44f, 26f, couleur, 0.95f)
}

/** Projette un point au sol de la pièce vers les coordonnées écran (approx. caméra 65°). */
internal fun projeter(snapshot: ArSnapshot, cible: Pt, largeur: Float, hauteur: Float): Offset? {
    val rel = V3(
        cible.x - snapshot.position.x,
        snapshot.solY - snapshot.position.y,
        cible.y - snapshot.position.z
    )
    val zc = rel.x * snapshot.forward.x + rel.y * snapshot.forward.y + rel.z * snapshot.forward.z
    if (zc < 0.4) return null
    val xc = rel.x * snapshot.right.x + rel.y * snapshot.right.y + rel.z * snapshot.right.z
    val yc = rel.x * snapshot.up.x + rel.y * snapshot.up.y + rel.z * snapshot.up.z
    val f = largeur * 0.72f
    val sx = (largeur / 2f + (xc / zc) * f).toFloat()
    val sy = (hauteur / 2f - (yc / zc) * f).toFloat()
    if (sx < -60f || sx > largeur + 60f || sy < -60f || sy > hauteur + 60f) return null
    return Offset(sx, sy)
}
