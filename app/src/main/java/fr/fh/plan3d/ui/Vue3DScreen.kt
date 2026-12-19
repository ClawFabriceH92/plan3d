package fr.fh.plan3d.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.view3d.CameraOrbite
import fr.fh.plan3d.view3d.Generateur3D
import fr.fh.plan3d.view3d.Rendu3D

/** Visualisation 3D : mode architectural (murs extrudés, ouvertures percées) ou maillage. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Vue3DScreen(piece: Piece, onRetour: () -> Unit) {
    var modeArchitectural by remember { mutableStateOf(true) }
    val modele = remember(modeArchitectural, piece.murs) {
        if (modeArchitectural) Generateur3D.architectural(piece) else Generateur3D.maillageBrut(piece)
    }
    val camera = remember { CameraOrbite() }
    var version by remember { mutableStateOf(0) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Vue 3D · ${piece.nom}", fontSize = 16.sp, fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onRetour) { Icon(Icons.Default.ArrowBack, contentDescription = "Retour") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond, titleContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                Canvas(
                    Modifier.fillMaxSize()
                        .pointerInput(Unit) {
                            detectTransformGestures { _, pan, zoom, rotation ->
                                camera.orbiter(pan.x * 0.3, -pan.y * 0.3)
                                camera.zoomer(1.0 / zoom.coerceIn(0.7f, 1.4f))
                                version++
                            }
                        }
                        .pointerInput(Unit) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                camera.orbiter(drag.x * 0.35, -drag.y * 0.35)
                                version++
                            }
                        }
                ) {
                    val v = version
                    if (v < 0) return@Canvas
                    val tris = Rendu3D.trier(modele, camera, size.width, size.height)
                    for (t in tris) {
                        val chemin = Path()
                        chemin.moveTo(t.p1.x, t.p1.y)
                        chemin.lineTo(t.p2.x, t.p2.y)
                        chemin.lineTo(t.p3.x, t.p3.y)
                        chemin.close()
                        drawPath(chemin, Color(t.couleur))
                        drawPath(chemin, Color(0x22000000), style = Stroke(0.8f))
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = modeArchitectural, onClick = { modeArchitectural = true }, label = { Text("Architectural") })
                FilterChip(selected = !modeArchitectural, onClick = { modeArchitectural = false }, label = { Text("Maillage") })
                FilterChip(selected = false, onClick = { camera.vueDessus(); version++ }, label = { Text("Dessus") })
                FilterChip(selected = false, onClick = { camera.vueMaisonDePoupee(); version++ }, label = { Text("Maison de poupée") })
            }
            Text(
                "${modele.nbTriangles()} triangles · glissez pour pivoter, pincez pour zoomer",
                Modifier.padding(horizontal = 14.dp, vertical = 4.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(6.dp))
        }
    }
}
