package fr.fh.plan3d.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.fh.plan3d.data.PlanStore
import fr.fh.plan3d.model.Level
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Project
import fr.fh.plan3d.model.Wall
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.update.AutoUpdater
import fr.fh.plan3d.update.UpdateManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

sealed interface Route {
    data object Accueil : Route
    data class Projet(val projetId: String) : Route
    data class PieceDetail(val projetId: String, val niveauId: String, val pieceId: String) : Route
    data class Edition(val projetId: String, val niveauId: String, val pieceId: String) : Route
    data class CaptureAr(val projetId: String, val niveauId: String, val pieceId: String) : Route
    data class SaisieManuelle(val projetId: String, val niveauId: String, val pieceId: String) : Route
    data class Vue3D(val projetId: String, val niveauId: String, val pieceId: String) : Route
    data class Exports(val projetId: String, val niveauId: String, val pieceId: String) : Route
    data class Metre(val projetId: String, val niveauId: String, val pieceId: String) : Route
    data object Reglages : Route
data object Apercu : Route
}

fun nouvellePiece(nom: String, type: String, hauteur: Double): Piece = Piece(
    id = UUID.randomUUID().toString(),
    nom = nom,
    type = type,
    hauteurM = hauteur,
    date = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.FRANCE).format(Date()),
    telephone = listOfNotNull(android.os.Build.MANUFACTURER, android.os.Build.MODEL)
        .joinToString(" ").trim()
)

/** Pièce de démonstration : salon 4,12 x 3,00 avec porte et fenêtre. */
fun pieceDemo(nom: String = "Séjour (exemple)"): Piece {
    val p = nouvellePiece(nom, "sejour", 2.52)
    val a = Pt(0.0, 0.0); val b = Pt(4.12, 0.0); val c = Pt(4.12, 3.0); val d = Pt(0.0, 3.0)
    p.murs.add(Wall("m1", a, b))
    p.murs.add(Wall("m2", b, c))
    p.murs.add(Wall("m3", c, d))
    p.murs.add(Wall("m4", d, a))
    p.ouvertures.add(
        fr.fh.plan3d.model.Opening("o1", "m1", "fenetre", 1.2, 1.20, 1.35, 0.85)
    )
    p.ouvertures.add(
        fr.fh.plan3d.model.Opening("o2", "m3", "porte", 0.4, 0.83, 2.04, 0.0)
    )
    p.nord = fr.fh.plan3d.model.NordInfo(angleAxeXDeg = 37.5, dispersionDeg = 4.2, mesuresValides = 6, statut = "fiable")
    return p
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Plan3DApp() {
    val ctx = LocalContext.current
    val projets = remember { mutableStateListOf<Project>() }
    var route by remember { mutableStateOf<Route>(Route.Accueil) }

    fun recharger() {
        projets.clear()
        projets.addAll(PlanStore.lister(ctx))
    }
    LaunchedEffect(Unit) { recharger() }

    BackHandler(enabled = route != Route.Accueil) {
        route = when (val r = route) {
            is Route.Projet -> Route.Accueil
            is Route.PieceDetail -> Route.Projet(r.projetId)
            is Route.Edition -> Route.PieceDetail(r.projetId, r.niveauId, r.pieceId)
            is Route.CaptureAr -> Route.Projet(r.projetId)
            is Route.SaisieManuelle -> Route.Projet(r.projetId)
            is Route.Vue3D -> Route.PieceDetail(r.projetId, r.niveauId, r.pieceId)
            is Route.Exports -> Route.PieceDetail(r.projetId, r.niveauId, r.pieceId)
            is Route.Metre -> Route.PieceDetail(r.projetId, r.niveauId, r.pieceId)
            Route.Apercu -> Route.Reglages
            else -> Route.Accueil
        }
    }

    fun trouverProjet(id: String): Project? = projets.firstOrNull { it.id == id }
    fun trouverNiveau(p: Project?, id: String): Level? = p?.niveaux?.firstOrNull { it.id == id }
    fun trouverPiece(p: Project?, n: String, pieceId: String): Piece? =
        trouverNiveau(p, n)?.pieces?.firstOrNull { it.id == pieceId }

    when (val r = route) {
        Route.Accueil -> AccueilScreen(
            projets = projets,
            onOuvrir = { route = Route.Projet(it.id) },
            onNouveau = { nom ->
                val p = Project(
                    id = UUID.randomUUID().toString(),
                    nom = nom,
                    creeLe = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.FRANCE).format(Date())
                )
                p.niveaux.add(Level(id = UUID.randomUUID().toString(), nom = "RDC"))
                PlanStore.enregistrer(ctx, p)
                projets.add(0, p)
                route = Route.Projet(p.id)
            },
            onSupprimer = { p ->
                PlanStore.supprimer(ctx, p)
                projets.remove(p)
            },
            onReglages = { route = Route.Reglages }
        )

        is Route.Projet -> {
            val projet = trouverProjet(r.projetId)
            if (projet == null) {
                LaunchedEffect(Unit) { route = Route.Accueil }
            } else {
                ProjetScreen(
                    projet = projet,
                    onRetour = { route = Route.Accueil },
                    onPiece = { nid, pid -> route = Route.PieceDetail(projet.id, nid, pid) },
                    onNouvellePiece = { niveau, piece, mode ->
                        niveau.pieces.add(piece)
                        PlanStore.enregistrer(ctx, projet)
                        route = when (mode) {
                            "ar" -> Route.CaptureAr(projet.id, niveau.id, piece.id)
                            "demo" -> Route.PieceDetail(projet.id, niveau.id, piece.id)
                            else -> Route.SaisieManuelle(projet.id, niveau.id, piece.id)
                        }
                    },
                    onNouveauNiveau = { nom ->
                        projet.niveaux.add(Level(id = UUID.randomUUID().toString(), nom = nom))
                        PlanStore.enregistrer(ctx, projet)
                    },
                    onSupprimerPiece = { niveau, piece ->
                        niveau.pieces.remove(piece)
                        PlanStore.enregistrer(ctx, projet)
                    }
                )
            }
        }

        is Route.PieceDetail -> {
            val projet = trouverProjet(r.projetId)
            val piece = trouverPiece(projet, r.niveauId, r.pieceId)
            if (projet == null || piece == null) {
                LaunchedEffect(Unit) { route = Route.Accueil }
            } else {
                ReviewScreen(
                    piece = piece,
                    onRetour = { PlanStore.enregistrer(ctx, projet); route = Route.Projet(projet.id) },
                    onEditer = { PlanStore.enregistrer(ctx, projet); route = Route.Edition(projet.id, r.niveauId, r.pieceId) },
                    onVue3D = { PlanStore.enregistrer(ctx, projet); route = Route.Vue3D(projet.id, r.niveauId, r.pieceId) },
                    onExports = { PlanStore.enregistrer(ctx, projet); route = Route.Exports(projet.id, r.niveauId, r.pieceId) },
                    onMetre = { PlanStore.enregistrer(ctx, projet); route = Route.Metre(projet.id, r.niveauId, r.pieceId) },
                    onEnregistrer = { PlanStore.enregistrer(ctx, projet) }
                )
            }
        }

        is Route.Edition -> {
            val projet = trouverProjet(r.projetId)
            val piece = trouverPiece(projet, r.niveauId, r.pieceId)
            if (projet == null || piece == null) {
                LaunchedEffect(Unit) { route = Route.Accueil }
            } else {
                EditionScreen(
                    piece = piece,
                    onRetour = { PlanStore.enregistrer(ctx, projet); route = Route.PieceDetail(projet.id, r.niveauId, r.pieceId) }
                )
            }
        }

        is Route.CaptureAr -> {
            val projet = trouverProjet(r.projetId)
            val piece = trouverPiece(projet, r.niveauId, r.pieceId)
            if (projet == null || piece == null) {
                LaunchedEffect(Unit) { route = Route.Accueil }
            } else {
                CaptureArScreen(
                    piece = piece,
                    onAnnuler = {
                        trouverNiveau(projet, r.niveauId)?.pieces?.remove(piece)
                        PlanStore.enregistrer(ctx, projet)
                        route = Route.Projet(projet.id)
                    },
                    onTermine = {
                        PlanStore.enregistrer(ctx, projet)
                        route = Route.PieceDetail(projet.id, r.niveauId, r.pieceId)
                    },
                    onManuel = { route = Route.SaisieManuelle(projet.id, r.niveauId, r.pieceId) }
                )
            }
        }

        is Route.SaisieManuelle -> {
            val projet = trouverProjet(r.projetId)
            val piece = trouverPiece(projet, r.niveauId, r.pieceId)
            if (projet == null || piece == null) {
                LaunchedEffect(Unit) { route = Route.Accueil }
            } else {
                SaisieManuelleScreen(
                    piece = piece,
                    onRetour = { PlanStore.enregistrer(ctx, projet); route = Route.Projet(projet.id) },
                    onValider = { PlanStore.enregistrer(ctx, projet); route = Route.PieceDetail(projet.id, r.niveauId, r.pieceId) }
                )
            }
        }

        is Route.Vue3D -> {
            val projet = trouverProjet(r.projetId)
            val piece = trouverPiece(projet, r.niveauId, r.pieceId)
            if (piece == null) LaunchedEffect(Unit) { route = Route.Accueil }
            else Vue3DScreen(piece = piece, onRetour = { route = Route.PieceDetail(r.projetId, r.niveauId, r.pieceId) })
        }

        is Route.Exports -> {
            val projet = trouverProjet(r.projetId)
            val piece = trouverPiece(projet, r.niveauId, r.pieceId)
            if (projet == null || piece == null) LaunchedEffect(Unit) { route = Route.Accueil }
            else ExportsScreen(
                projet = projet, piece = piece,
                onRetour = { route = Route.PieceDetail(projet.id, r.niveauId, r.pieceId) }
            )
        }

        is Route.Metre -> {
            val projet = trouverProjet(r.projetId)
            val piece = trouverPiece(projet, r.niveauId, r.pieceId)
            if (piece == null) LaunchedEffect(Unit) { route = Route.Accueil }
            else MetreScreen(
                piece = piece,
                niveau = trouverNiveau(projet, r.niveauId)?.nom ?: "",
                onRetour = { route = Route.PieceDetail(r.projetId, r.niveauId, r.pieceId) }
            )
        }

        Route.Reglages -> ReglagesScreen(onRetour = { route = Route.Accueil }, onApercu = { route = Route.Apercu })
        Route.Apercu -> ApercuGuidageScreen(onRetour = { route = Route.Reglages })
    }

    DialogueMiseAJour()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccueilScreen(
    projets: List<Project>,
    onOuvrir: (Project) -> Unit,
    onNouveau: (String) -> Unit,
    onSupprimer: (Project) -> Unit,
    onReglages: () -> Unit
) {
    var dialogue by remember { mutableStateOf(false) }
    var nom by remember { mutableStateOf("") }
    var aSupprimer by remember { mutableStateOf<Project?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Plan3D", fontWeight = FontWeight.Bold) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond,
                    titleContentColor = Color.White,
                    actionIconContentColor = Color.White
                ),
                actions = {
                    IconButton(onClick = onReglages) {
                        Icon(Icons.Default.Settings, contentDescription = "Réglages")
                    }
                }
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { nom = ""; dialogue = true },
                containerColor = OrangePlan,
                contentColor = Color.Black
            ) {
                Icon(Icons.Default.Add, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Nouveau projet")
            }
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (projets.isEmpty()) {
                Column(
                    Modifier.fillMaxSize().padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("Aucun relevé", style = MaterialTheme.typography.titleLarge)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Créez un projet, puis une pièce : scan guidé à la caméra (ARCore) ou saisie manuelle des angles.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(
                    Modifier.fillMaxSize().padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(projets, key = { it.id }) { p ->
                        Card(
                            Modifier.fillMaxWidth().clickable { onOuvrir(p) }
                        ) {
                            Row(
                                Modifier.fillMaxWidth().padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.nom, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                    val pieces = p.niveaux.sumOf { it.pieces.size }
                                    Text(
                                        "$pieces pièce(s) · ${p.creeLe.take(10)}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { aSupprimer = p }) { Text("Supprimer") }
                            }
                        }
                    }
                    item { Spacer(Modifier.height(72.dp)) }
                }
            }
        }
    }

    if (dialogue) {
        AlertDialog(
            onDismissRequest = { dialogue = false },
            title = { Text("Nouveau projet") },
            text = {
                OutlinedTextField(
                    value = nom,
                    onValueChange = { nom = it },
                    label = { Text("Nom du projet (ex. Appartement Asnières)") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val n = nom.trim().ifEmpty { "Projet" }
                        dialogue = false
                        onNouveau(n)
                    }
                ) { Text("Créer") }
            },
            dismissButton = { TextButton(onClick = { dialogue = false }) { Text("Annuler") } }
        )
    }

    aSupprimer?.let { p ->
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            title = { Text("Supprimer « ${p.nom} » ?") },
            text = { Text("Tous les relevés de ce projet seront effacés du téléphone. Action irréversible.") },
            confirmButton = {
                TextButton(onClick = { aSupprimer = null; onSupprimer(p) }) {
                    Text("Supprimer", color = RougeAlerte)
                }
            },
            dismissButton = { TextButton(onClick = { aSupprimer = null }) { Text("Annuler") } }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjetScreen(
    projet: Project,
    onRetour: () -> Unit,
    onPiece: (String, String) -> Unit,
    onNouvellePiece: (Level, Piece, String) -> Unit,
    onNouveauNiveau: (String) -> Unit,
    onSupprimerPiece: (Level, Piece) -> Unit
) {
    var niveauActif by remember { mutableStateOf(projet.niveaux.firstOrNull()) }
    var dialoguePiece by remember { mutableStateOf(false) }
    var dialogueNiveau by remember { mutableStateOf(false) }
    var nomPiece by remember { mutableStateOf("") }
    var typePiece by remember { mutableStateOf("sejour") }
    var hauteur by remember { mutableStateOf("2.50") }
    var aSupprimer by remember { mutableStateOf<Pair<Level, Piece>?>(null) }
    var erreur by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(projet.niveaux.size) {
        if (niveauActif == null || projet.niveaux.none { it.id == niveauActif?.id }) {
            niveauActif = projet.niveaux.firstOrNull()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(projet.nom, fontWeight = FontWeight.SemiBold, fontSize = 18.sp) },
                navigationIcon = {
                    IconButton(onClick = onRetour) { Icon(Icons.Default.ArrowBack, contentDescription = "Retour") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond,
                    titleContentColor = Color.White,
                    navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Niveau", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.size(10.dp))
                projet.niveaux.forEach { n ->
                    val actif = n.id == niveauActif?.id
                    if (actif) {
                        Button(onClick = { niveauActif = n }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                            Text(n.nom)
                        }
                    } else {
                        OutlinedButton(onClick = { niveauActif = n }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 14.dp, vertical = 4.dp)) {
                            Text(n.nom)
                        }
                    }
                    Spacer(Modifier.size(8.dp))
                }
                TextButton(onClick = { dialogueNiveau = true }) { Text("+ Niveau") }
            }

            val niveau = niveauActif
            if (niveau != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "${niveau.pieces.size} pièce(s) · ${String.format("%.2f", niveau.pieces.sumOf { it.surfaceM2() }).replace('.', ',')} m²",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))

                if (niveau.pieces.isEmpty()) {
                    Text(
                        "Aucune pièce dans ce niveau. Ajoutez-en une avec le bouton ci-dessous.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                }

                niveau.pieces.forEach { piece ->
                    Card(
                        Modifier.fillMaxWidth().padding(bottom = 10.dp).clickable { onPiece(niveau.id, piece.id) }
                    ) {
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(piece.nom, fontWeight = FontWeight.SemiBold)
                                val score = piece.score
                                val info = buildString {
                                    append(String.format("%.2f", piece.surfaceM2()).replace('.', ','))
                                    append(" m²")
                                    if (piece.murs.isNotEmpty()) append(" · H ${String.format("%.2f", piece.hauteurM).replace('.', ',')} m")
                                    if (score != null) append(" · ${score.total}/100 ${score.libelle()}")
                                }
                                Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { aSupprimer = niveau to piece }) {
                                Icon(Icons.Default.Edit, contentDescription = "Supprimer", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }

                Spacer(Modifier.height(8.dp))
                Button(
                    onClick = { nomPiece = ""; erreur = null; dialoguePiece = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Nouvelle pièce")
                }
            }
        }
    }

    if (dialogueNiveau) {
        var nom by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { dialogueNiveau = false },
            title = { Text("Nouveau niveau") },
            text = {
                OutlinedTextField(nom, { nom = it }, label = { Text("Nom (ex. R+1)") }, singleLine = true)
            },
            confirmButton = {
                TextButton(onClick = {
                    val n = nom.trim().ifEmpty { "Niveau" }
                    dialogueNiveau = false
                    onNouveauNiveau(n)
                }) { Text("Créer") }
            },
            dismissButton = { TextButton(onClick = { dialogueNiveau = false }) { Text("Annuler") } }
        )
    }

    if (dialoguePiece) {
        val niveau = niveauActif
        AlertDialog(
            onDismissRequest = { dialoguePiece = false },
            title = { Text("Nouvelle pièce") },
            text = {
                Column {
                    OutlinedTextField(
                        nomPiece, { nomPiece = it },
                        label = { Text("Nom (ex. Séjour)") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Type", style = MaterialTheme.typography.labelMedium)
                    val types = listOf("sejour" to "Séjour", "chambre" to "Chambre", "cuisine" to "Cuisine", "sdb" to "Salle de bains", "wc" to "WC", "couloir" to "Couloir", "autre" to "Autre")
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // Deux lignes de puces pour rester lisible sur téléphone
                    }
                    types.chunked(4).forEach { ligne ->
                        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ligne.forEach { (code, libelle) ->
                                val sel = typePiece == code
                                if (sel) Button(onClick = { typePiece = code }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)) { Text(libelle, fontSize = 12.sp) }
                                else OutlinedButton(onClick = { typePiece = code }, contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 8.dp, vertical = 2.dp)) { Text(libelle, fontSize = 12.sp) }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        hauteur, { hauteur = it },
                        label = { Text("Hauteur sous plafond (m)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    erreur?.let {
                        Spacer(Modifier.height(6.dp))
                        Text(it, color = RougeAlerte, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                if (niveau != null) {
                    TextButton(onClick = {
                        val h = hauteur.replace(',', '.').toDoubleOrNull()
                        if (h == null || h < 1.5 || h > 6.0) {
                            erreur = "Hauteur invalide (entre 1,50 et 6 m)."
                        } else {
                            dialoguePiece = false
                            onNouvellePiece(niveau, nouvellePiece(nomPiece.trim().ifEmpty { "Pièce" }, typePiece, h), "manuel")
                        }
                    }) { Text("Saisie manuelle") }
                }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { dialoguePiece = false }) { Text("Annuler") }
                    if (niveau != null) {
                        TextButton(onClick = {
                            val h = hauteur.replace(',', '.').toDoubleOrNull()
                            if (h == null || h < 1.5 || h > 6.0) {
                                erreur = "Hauteur invalide (entre 1,50 et 6 m)."
                            } else {
                                dialoguePiece = false
                                onNouvellePiece(niveau, nouvellePiece(nomPiece.trim().ifEmpty { "Pièce" }, typePiece, h), "ar")
                            }
                        }) { Text("Scanner (AR)") }
                    }
                }
            }
        )
    }

    aSupprimer?.let { (niveau, piece) ->
        AlertDialog(
            onDismissRequest = { aSupprimer = null },
            title = { Text("Supprimer « ${piece.nom} » ?") },
            text = { Text("Le relevé de cette pièce sera effacé. Action irréversible.") },
            confirmButton = {
                TextButton(onClick = { aSupprimer = null; onSupprimerPiece(niveau, piece) }) {
                    Text("Supprimer", color = RougeAlerte)
                }
            },
            dismissButton = { TextButton(onClick = { aSupprimer = null }) { Text("Annuler") } }
        )
    }
}

@Composable
fun DialogueMiseAJour() {
    val ctx = LocalContext.current
    val etat by UpdateManager.state.collectAsState()
    val portee = rememberCoroutineScope()
    when (val e = etat) {
        is UpdateManager.State.Available -> AlertDialog(
            onDismissRequest = { UpdateManager.dismiss() },
            title = { Text("Mise à jour disponible") },
            text = { Text("Plan3D ${e.version} est disponible.${if (e.notes.isNotBlank()) "\n${e.notes}" else ""}") },
            confirmButton = {
                TextButton(onClick = { UpdateManager.download(ctx) }) { Text("Télécharger") }
            },
            dismissButton = { TextButton(onClick = { UpdateManager.dismiss() }) { Text("Plus tard") } }
        )
        is UpdateManager.State.ReadyToInstall -> AlertDialog(
            onDismissRequest = { UpdateManager.dismiss() },
            title = { Text("Prêt à installer") },
            text = { Text("Plan3D ${e.version} est téléchargé. Android demandera une confirmation.") },
            confirmButton = {
                TextButton(onClick = {
                    if (UpdateManager.canInstall(ctx)) UpdateManager.install(ctx) else UpdateManager.openInstallSettings(ctx)
                }) { Text("Installer") }
            },
            dismissButton = { TextButton(onClick = { UpdateManager.dismiss() }) { Text("Plus tard") } }
        )
        is UpdateManager.State.Downloading -> AlertDialog(
            onDismissRequest = { },
            title = { Text("Téléchargement de ${e.version}") },
            text = { Text("${(e.progress * 100).toInt()} %") },
            confirmButton = { TextButton(onClick = { }) { Text("Patienter") } }
        )
        else -> Unit
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReglagesScreen(onRetour: () -> Unit, onApercu: () -> Unit = {}) {
    val ctx = LocalContext.current
    val etat by UpdateManager.state.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Réglages") },
                navigationIcon = { IconButton(onClick = onRetour) { Icon(Icons.Default.ArrowBack, contentDescription = "Retour") } },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = VertProfond, titleContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Text("Application", fontWeight = FontWeight.SemiBold)
            Text("Plan3D ${fr.fh.plan3d.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "Cotes indicatives : le relevé ne constitue pas un mesurage au sens de la loi Carrez ni un relevé de géomètre.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(18.dp))
            Text("Mise à jour", fontWeight = FontWeight.SemiBold)
            val statut = when (val e = etat) {
                is UpdateManager.State.UpToDate -> "À jour (${e.version})"
                is UpdateManager.State.Available -> "Version ${e.version} disponible"
                is UpdateManager.State.Downloading -> "Téléchargement ${(e.progress * 100).toInt()} %"
                is UpdateManager.State.ReadyToInstall -> "Version ${e.version} prête à installer"
                is UpdateManager.State.Failed -> "Échec : ${e.detail ?: "erreur inconnue"}"
                else -> "Appuyez pour vérifier"
            }
            Spacer(Modifier.height(6.dp))
            Text(statut)
            Spacer(Modifier.height(8.dp))
            Button(onClick = { UpdateManager.checkNow() }) {
                Icon(Icons.Default.Refresh, contentDescription = null)
                Spacer(Modifier.size(6.dp))
                Text("Vérifier maintenant")
            }
            val e = etat
            if (e is UpdateManager.State.Available) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = { UpdateManager.download(ctx) }) { Text("Télécharger ${e.version}") }
            }
            if (e is UpdateManager.State.ReadyToInstall) {
                Spacer(Modifier.height(8.dp))
                Button(onClick = {
                    if (UpdateManager.canInstall(ctx)) UpdateManager.install(ctx) else UpdateManager.openInstallSettings(ctx)
                }) { Text("Installer") }
            }
            Spacer(Modifier.height(22.dp))
            Text("Confidentialité", fontWeight = FontWeight.SemiBold)
            Text(
                "Les relevés restent dans le stockage privé de l'application. Aucun outil d'analyse, aucune publicité. Seule la mise à jour télécharge un fichier depuis GitHub.",
                style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
            Text("Matériel", fontWeight = FontWeight.SemiBold)
            val cap = remember { fr.fh.plan3d.capture.ArCompatibilite.verifier(ctx) }
            Text("Niveau ${cap.niveau} : ${cap.message}", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(18.dp))
            Text("Guidage", fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(onClick = onApercu) { Text("Aperçu des flèches de guidage") }
        }
    }
}
