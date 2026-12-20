package fr.fh.plan3d.ui

import android.Manifest
import android.content.pm.PackageManager
import android.media.ToneGenerator
import android.media.AudioManager
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import fr.fh.plan3d.capture.ArCompatibilite
import fr.fh.plan3d.capture.ArSessionHolder
import fr.fh.plan3d.capture.ArSnapshot
import fr.fh.plan3d.capture.ArView
import fr.fh.plan3d.floorplan.CleanOptions
import fr.fh.plan3d.floorplan.FloorplanCleaner
import fr.fh.plan3d.guidance.CoverageMap
import fr.fh.plan3d.guidance.GuidanceEngine
import fr.fh.plan3d.guidance.GuidanceMessage
import fr.fh.plan3d.guidance.GuidanceSignals
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import fr.fh.plan3d.sensors.ChocDetector
import fr.fh.plan3d.sensors.NordCalculator
import fr.fh.plan3d.util.Diag
import java.util.Locale
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

/**
 * Capture guidée ARCore. Le contour est relevé par pointage des angles depuis
 * la position de l'utilisateur (pose ARCore projetée au sol) ; le moteur de
 * guidage suit le suivi, la vitesse, l'éclairage, la profondeur et la couverture
 * des murs en temps réel.
 */
@Composable
fun CaptureArScreen(
    piece: Piece,
    onAnnuler: () -> Unit,
    onTermine: () -> Unit,
    onManuel: () -> Unit
) {
    val ctx = LocalContext.current
    val capacite = remember { ArCompatibilite.verifier(ctx) }
    var permission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permission = it
    }
    LaunchedEffect(Unit) {
        if (!permission && capacite.niveau != "D") launcher.launch(Manifest.permission.CAMERA)
    }

    if (capacite.niveau == "D") {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Scan caméra indisponible", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(capacite.message, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            Button(onClick = onManuel) { Text("Saisie manuelle du plan") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onAnnuler) { Text("Retour") }
        }
        return
    }

    if (!permission) {
        Column(
            Modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("La caméra est nécessaire pour scanner la pièce.", textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text("Autoriser la caméra") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onManuel) { Text("Saisie manuelle") }
            TextButton(onClick = onAnnuler) { Text("Annuler") }
        }
        return
    }

    val holder = remember { ArSessionHolder(ctx) }
    val collecteurNord = remember { fr.fh.plan3d.capture.NordCollector(ctx) }
    val arView = remember { ArView(ctx) }
    val coins = remember { mutableStateListOf<Pt>() }
    val reference = remember { AtomicReference(ArSnapshot()) }
    var snapshot by remember { mutableStateOf(ArSnapshot()) }
    var message by remember { mutableStateOf<GuidanceMessage?>(null) }
    var progression by remember { mutableStateOf(0.0) }
    var enPause by remember { mutableStateOf(false) }
    var afficherAide by remember { mutableStateOf(true) }
    var terminerDemande by remember { mutableStateOf(false) }
    var messageErreur by remember { mutableStateOf<String?>(null) }
    val engine = remember { GuidanceEngine() }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    val tone = remember { runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull() }
    val couverture = remember { mutableStateOf<CoverageMap?>(null) }
    var jointureBas by remember { mutableStateOf(false) }
    var jointureHaut by remember { mutableStateOf(false) }
    var dureeInclinaison by remember { mutableStateOf(0L) }
    var nord by remember { mutableStateOf(fr.fh.plan3d.model.NordInfo()) }
    var aFaitPleinTour by remember { mutableStateOf(false) }
    var nbCoinsCouverts by remember { mutableStateOf(0) }
    var consigne by remember { mutableStateOf<Consigne?>(null) }
    var infoLocale by remember { mutableStateOf<Pair<String, Long>?>(null) }
    var dernierMessageAt by remember { mutableStateOf(0L) }

    DisposableEffect(Unit) {
        var ok = false
        try {
            ok = holder.ouvrir()
            if (ok) {
                holder.reprendre()
                arView.holder = holder
            }
        } catch (e: Exception) {
            Diag.record("capture/ouverture", e)
        }
        if (!ok) messageErreur = "ARCore n'a pas pu démarrer sur ce téléphone."
        val moteurVoix = TextToSpeech(ctx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                tts?.language = Locale.FRENCH
            }
        }
        tts = moteurVoix
        collecteurNord.demarrer()
        onDispose {
            collecteurNord.arreter()
            try { moteurVoix.stop(); moteurVoix.shutdown() } catch (e: Exception) { }
            try { tone?.release() } catch (e: Exception) { }
            holder.pause()
            holder.fermer()
        }
    }

    // Cycle de vie : la vue GL et la session ARCore doivent être suspendues/reprises
    // avec l'activité, sinon l'aperçu caméra reste noir au retour au premier plan.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observateur = LifecycleEventObserver { _, evenement ->
            when (evenement) {
                Lifecycle.Event.ON_RESUME -> {
                    try { arView.onResume() } catch (e: Exception) { Diag.record("capture/resume-gl", e) }
                    holder.reprendre()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    holder.pause()
                    try { arView.onPause() } catch (e: Exception) { Diag.record("capture/pause-gl", e) }
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(observateur)
        onDispose { lifecycle.removeObserver(observateur) }
    }

    // Boucle UI : lit l'instantané AR et alimente le moteur de guidage (100 ms).
    LaunchedEffect(Unit) {
        var dernierBasChangement = 0L
        var dernierCodeConsigne = ""
        while (true) {
            val s = reference.get()
            snapshot = s
            if (s.trackingOk) collecteurNord.surPosition(s.position.x, s.position.z, s.forward.x, s.forward.z)
            if (enPause || s.failureReason == "NONE" && !s.trackingOk && s.position.x == 0.0 && s.position.y == 0.0 && s.position.z == 0.0) {
                // pas encore d'image
            }
            val murs = mursDepuisCoins(coins)
            if (coins.size >= 3 && coins.size != nbCoinsCouverts) {
                couverture.value = CoverageMap(murs)
                nbCoinsCouverts = coins.size
            }
            val cm = couverture.value
            if (cm != null && s.trackingOk && !enPause) {
                val position = fr.fh.plan3d.model.V3(s.position.x, s.position.y, s.position.z)
                val plan = Pt(s.position.x, s.position.z)
                for (t in cm.troncons()) {
                    val mur = murs.firstOrNull { it.id == t.murId } ?: continue
                    val centre = mur.pointA((t.debutM + t.finM) / 2.0)
                    val vers = Pt(centre.x - plan.x, centre.y - plan.y)
                    val dist = hypot(vers.x, vers.y)
                    if (dist > 0.25 && dist < 5.0) {
                        val n = mur.normale()
                        val incidence = Math.toDegrees(
                            Math.acos(abs((vers.x * n.x + vers.y * n.y) / dist).coerceIn(-1.0, 1.0))
                        )
                        val confiance = s.depth.tauxFiablesPct / 100.0
                        cm.ajouterObservation(
                            murId = t.murId,
                            indexTroncon = t.index,
                            position = position,
                            incidenceDeg = incidence,
                            confiance = confiance,
                            jonctionBas = jointureBas,
                            jonctionHaut = jointureHaut
                        )
                    }
                }
                progression = cm.progression()
            }
            if (s.inclinaisonDeg < -25 && s.trackingOk) {
                if (System.currentTimeMillis() - dernierBasChangement > 500) {
                    jointureBas = true
                    dernierBasChangement = System.currentTimeMillis()
                }
            }
            if (s.inclinaisonDeg > 20 && s.trackingOk) jointureHaut = true

            // Consigne directionnelle superposée (flèches) vers la prochaine zone à filmer.
            val cGeo = if (enPause) null else Consignes.calculer(s, coins.toList(), couverture.value, aFaitPleinTour)

            if (!enPause) {
                val signaux = GuidanceSignals(
                    suiviOk = s.trackingOk,
                    raisonEchec = s.failureReason,
                    vitesseAngulaireDegS = s.vitesseAngulaireDegS,
                    vitesseLineaireMS = s.vitesseLineaireMS,
                    dureeVitesseS = 0.5,
                    choc = s.choc,
                    thermique = s.thermique,
                    distanceMedianeM = s.depth.distanceMedianeM,
                    tauxFiablesPct = s.depth.tauxFiablesPct,
                    profondeurFiable = s.depth.valide,
                    inclinaisonSousHorizonDeg = s.inclinaisonDeg,
                    tronconsCiblesNonVus = cm?.tronconsNonVus() ?: 0,
                    tronconsCiblesPartiels = cm?.tronconsPartiels() ?: 0,
                    tousMursValides = coins.size >= 3 && (cm?.progression() ?: 0.0) >= 0.85,
                    bouclageFait = aFaitPleinTour
                )
                val maintenant = System.currentTimeMillis()
                val m = engine.evaluer(signaux, maintenant)
                // Les messages de suivi/vitesse (priorité 1-2) priment ; les conseils de
                // couverture (priorité 3+) ne s'affichent que si aucune flèche n'est tracée,
                // pour ne pas contredire la direction indiquée.
                val affiche = if (m != null && (m.priorite <= 2 || cGeo == null)) m else null
                if (affiche != null && affiche.code != message?.code) {
                    message = affiche
                    dernierMessageAt = maintenant
                    if (affiche.son == "grave") {
                        runCatching { tone?.startTone(ToneGenerator.TONE_SUP_ERROR, 200) }
                    } else if (affiche.son == "aigu") {
                        runCatching { tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 160) }
                    }
                } else if (affiche == null && message != null && maintenant - dernierMessageAt > 2500) {
                    message = null
                }
                if (affiche != null && affiche.voix.isNotBlank() && engine.doitParler(affiche, maintenant)) {
                    runCatching { tts?.speak(affiche.voix, TextToSpeech.QUEUE_FLUSH, null, affiche.code) }
                }
            }
            // Repli quand aucune cible géométrique n'existe encore : flèche issue du message
            // courant ou de la profondeur, pour toujours avoir une indication à l'écran.
            val nouvelle = if (enPause) null else (cGeo ?: Consignes.repli(s, message))
            consigne = nouvelle
            if ((nouvelle?.code ?: "") != dernierCodeConsigne) {
                dernierCodeConsigne = nouvelle?.code ?: ""
                Diag.record("consigne", "$dernierCodeConsigne · ${nouvelle?.texte ?: "aucune"}")
            }
            kotlinx.coroutines.delay(100)
        }
    }

    Box(Modifier.fillMaxSize()) {
        if (messageErreur == null) {
            AndroidView(
                factory = { arView },
                modifier = Modifier.fillMaxSize(),
                update = { v ->
                    v.onSnapshot = { snap ->
                        reference.set(snap)
                        val accel = snap
                        if (snap.vitesseLineaireMS > 0.0) Unit
                    }
                }
            )
        } else {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(messageErreur ?: "", color = Color.White)
            }
        }

        // Flèches et balise superposées à l'image caméra
        SaisieFleches(snapshot = snapshot, consigne = if (enPause) null else consigne)

        if (!snapshot.imageAffichee && messageErreur == null) {
            val debut = remember { System.currentTimeMillis() }
            val attenteLongue = System.currentTimeMillis() - debut > 5000
            Box(
                Modifier.align(Alignment.Center).backgroundArrondi(Color.Black.copy(alpha = 0.55f)).padding(14.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("Initialisation de la caméra…", color = Color.White, fontSize = 16.sp)
                    if (attenteLongue) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            Diag.lignes().filter { it.contains("ar/") || it.contains("capture/") }.takeLast(3).joinToString("\n"),
                            color = Color(0xFFFFD180), fontSize = 11.sp
                        )
                    }
                }
            }
        }

        // Bandeau de guidage
        Column(Modifier.fillMaxWidth().padding(10.dp)) {
            val maintenant = System.currentTimeMillis()
            val info = infoLocale?.takeIf { maintenant - it.second < 4500 }?.first
            val msg = message
            val texteBandeau: String? = when {
                info != null -> info
                msg != null && msg.priorite <= 2 -> msg.texte
                msg != null && (consigne == null || enPause) -> msg.texte
                snapshot.trackingOk && coins.size < 3 -> "Placez-vous dans un coin, puis touchez « Relever un angle »"
                else -> null
            }
            val enAlerte = msg != null && msg.priorite <= 2 && info == null
            if (texteBandeau != null) {
                Box(
                    Modifier.fillMaxWidth()
                        .backgroundArrondi(if (enAlerte) RougeAlerte.copy(alpha = 0.85f) else VertProfond.copy(alpha = 0.82f))
                        .padding(14.dp)
                ) {
                    Text(texteBandeau, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progression.toFloat().coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth().height(8.dp),
                color = OrangePlan,
                trackColor = Color.White.copy(alpha = 0.25f)
            )
            Text(
                "${coins.size} angle(s) relevé(s) · couverture ${(progression * 100).toInt()} %" +
                    if (snapshot.depth.valide) " · profondeur ${String.format("%.1f", snapshot.depth.distanceMedianeM).replace('.', ',')} m (${snapshot.depth.tauxFiablesPct.toInt()} % fiables)" else " · profondeur en attente",
                color = Color.White, fontSize = 12.sp
            )
        }

        // Mini-carte en bas à droite
        Box(
            Modifier.align(Alignment.BottomEnd).padding(bottom = 116.dp, end = 10.dp)
                .size(120.dp)
                .backgroundArrondi(Color.White.copy(alpha = 0.85f))
        ) {
            Canvas(Modifier.fillMaxSize().padding(6.dp)) {
                val c = coins.map { it }.let { liste ->
                    if (liste.size >= 3) liste + liste.first() else liste
                }
                if (c.isNotEmpty()) {
                    val mursMini = c.zipWithNext().mapIndexed { i, (a, b) -> Wall("mini$i", a, b) }
                    val vue = calculerVue(mursMini, size.width, size.height, 12f)
                    val chemin = Path()
                    val pts = coins.map { vue.ecran(it) }
                    if (pts.isNotEmpty()) {
                        chemin.moveTo(pts.first().x, pts.first().y)
                        pts.drop(1).forEach { chemin.lineTo(it.x, it.y) }
                        if (pts.size >= 3) chemin.close()
                        drawPath(chemin, VertProfond, style = Stroke(2.5f))
                    }
                    val pos = Offset(snapshot.position.x.toFloat(), snapshot.position.z.toFloat())
                    val ecran = vue.ecran(Pt(pos.x.toDouble(), pos.y.toDouble()))
                    drawCircle(OrangePlan, radius = 4f, center = ecran)
                    val dir = Offset(snapshot.forward.x.toFloat(), snapshot.forward.z.toFloat())
                    val norme = sqrt(dir.x * dir.x + dir.y * dir.y).coerceAtLeast(0.01f)
                    drawLine(
                        RougeAlerte, ecran,
                        Offset(ecran.x + dir.x / norme * 14f, ecran.y - dir.y / norme * 14f),
                        strokeWidth = 2.5f
                    )
                }
            }
        }

        // Indicateur de niveau (bulle)
        if (abs(snapshot.inclinaisonDeg) < 45) {
            Box(
                Modifier.align(Alignment.TopStart).padding(top = 100.dp, start = 12.dp)
                    .size(44.dp)
                    .backgroundArrondi(Color.Black.copy(alpha = 0.35f))
            ) {
                Canvas(Modifier.fillMaxSize()) {
                    val centre = Offset(size.width / 2, size.height / 2)
                    drawCircle(Color.White.copy(alpha = 0.6f), radius = 4f, center = centre)
                    drawCircle(Color.White.copy(alpha = 0.35f), radius = 14f, center = centre, style = Stroke(1.5f))
                }
            }
        }

        // Boutons du bas
        Column(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (coins.size >= 3) {
                            val d = hypot(
                                coins.last().x - coins.first().x,
                                coins.last().y - coins.first().y
                            )
                            if (d < 0.6) {
                                aFaitPleinTour = true
                                message = GuidanceMessage("G-19", "Point de départ atteint", "", 5, "cible")
                            }
                        }
                        if (kmFromStart(coins, snapshot) < 0.6 && coins.size >= 3) aFaitPleinTour = true
                    },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(containerColor = OrangePlan, contentColor = Color.Black)
                ) { Text("Bouclage") }
                Button(
                    onClick = {
                        if (snapshot.trackingOk) {
                            val pt = Pt(snapshot.position.x, snapshot.position.z)
                            if (coins.isEmpty() || hypot(pt.x - coins.last().x, pt.y - coins.last().y) > 0.15) {
                                coins.add(pt)
                                couverture.value = if (coins.size >= 3) CoverageMap(mursDepuisCoins(coins)) else null
                                runCatching { tone?.startTone(ToneGenerator.TONE_PROP_BEEP2, 100) }
                            }
                        }
                    },
                    modifier = Modifier.weight(1.4f)
                ) { Text("Relever un angle", fontWeight = FontWeight.Bold) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { enPause = !enPause },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) { Text(if (enPause) "Reprendre" else "Pause") }
                OutlinedButton(
                    onClick = { terminerDemande = true },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) { Text("Terminer") }
                OutlinedButton(
                    onClick = onAnnuler,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
                ) { Text("Annuler") }
            }
        }
    }

    if (afficherAide) {
        AlertDialog(
            onDismissRequest = { afficherAide = false },
            title = { Text("Avant de commencer") },
            text = {
                Text(
                    "Allumez la lumière, ouvrez les portes intérieures, tenez le téléphone à deux mains et avancez lentement.\n\n" +
                        "Placez-vous dans un angle de la pièce, balayez le sol quelques secondes pour qu'ARCore s'initialise, " +
                        "puis appuyez sur « Relever un angle » dans chaque angle de la pièce, en tournant autour de la pièce.\n\n" +
                        "Ne filmez pas un miroir de face. Aucune vibration n'est émise pendant la capture."
                )
            },
            confirmButton = { TextButton(onClick = { afficherAide = false }) { Text("Compris") } }
        )
    }

    if (terminerDemande) {
        if (coins.size < 3) {
            AlertDialog(
                onDismissRequest = { terminerDemande = false },
                title = { Text("Pas assez d'angles") },
                text = {
                    Text(
                        "Seulement ${coins.size} angle(s) relevé(s) : il en faut 3 au minimum pour calculer un plan.\n\n" +
                            "Vous pouvez continuer le scan, ou saisir le contour à la main sur une grille."
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        terminerDemande = false
                        onManuel()
                    }) { Text("Saisir à la main") }
                },
                dismissButton = { TextButton(onClick = { terminerDemande = false }) { Text("Continuer le scan") } }
            )
        } else {
            AlertDialog(
                onDismissRequest = { terminerDemande = false },
                title = { Text("Terminer la pièce ?") },
                text = {
                    Text(
                        if (progression < 0.7) "La couverture des murs est de ${(progression * 100).toInt()} %. Vous pourrez compléter le plan à la main.\n\nCalculer le plan ?"
                        else "Calculer le plan de la pièce avec ${coins.size} angles ?"
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        terminerDemande = false
                        val mursBruts = mursDepuisCoins(coins)
                        val res = FloorplanCleaner.nettoyer(mursBruts, CleanOptions())
                        piece.murs.clear(); piece.murs.addAll(res.murs)
                        piece.corrections.clear(); piece.corrections.addAll(res.corrections)
                        piece.score = Evaluation.calculer(piece, ecartBouclageCm = res.ecartBouclageInitialCm)
                        if (coins.size >= 2) {
                            val ux = coins[1].x - coins[0].x
                            val uz = coins[1].y - coins[0].y
                            val estimation = collecteurNord.resultat(ux, uz)
                            if (estimation.mesuresValides >= 3) piece.nord = estimation
                        }
                        Diag.record("capture", "pièce ${piece.nom} : ${res.murs.size} murs, surface ${res.surfaceM2}")
                        onTermine()
                    }) { Text("Calculer") }
                },
                dismissButton = { TextButton(onClick = { terminerDemande = false }) { Text("Continuer") } }
            )
        }
    }
}

private fun kmFromStart(coins: List<Pt>, snapshot: ArSnapshot): Double {
    if (coins.isEmpty()) return 0.0
    val p = Pt(snapshot.position.x, snapshot.position.z)
    return hypot(p.x - coins.first().x, p.y - coins.first().y)
}

fun mursDepuisCoins(coins: List<Pt>): List<Wall> {
    if (coins.size < 2) return emptyList()
    val liste = mutableListOf<Wall>()
    for (i in coins.indices) {
        val a = coins[i]
        val b = coins[(i + 1) % coins.size]
        liste.add(Wall("ar-$i", a, b))
    }
    return liste
}

fun Modifier.backgroundArrondi(couleur: Color): Modifier =
    this.clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)).background(couleur)