package fr.fh.plan3d.ui

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import fr.fh.plan3d.data.PlanStore
import fr.fh.plan3d.metre.Metre
import fr.fh.plan3d.metre.MetrePiece
import fr.fh.plan3d.metre.RegleDeduction
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.util.Diag
import java.util.Locale

/** Métré automatique de la pièce et export metre.json (EF-150 à EF-153). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetreScreen(piece: Piece, niveau: String, onRetour: () -> Unit) {
    val ctx = LocalContext.current
    var regle by remember { mutableStateOf(RegleDeduction.TOUTES) }
    var info by remember { mutableStateOf<String?>(null) }
    val incertitude = piece.echelle?.let { kotlin.math.abs(it.ecartPct) } ?: 0.0
    val mp: MetrePiece = remember(regle, piece.murs) {
        Metre.calculer(piece, regle, 0.0, niveau, incertitude)
    }

    fun partagerTexte(nom: String, contenu: String) {
        try {
            val f = PlanStore.ecrireExportTexte(ctx, nom, contenu)
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", f)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(intent, "Partager ${f.name}"))
            info = "${f.name} (${f.length()} octets)"
        } catch (e: Exception) {
            Diag.record("metre/partage", e)
            info = "Partage impossible : ${e.message}"
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Métré · ${piece.nom}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onRetour) { Icon(Icons.Default.ArrowBack, contentDescription = "Retour") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond, titleContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = regle == RegleDeduction.TOUTES, onClick = { regle = RegleDeduction.TOUTES }, label = { Text("Toutes les ouvertures déduites") })
                FilterChip(selected = regle == RegleDeduction.AU_DESSUS_SEUIL, onClick = { regle = RegleDeduction.AU_DESSUS_SEUIL }, label = { Text("Seuil (non nul)") })
            }
            Spacer(Modifier.height(10.dp))

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Ligne("Surface de sol", String.format(Locale.FRANCE, "%.2f m²", mp.solM2))
                    Ligne("Surface de plafond", String.format(Locale.FRANCE, "%.2f m²", mp.plafondM2))
                    Ligne("Murs bruts", String.format(Locale.FRANCE, "%.2f m²", mp.mursBrutM2))
                    Ligne("Murs nets", String.format(Locale.FRANCE, "%.2f m²", mp.mursNetM2))
                    Ligne("Linéaire de plinthes", String.format(Locale.FRANCE, "%.2f m", mp.plinthesM))
                    Ligne("Périmètre", String.format(Locale.FRANCE, "%.2f m", mp.perimetreM))
                    Ligne("Volume", String.format(Locale.FRANCE, "%.2f m³", mp.volumeM3))
                    Ligne("Hauteur", String.format(Locale.FRANCE, "%.2f m", piece.hauteurM))
                }
            }

            if (mp.ouvertures.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Ouvertures", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                mp.ouvertures.forEach { o ->
                    Text(
                        "${o.type} : ${Math.round(o.largeurM * 100)} x ${Math.round(o.hauteurM * 100)} cm" +
                            if (o.allegeM > 0.01) " (allège ${Math.round(o.allegeM * 100)} cm)" else "",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (mp.pointsInteret.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Points d'intérêt", fontWeight = FontWeight.SemiBold)
                mp.pointsInteret.forEach { (type, nombre) ->
                    Text("${libellePoi(type)} : $nombre", style = MaterialTheme.typography.bodySmall)
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        partagerTexte(
                            "metre.json",
                            Metre.jsonProjet(piece.nom, listOf(mp), regle, 0.0)
                        )
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("metre.json") }
                Button(
                    onClick = { partagerTexte("metre.csv", Metre.versCsv(listOf(mp))) },
                    modifier = Modifier.weight(1f)
                ) { Text("CSV") }
            }
            info?.let {
                Spacer(Modifier.height(8.dp))
                Text(it, fontSize = 12.sp, color = VertClair)
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "Surface de plafond supposée égale à la surface de sol (plafond plan). Déduction des ouvertures selon la règle choisie.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun Ligne(libelle: String, valeur: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(libelle, style = MaterialTheme.typography.bodyMedium)
        Text(valeur, fontWeight = FontWeight.SemiBold)
    }
}
