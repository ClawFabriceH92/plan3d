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
import fr.fh.plan3d.export.PlanCsv
import fr.fh.plan3d.export.PlanDxf
import fr.fh.plan3d.export.PlanGltf
import fr.fh.plan3d.export.PlanJson
import fr.fh.plan3d.export.PlanPdf
import fr.fh.plan3d.export.PlanSvg
import fr.fh.plan3d.metre.Metre
import fr.fh.plan3d.metre.RegleDeduction
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Project
import fr.fh.plan3d.util.Diag
import java.io.File

/** Exports de la pièce : PDF, SVG, DXF, JSON, CSV, glTF/GLB, OBJ, metre.json. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportsScreen(projet: Project, piece: Piece, onRetour: () -> Unit) {
    val ctx = LocalContext.current
    var derniereSortie by remember { mutableStateOf<String?>(null) }

    fun partager(fichier: File, mime: String) {
        try {
            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", fichier)
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = mime
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            ctx.startActivity(Intent.createChooser(intent, "Partager ${fichier.name}"))
        } catch (e: Exception) {
            Diag.record("export/partage", e)
            derniereSortie = "Partage impossible : ${e.message}"
        }
    }

    fun exporter(libelle: String, nom: String, mime: String, contenu: () -> ByteArray) {
        try {
            val f = PlanStore.ecrireExport(ctx, nom, contenu())
            derniereSortie = "$libelle : ${f.name} (${f.length() / 1024} Ko)"
            partager(f, mime)
        } catch (e: Exception) {
            Diag.record("export/$libelle", e)
            derniereSortie = "Échec $libelle : ${e.message}"
        }
    }

    val base = piece.nom.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifEmpty { "piece" }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Exports · ${piece.nom}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onRetour) { Icon(Icons.Default.ArrowBack, contentDescription = "Retour") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond, titleContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
            Text(
                "Chaque export est écrit dans le stockage privé de l'application puis proposé au partage Android.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))

            val exports = listOf(
                Triple("PDF", "Plan coté, cartouche, métré et rapport") { exporter("PDF", "$base-plan.pdf", "application/pdf") { PlanPdf.exporter(piece) } },
                Triple("SVG", "Plan vectoriel, calques séparés") { exporter("SVG", "$base-plan.svg", "image/svg+xml") { PlanSvg.exporter(piece).toByteArray() } },
                Triple("DXF", "Plan pour logiciel de DAO (mètres)") { exporter("DXF", "$base-plan.dxf", "application/dxf") { PlanDxf.exporter(piece).toByteArray() } },
                Triple("JSON", "Modèle natif complet, réimportable") { exporter("JSON", "$base-plan3d.json", "application/json") { PlanJson.exporter(piece, projet).toByteArray() } },
                Triple("CSV", "Tableau des pièces") { exporter("CSV", "$base-pieces.csv", "text/csv") { PlanCsv.exporter(listOf(piece)).toByteArray() } },
                Triple("glTF / GLB", "Modèle 3D (murs extrudés)") { exporter("GLB", "$base-modele.glb", "model/gltf-binary") { PlanGltf.exporterGlb(piece) } },
                Triple("OBJ", "Modèle 3D + MTL") {
                    try {
                        val mtl = PlanStore.ecrireExportTexte(ctx, "$base.mtl", PlanGltf.exporterMtl())
                        val obj = PlanStore.ecrireExportTexte(ctx, "$base.obj", PlanGltf.exporterObj(piece))
                        derniereSortie = "OBJ : ${obj.name} + ${mtl.name}"
                        partager(obj, "model/obj")
                    } catch (e: Exception) {
                        Diag.record("export/obj", e)
                        derniereSortie = "Échec OBJ : ${e.message}"
                    }
                },
                Triple("metre.json", "Métré pour l'application de devis") {
                    exporter("metre.json", "$base-metre.json", "application/json") {
                        Metre.jsonProjet(projet.nom, listOf(Metre.calculer(piece, RegleDeduction.TOUTES, 0.0, "RDC")), RegleDeduction.TOUTES).toByteArray()
                    }
                }
            )

            exports.forEach { (titre, description, action) ->
                Card(Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(titre, fontWeight = FontWeight.SemiBold)
                            Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Button(onClick = action) { Text("Exporter") }
                    }
                }
            }

            derniereSortie?.let {
                Spacer(Modifier.height(4.dp))
                Text(it, fontSize = 12.sp, color = VertClair, fontWeight = FontWeight.Medium)
            }
            Spacer(Modifier.height(14.dp))
            Text(
                "Avertissement : cotes indicatives. Le relevé ne constitue pas un mesurage au sens de la loi Carrez ni un relevé de géomètre.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
