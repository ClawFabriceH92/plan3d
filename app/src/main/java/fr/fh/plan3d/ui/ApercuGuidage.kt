package fr.fh.plan3d.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/**
 * Aperçu statique des flèches de guidage superposées à l'image pendant le scan :
 * permet de comprendre les consignes sans avoir à lancer une capture AR.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ApercuGuidageScreen(onRetour: () -> Unit) {
    val exemples = listOf(
        Consigne("Avancez · 2,4 m", SensFleche.AVANT, 2.4, null, "AVANCEZ"),
        Consigne("Tournez à droite · 1,8 m", SensFleche.TOURNE_DROITE, 1.8, null, "TOURNEZ_DROITE"),
        Consigne("Tournez à gauche · 1,8 m", SensFleche.TOURNE_GAUCHE, 1.8, null, "TOURNEZ_GAUCHE"),
        Consigne("Retournez-vous", SensFleche.DEMI_TOUR, 3.0, null, "RETOURNEZ_VOUS"),
        Consigne("Reculez d'un pas", SensFleche.ARRIERE, 0.4, null, "RECULEZ"),
        Consigne("Relevez le téléphone", SensFleche.HAUT, 0.0, null, "VISEZ_HAUT"),
        Consigne("Visez plus bas, jusqu'au sol", SensFleche.BAS, 0.0, null, "VISEZ_BAS"),
        Consigne("Avancez vers le coin suivant, puis « Relever un angle »", SensFleche.AVANT, 0.0, null, "INIT")
    )
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Aperçu du guidage") },
                navigationIcon = { IconButton(onClick = onRetour) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Retour") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond, titleContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)
        ) {
            Text(
                "Ces flèches s'affichent par-dessus l'image caméra pendant le scan. Elles indiquent la prochaine action à faire ; la pastille donne la distance à parcourir.",
                style = MaterialTheme.typography.bodyMedium
            )
            Spacer(Modifier.height(12.dp))
            exemples.forEach { c ->
                Box(
                    Modifier.fillMaxWidth().height(230.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF2B2F33), Color(0xFF565B60), Color(0xFF3A3E42))
                            )
                        )
                ) {
                    SaisieFleches(snapshot = fr.fh.plan3d.capture.ArSnapshot(trackingOk = true), consigne = c, margeTexteBas = 14.dp)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}
