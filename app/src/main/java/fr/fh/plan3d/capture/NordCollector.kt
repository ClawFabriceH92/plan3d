package fr.fh.plan3d.capture

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import fr.fh.plan3d.model.NordInfo
import fr.fh.plan3d.sensors.NordCalculator
import fr.fh.plan3d.util.Diag
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * Collecte le cap magnétique pendant la capture (EF-115, EF-116) :
 * une mesure au moins tous les mètres parcourus, sans action de l'utilisateur.
 * La boussole ne sert qu'à orienter le plan, jamais à corriger les angles (EF-119).
 */
class NordCollector(ctx: Context) : SensorEventListener {

    private val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
    private val mesures = mutableListOf<NordCalculator.Mesure>()
    private var capDeg: Double? = null
    private var normeUt: Double = 0.0
    private var dernierX: Double? = null
    private var dernierZ: Double? = null
    private var actif = false

    fun demarrer() {
        val rotation = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val champ = sm?.getDefaultSensor(Sensor.TYPE_MAGNETIC_FIELD)
        if (rotation == null || champ == null) return
        try {
            sm.registerListener(this, rotation, SensorManager.SENSOR_DELAY_NORMAL)
            sm.registerListener(this, champ, SensorManager.SENSOR_DELAY_NORMAL)
            actif = true
        } catch (e: Exception) {
            Diag.record("nord/demarrer", e)
        }
    }

    fun arreter() {
        if (!actif) return
        try {
            sm?.unregisterListener(this)
        } catch (e: Exception) {
        }
        actif = false
    }

    override fun onSensorChanged(event: SensorEvent?) {
        if (event == null) return
        when (event.sensor.type) {
            Sensor.TYPE_ROTATION_VECTOR -> {
                val r = FloatArray(9)
                SensorManager.getRotationMatrixFromVector(r, event.values)
                // Azimut magnétique : direction de l'axe -Z de l'appareil par rapport au nord
                val azimuthRad = atan2(r[1].toDouble(), r[4].toDouble())
                capDeg = (Math.toDegrees(azimuthRad) + 360.0) % 360.0
            }
            Sensor.TYPE_MAGNETIC_FIELD -> {
                val v = event.values
                normeUt = Math.sqrt((v[0] * v[0] + v[1] * v[1] + v[2] * v[2]).toDouble())
            }
        }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
        if (accuracy == SensorManager.SENSOR_STATUS_UNRELIABLE) precisionFaible = true
    }

    @Volatile
    private var precisionFaible = false

    /**
     * À appeler régulièrement avec la position et l'axe de visée AR : enregistre
     * une mesure tous les mètres. La valeur stockée est le cap du nord dans le
     * repère AR (cap caméra moins azimut magnétique), ce qui rend la mesure
     * indépendante de l'orientation de la caméra au moment du calcul.
     */
    fun surPosition(x: Double, z: Double, forwardX: Double, forwardZ: Double) {
        val cap = capDeg ?: return
        val dx = dernierX
        val dz = dernierZ
        if (dx != null && dz != null && hypot(x - dx, z - dz) < 1.0) return
        dernierX = x; dernierZ = z
        val camYaw = Math.toDegrees(atan2(forwardX, -forwardZ))
        val nordDansRepere = (camYaw - cap)
        mesures.add(NordCalculator.Mesure(nordDansRepere, normeUt, precisionFaible))
        if (mesures.size >= 30) mesures.removeAt(0)
    }

    /**
     * Orientation du plan : angle de l'axe X de la pièce par rapport au nord magnétique.
     * @param ux direction du premier mur dans le repère de la pièce (plan x = AR x)
     * @param uz direction du premier mur en profondeur (plan y = AR z)
     * @param forwardX composante X de l'axe de visée caméra au moment des mesures
     * @param forwardZ composante Z (profondeur) de l'axe de visée caméra
     */
    fun resultat(ux: Double, uz: Double): NordInfo {
        val base = NordCalculator.calculer(mesures)
        if (base.mesuresValides < 3) return base
        val northBearing = base.angleAxeXDeg
        val roomXbearing = Math.toDegrees(atan2(ux, -uz))
        var angle = (northBearing - roomXbearing) % 360.0
        if (angle > 180.0) angle -= 360.0
        if (angle < -180.0) angle += 360.0
        return base.copy(angleAxeXDeg = angle, reference = "magnetique")
    }

    fun nombreMesures(): Int = mesures.size
}
