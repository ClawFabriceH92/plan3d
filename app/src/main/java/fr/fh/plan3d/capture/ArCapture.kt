package fr.fh.plan3d.capture

import android.content.Context
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.os.Build
import android.os.PowerManager
import android.view.Surface
import android.view.WindowManager
import com.google.ar.core.Anchor
import com.google.ar.core.ArCoreApk
import com.google.ar.core.Config
import com.google.ar.core.Coordinates2d
import com.google.ar.core.Frame
import com.google.ar.core.Plane
import com.google.ar.core.Pose
import com.google.ar.core.Session
import com.google.ar.core.TrackingFailureReason
import com.google.ar.core.TrackingState
import com.google.ar.core.exceptions.MissingGlContextException
import fr.fh.plan3d.model.V3
import fr.fh.plan3d.util.Diag
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.hypot
import kotlin.math.sqrt

/** Niveau de capacité du téléphone (EF-34). */
data class Capacite(
    val niveau: String, // A | B | C | D
    val depthApi: Boolean,
    val rawDepth: Boolean,
    val tof: Boolean,
    val message: String
)

/** Statistiques de profondeur d'une image Raw Depth. */
data class DepthStats(
    val distanceMedianeM: Double = 0.0,
    val tauxFiablesPct: Double = 0.0,
    val valide: Boolean = false
)

/** Instantané par image, consommé par le moteur de guidage. */
data class ArSnapshot(
    val trackingOk: Boolean = false,
    val failureReason: String? = null,
    val position: V3 = V3(0.0, 0.0, 0.0),
    val forward: V3 = V3(0.0, 0.0, -1.0),
    val up: V3 = V3(0.0, 1.0, 0.0),
    val right: V3 = V3(1.0, 0.0, 0.0),
    val depth: DepthStats = DepthStats(),
    val luminosite: Double = 0.0,
    val plansSol: Int = 0,
    val plansMurs: Int = 0,
    val plansPlafond: Int = 0,
    val surfaceSolM2: Double = 0.0,
    val vitesseLineaireMS: Double = 0.0,
    val vitesseAngulaireDegS: Double = 0.0,
    val inclinaisonDeg: Double = 0.0,
    val choc: Boolean = false,
    val thermique: Int = 0,
    /** Vrai dès que l'image caméra a été dessinée au moins une fois (diagnostic écran noir). */
    val imageAffichee: Boolean = false,
    /** Altitude (repère ARCore) du sol détecté, pour projeter les cibles au sol. */
    val solY: Double = -1.3
)

object ArCompatibilite {

    fun verifier(ctx: Context): Capacite {
        val dispo = try {
            ArCoreApk.getInstance().checkAvailability(ctx)
        } catch (e: Exception) {
            Diag.record("ar/compat", e)
            return Capacite("D", false, false, false, "ARCore indisponible sur ce téléphone.")
        }
        if (!dispo.isSupported) {
            val msg = when (dispo) {
                ArCoreApk.Availability.UNKNOWN_CHECKING -> "Vérification d'ARCore en cours."
                ArCoreApk.Availability.UNKNOWN_TIMED_OUT -> "ARCore n'a pas répondu : vérifiez la connexion ou installez ARCore depuis le Play Store."
                ArCoreApk.Availability.UNKNOWN_ERROR -> "ARCore n'est pas installé ou n'a pas pu être vérifié : installez ARCore depuis le Play Store."
                else -> "Ce téléphone n'est pas compatible ARCore."
            }
            return Capacite("D", false, false, false, msg)
        }
        // Un essai de session donne l'état réel de la Depth API.
        return try {
            val session = Session(ctx)
            try {
                val depth = session.isDepthModeSupported(Config.DepthMode.AUTOMATIC)
                val raw = session.isDepthModeSupported(Config.DepthMode.RAW_DEPTH_ONLY)
                val tof = aCapteurProfondeur(ctx)
                when {
                    depth && raw && tof -> Capacite("A", true, true, true, "Niveau A : profondeur Raw Depth + capteur ToF.")
                    depth && raw -> Capacite("B", true, true, false, "Niveau B : profondeur par le mouvement, sans ToF.")
                    else -> Capacite("C", false, false, false, "Niveau C : ARCore sans Depth API, mode dégradé.")
                }
            } finally {
                session.close()
            }
        } catch (e: Exception) {
            Diag.record("ar/compat/session", e)
            Capacite("C", false, false, false, "Profondeur non disponible : mode dégradé.")
        }
    }

    /** Heuristique : un téléphone avec ToF expose souvent un capteur de profondeur dédié. */
    private fun aCapteurProfondeur(ctx: Context): Boolean {
        val pm = ctx.getSystemService(Context.CAMERA_SERVICE) as? android.hardware.camera2.CameraManager
            ?: return false
        return try {
            pm.cameraIdList.any { id ->
                val car = pm.getCameraCharacteristics(id)
                val capacites = car.get(android.hardware.camera2.CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES)
                capacites != null && capacites.contains(android.hardware.camera2.CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES_DEPTH_OUTPUT)
            }
        } catch (e: Exception) {
            false
        }
    }
}

/** Session ARCore configurée pour le relevé. */
class ArSessionHolder(private val ctx: Context) {

    var session: Session? = null
        private set

    fun ouvrir(): Boolean {
        if (session != null) return true
        return try {
            val s = Session(ctx)
            val config = Config(s)
            config.updateMode = Config.UpdateMode.LATEST_CAMERA_IMAGE
            config.planeFindingMode = Config.PlaneFindingMode.HORIZONTAL_AND_VERTICAL
            config.lightEstimationMode = Config.LightEstimationMode.AMBIENT_INTENSITY
            config.focusMode = Config.FocusMode.AUTO
            config.depthMode = if (s.isDepthModeSupported(Config.DepthMode.AUTOMATIC)) {
                Config.DepthMode.AUTOMATIC
            } else {
                Config.DepthMode.DISABLED
            }
            s.configure(config)
            session = s
            true
        } catch (e: Exception) {
            Diag.record("ar/session", e)
            session = null
            false
        }
    }

    fun reprendre() {
        try {
            session?.resume()
        } catch (e: Exception) {
            Diag.record("ar/resume", e)
        }
    }

    fun pause() {
        try {
            session?.pause()
        } catch (e: Exception) {
            Diag.record("ar/pause", e)
        }
    }

    fun fermer() {
        try {
            session?.close()
        } catch (e: Exception) {
            Diag.record("ar/close", e)
        }
        session = null
    }
}

/** Vue caméra ARCore : texture OES de la caméra + remontée d'instantanés. */
class ArView(context: Context) : GLSurfaceView(context), GLSurfaceView.Renderer {

    @Volatile
    var holder: ArSessionHolder? = null
    @Volatile
    var onSnapshot: ((ArSnapshot) -> Unit)? = null
    @Volatile
    var onFrame: ((Frame) -> Unit)? = null

    private var textureId = -1
    private var program = 0
    private var aPosition = 0
    private var aTexCoord = 0
    private var uTexture = 0
    private val quad: FloatBuffer = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    private var largeur = 0
    private var hauteur = 0
    private var derniereRotation = -1
    private var geometriePosee = false
    @Volatile
    private var imageOk = false

    private var dernierePosition: V3? = null
    private var derniereHorodatage = 0L
    private var vitesseLin = 0.0
    private var vitesseAng = 0.0
    private var dernierAccel: V3? = null
    private var dernierChocMs = 0L

    @Volatile
    var accelLineaire: V3 = V3(0.0, 0.0, 0.0)

    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(this)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    private val vertexShader = """
        attribute vec4 a_Position;
        attribute vec2 a_TexCoord;
        varying vec2 v_TexCoord;
        void main() {
            gl_Position = a_Position;
            v_TexCoord = a_TexCoord;
        }
    """.trimIndent()

    private val fragmentShader = """
        #extension GL_OES_EGL_image_external : require
        precision mediump float;
        varying vec2 v_TexCoord;
        uniform samplerExternalOES sTexture;
        void main() {
            gl_FragColor = texture2D(sTexture, v_TexCoord);
        }
    """.trimIndent()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        textureId = ids[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        program = creerProgramme(vertexShader, fragmentShader)
        aPosition = GLES20.glGetAttribLocation(program, "a_Position")
        aTexCoord = GLES20.glGetAttribLocation(program, "a_TexCoord")
        uTexture = GLES20.glGetUniformLocation(program, "sTexture")
        try {
            holder?.session?.setCameraTextureName(textureId)
        } catch (e: Exception) {
            Diag.record("ar/texture", e)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES20.glViewport(0, 0, width, height)
        largeur = width
        hauteur = height
        // La géométrie d'affichage doit être (re)transmise à ARCore : sans elle,
        // transformCoordinates2d ne peut pas mapper la texture caméra (écran noir).
        geometriePosee = false
    }

    /** Rotation de l'écran (0, 90, 180, 270) pour setDisplayGeometry. */
    private fun rotationAffichage(): Int {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                context.display?.rotation ?: Surface.ROTATION_0
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager).defaultDisplay.rotation
            }
        } catch (e: Exception) {
            Surface.ROTATION_0
        }
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val session = holder?.session ?: return
        val frame: Frame = try {
            if (largeur > 0 && hauteur > 0) {
                val rot = rotationAffichage()
                if (!geometriePosee || rot != derniereRotation) {
                    session.setDisplayGeometry(rot, largeur, hauteur)
                    derniereRotation = rot
                    geometriePosee = true
                    Diag.record("ar/geometrie", "rotation=$rot ${largeur}x$hauteur")
                }
            }
            session.setCameraTextureName(textureId)
            session.update()
        } catch (e: Exception) {
            Diag.record("ar/update", e)
            return
        }
        dessinerFond(frame)
        val snap = analyser(frame)
        onSnapshot?.invoke(snap)
        onFrame?.invoke(frame)
    }

    private fun dessinerFond(frame: Frame) {
        val ndc = floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f)
        val tex = floatArrayOf(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f)
        try {
            frame.transformCoordinates2d(
                Coordinates2d.OPENGL_NORMALIZED_DEVICE_COORDINATES, ndc,
                Coordinates2d.TEXTURE_NORMALIZED, tex
            )
        } catch (e: Exception) {
            Diag.record("ar/coords", e)
            return
        }
        quad.clear()
        quad.put(ndc)
        quad.position(0)
        val texBuf = ByteBuffer.allocateDirect(8 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        texBuf.put(tex)
        texBuf.position(0)

        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glUniform1i(uTexture, 0)
        GLES20.glVertexAttribPointer(aPosition, 2, GLES20.GL_FLOAT, false, 0, quad)
        GLES20.glEnableVertexAttribArray(aPosition)
        GLES20.glVertexAttribPointer(aTexCoord, 2, GLES20.GL_FLOAT, false, 0, texBuf)
        GLES20.glEnableVertexAttribArray(aTexCoord)
        if (program != 0 && aPosition >= 0 && aTexCoord >= 0) {
            GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
            val err = GLES20.glGetError()
            if (!imageOk) {
                imageOk = err == GLES20.GL_NO_ERROR
                Diag.record("ar/image", if (imageOk) "première image caméra dessinée" else "glGetError=$err")
            }
        }
        GLES20.glDisableVertexAttribArray(aPosition)
        GLES20.glDisableVertexAttribArray(aTexCoord)
        GLES20.glUseProgram(0)
    }

    private fun analyser(frame: Frame): ArSnapshot {
        val camera = frame.camera
        val pose: Pose = camera.pose
        val t = pose.translation
        val pos = V3(t[0].toDouble(), t[1].toDouble(), t[2].toDouble())
        val m = FloatArray(16).also { pose.toMatrix(it, 0) }
        val forward = V3(-m[8].toDouble(), -m[9].toDouble(), -m[10].toDouble())
        val up = V3(m[4].toDouble(), m[5].toDouble(), m[6].toDouble())
        val right = V3(m[0].toDouble(), m[1].toDouble(), m[2].toDouble())

        val horodatage = frame.timestamp
        val dt = (horodatage - derniereHorodatage) / 1e9
        if (dernierePosition != null && dt > 1e-4 && dt < 1.0) {
            val p0 = dernierePosition!!
            val distance = sqrt(
                (pos.x - p0.x) * (pos.x - p0.x) +
                    (pos.y - p0.y) * (pos.y - p0.y) +
                    (pos.z - p0.z) * (pos.z - p0.z)
            )
            val v = distance / dt
            vitesseLin = if (vitesseLin == 0.0) v else vitesseLin * 0.8 + v * 0.2
            // Vitesse angulaire approchée par le changement de direction de visée
            val precedentForward = dernierForward
            if (precedentForward != null) {
                val a = acos(abs(dot(forward, precedentForward)).coerceIn(-1.0, 1.0))
                val wa = Math.toDegrees(a) / dt
                vitesseAng = if (vitesseAng == 0.0) wa else vitesseAng * 0.8 + wa * 0.2
            }
            dernierForward = forward
        }
        dernierePosition = pos
        derniereHorodatage = horodatage

        val depth = echantillonnerProfondeur(frame)
        val luminosite = try {
            frame.lightEstimate.pixelIntensity.toDouble()
        } catch (e: Exception) {
            0.0
        }

        var plansSol = 0
        var plansMurs = 0
        var plansPlafond = 0
        var surfaceSol = 0.0
        var solY = -1.3
        var meilleureSurfaceSol = 0.0
        try {
            for (pl in holder?.session?.getAllTrackables(Plane::class.java) ?: emptyList()) {
                if (pl.trackingState != TrackingState.TRACKING || pl.subsumedBy != null) continue
                when (pl.type) {
                    Plane.Type.HORIZONTAL_UPWARD_FACING -> {
                        plansSol++
                        val surf = (pl.extentX * pl.extentZ).toDouble()
                        surfaceSol += surf
                        if (surf > meilleureSurfaceSol) {
                            meilleureSurfaceSol = surf
                            solY = pl.centerPose.translation[1].toDouble()
                        }
                    }
                    Plane.Type.VERTICAL -> plansMurs++
                    Plane.Type.HORIZONTAL_DOWNWARD_FACING -> plansPlafond++
                    else -> Unit
                }
            }
        } catch (e: Exception) {
            Diag.record("ar/plans", e)
        }

        val thermique = try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
                pm.currentThermalStatus
            } else 0
        } catch (e: Exception) {
            0
        }

        var choc = false
        val accel = accelLineaire
        val norme = sqrt(accel.x * accel.x + accel.y * accel.y + accel.z * accel.z)
        if (norme > 4.0) {
            val maintenant = System.nanoTime() / 1_000_000
            if (maintenant - dernierChocMs > 600) {
                choc = true
                dernierChocMs = maintenant
            }
        }

        val inclinaison = Math.toDegrees(asin(forward.y.coerceIn(-1.0, 1.0)))

        return ArSnapshot(
            trackingOk = camera.trackingState == TrackingState.TRACKING,
            failureReason = if (camera.trackingState == TrackingState.TRACKING) null
            else if (camera.trackingFailureReason == TrackingFailureReason.NONE) "NONE"
            else camera.trackingFailureReason.name,
            position = pos,
            forward = forward,
            up = up,
            right = right,
            depth = depth,
            luminosite = luminosite,
            plansSol = plansSol,
            plansMurs = plansMurs,
            plansPlafond = plansPlafond,
            surfaceSolM2 = surfaceSol,
            vitesseLineaireMS = vitesseLin,
            vitesseAngulaireDegS = vitesseAng,
            inclinaisonDeg = inclinaison,
            choc = choc,
            thermique = thermique,
            imageAffichee = imageOk,
            solY = solY
        )
    }

    private var dernierForward: V3? = null

    private fun dot(a: V3, b: V3): Double = a.x * b.x + a.y * b.y + a.z * b.z

    private fun normaliser(v: V3): V3 {
        val n = sqrt(v.x * v.x + v.y * v.y + v.z * v.z)
        return if (n < 1e-9) V3(0.0, 0.0, -1.0) else V3(v.x / n, v.y / n, v.z / n)
    }

    private fun creerProgramme(vs: String, fs: String): Int {
        val v = compiler(GLES20.GL_VERTEX_SHADER, vs)
        val f = compiler(GLES20.GL_FRAGMENT_SHADER, fs)
        val p = GLES20.glCreateProgram()
        if (v == 0 || f == 0) return 0
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        val ok = IntArray(1)
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
        if (ok[0] == 0) {
            Diag.record("ar/programme", "échec de liaison : " + GLES20.glGetProgramInfoLog(p))
            return 0
        }
        return p
    }

    private fun compiler(type: Int, source: String): Int {
        val shader = GLES20.glCreateShader(type)
        GLES20.glShaderSource(shader, source)
        GLES20.glCompileShader(shader)
        val ok = IntArray(1)
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            Diag.record("ar/shader", "échec de compilation : " + GLES20.glGetShaderInfoLog(shader))
            return 0
        }
        return shader
    }
}

/** Échantillonne la Raw Depth au centre de l'image (40 % x 40 %), pixels de confiance >= 128. */
fun echantillonnerProfondeur(frame: Frame): DepthStats {
    return try {
        val raw = frame.acquireRawDepthImage16Bits()
        val conf = frame.acquireRawDepthConfidenceImage()
        try {
            val w = raw.width
            val h = raw.height
            val plan = raw.planes[0]
            val buf = plan.buffer
            val wConf = conf.width
            val hConf = conf.height
            val cPlan = conf.planes[0]
            val cBuf = cPlan.buffer
            val x0 = (w * 0.3).toInt()
            val x1 = (w * 0.7).toInt()
            val y0 = (h * 0.3).toInt()
            val y1 = (h * 0.7).toInt()
            val pas = 8
            val valeurs = ArrayList<Int>(512)
            var total = 0
            var fiables = 0
            var y = y0
            while (y < y1) {
                var x = x0
                while (x < x1) {
                    total++
                    val cx = (x * wConf / w).coerceIn(0, wConf - 1)
                    val cy = (y * hConf / h).coerceIn(0, hConf - 1)
                    val c = cBuf.get(cy * cPlan.rowStride + cx * cPlan.pixelStride)
                    val v = buf.getShort(y * plan.rowStride + x * plan.pixelStride).toInt() and 0xFFFF
                    if ((c.toInt() and 0xFF) >= 128 && v > 0) {
                        fiables++
                        valeurs.add(v)
                    }
                    x += pas
                }
                y += pas
            }
            if (valeurs.isEmpty()) {
                DepthStats(0.0, 0.0, false)
            } else {
                valeurs.sort()
                val medianeMm = valeurs[valeurs.size / 2]
                DepthStats(
                    distanceMedianeM = medianeMm / 1000.0,
                    tauxFiablesPct = if (total > 0) fiables * 100.0 / total else 0.0,
                    valide = true
                )
            }
        } finally {
            raw.close()
            conf.close()
        }
    } catch (e: Exception) {
        DepthStats(0.0, 0.0, false)
    }
}

/** Enregistre l'ancre de départ (EF-38). */
fun poserAncre(session: Session, pose: Pose): Anchor = session.createAnchor(pose)
