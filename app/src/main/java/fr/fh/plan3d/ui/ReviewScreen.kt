package fr.fh.plan3d.ui

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fh.plan3d.model.Piece

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReviewScreen(
    piece: Piece,
    onRetour: () -> Unit,
    onEditer: () -> Unit,
    onVue3D: () -> Unit,
    onExports: () -> Unit,
    onMetre: () -> Unit,
    onEnregistrer: () -> Unit
) {
    val mesurer = rememberTextMeasurer()
    val ctx = LocalContext.current
    if (piece.score == null && piece.murs.size >= 3) {
        piece.score = Evaluation.calculer(piece)
        onEnregistrer()
    }
    val score = piece.score

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(piece.nom, fontWeight = FontWeight.SemiBold) },
                navigationIcon = {
                    IconButton(onClick = onRetour) { Icon(Icons.Default.ArrowBack, contentDescription = "Retour") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond, titleContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)) {
            Card(Modifier.fillMaxWidth().height(300.dp)) {
                Box(Modifier.fillMaxSize()) {
                    Canvas(Modifier.fillMaxSize()) {
                        val vue = calculerVue(piece.murs, size.width, size.height, 46f)
                        dessinerPiece(piece, vue, mesurer)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Stat("Surface", String.format("%.2f m²", piece.surfaceM2()).replace('.', ','))
                        Stat("Périmètre", String.format("%.2f m", piece.perimetreM()).replace('.', ','))
                        Stat("Hauteur", String.format("%.2f m", piece.hauteurM).replace('.', ','))
                    }
                    if (score != null) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                            val couleur = when {
                                score.total >= 85 -> VertValide
                                score.total >= 70 -> VertClair
                                score.total >= 50 -> OrangePartiel
                                else -> RougeAlerte
                            }
                            Text("Qualité ${score.total}/100", fontWeight = FontWeight.Bold, color = couleur)
                            Spacer(Modifier.size(8.dp))
                            Text(score.libelle(), color = couleur)
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Tronçons ${score.tronconsValidesPct} % · angles ${score.anglesValidesPct} % · confiance ${score.confianceMoyennePct} % · bouclage ${String.format("%.1f", score.ecartBouclageCm).replace('.', ',')} cm",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (score.total < 50) {
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Plan insuffisant : complétez le relevé ou corrigez-le à la main avant d'exporter en PDF.",
                                style = MaterialTheme.typography.bodySmall, color = RougeAlerte
                            )
                        }
                    }
                    val nord = piece.nord
                    if (nord != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Nord ${nord.statut} : ${String.format("%.1f", nord.angleAxeXDeg).replace('.', ',')}° / X · dispersion ${String.format("%.1f", nord.dispersionDeg).replace('.', ',')}° (${nord.mesuresValides} mesures)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    piece.echelle?.let { e ->
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Contrôle d'échelle : écart ${String.format("%.2f", e.ecartPct).replace('.', ',')} % (${e.statut})",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (e.statut == "correct") VertValide else OrangePartiel
                        )
                    }
                    if (piece.pointsInteret.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "${piece.pointsInteret.size} point(s) d'intérêt",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onEditer, modifier = Modifier.weight(1f)) { Text("Éditer") }
                Button(onClick = onVue3D, modifier = Modifier.weight(1f)) { Text("Vue 3D") }
            }
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onMetre, modifier = Modifier.weight(1f)) { Text("Métré") }
                OutlinedButton(onClick = onExports, modifier = Modifier.weight(1f)) { Text("Exports") }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Cotes indicatives : ce relevé ne constitue pas un mesurage au sens de la loi Carrez ni un relevé de géomètre.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun Stat(libelle: String, valeur: String) {
    Column {
        Text(libelle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(valeur, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
    }
}
