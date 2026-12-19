package fr.fh.plan3d.export

import fr.fh.plan3d.model.Piece
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Export 3D : GLB glTF 2.0 binaire (murs extrudés à la hauteur de la pièce, sol, plafond),
 * OBJ avec groupes, et MTL basique gris clair.
 */
object PlanGltf {

    private class Maillage {
        val positions = ArrayList<Float>()
        val normales = ArrayList<Float>()
        val indices = ArrayList<Int>()

        val nbSommets: Int get() = positions.size / 3
    }

    fun exporterGlb(piece: Piece): ByteArray {
        val m = construire(piece)
        val h = if (piece.hauteurM > 0.0 && piece.hauteurM.isFinite()) piece.hauteurM else 2.50
        return glb(m, h)
    }

    fun exporterObj(piece: Piece): String {
        val m = construire(piece)
        val sb = StringBuilder()
        sb.append("# Plan3D - export OBJ (unites : metres)\n")
        sb.append("mtllib plan3d.mtl\n")
        sb.append("o ${piece.id.ifEmpty { "piece" }}\n")
        // Sommets et normales globaux, puis faces par groupe.
        val nbS = m.nbSommets
        for (i in 0 until nbS) {
            sb.append(String.format(Locale.ROOT, "v %.4f %.4f %.4f\n",
                m.positions[3 * i], m.positions[3 * i + 1], m.positions[3 * i + 2]))
        }
        for (i in 0 until nbS) {
            sb.append(String.format(Locale.ROOT, "vn %.4f %.4f %.4f\n",
                m.normales[3 * i], m.normales[3 * i + 1], m.normales[3 * i + 2]))
        }
        // Les triangles sont regroupés par face ajoutée : on sépare murs / sol / plafond par
        // l'ordre de construction (murs d'abord, puis sol, puis plafond).
        val nbMurs = nbTrianglesMurs(piece)
        val nbSol = nbTrianglesPolygone(piece)
        val indices = m.indices
        val nbTri = indices.size / 3
        val finMurs = minOf(nbMurs, nbTri)
        val finSol = minOf(finMurs + nbSol, nbTri)
        sb.append("usemtl gris_clair\n")
        sb.append("g murs\n")
        for (t in 0 until finMurs) face(sb, indices, t)
        sb.append("g sol\n")
        for (t in finMurs until finSol) face(sb, indices, t)
        sb.append("g plafond\n")
        for (t in finSol until nbTri) face(sb, indices, t)
        return sb.toString()
    }

    fun exporterMtl(): String =
        "# Plan3D - materiau gris clair\n" +
            "newmtl gris_clair\n" +
            "Ka 0.6000 0.6000 0.6000\n" +
            "Kd 0.8000 0.8000 0.8000\n" +
            "Ks 0.0500 0.0500 0.0500\n" +
            "Ns 20.0\n" +
            "d 1.0\n" +
            "illum 2\n"

    private fun face(sb: StringBuilder, idx: List<Int>, t: Int) {
        val a = idx[3 * t] + 1
        val b = idx[3 * t + 1] + 1
        val c = idx[3 * t + 2] + 1
        sb.append("f $a//$a $b//$b $c//$c\n")
    }

    // -----------------------------------------------------------------------------------
    // Construction du maillage
    // -----------------------------------------------------------------------------------

    private fun construire(piece: Piece): Maillage {
        val m = Maillage()
        val h = if (piece.hauteurM > 0.0 && piece.hauteurM.isFinite()) piece.hauteurM else 2.50

        // Murs : chaque mur est une boîte (longueur x épaisseur x hauteur).
        for (w in piece.murs) {
            val l = w.longueur()
            if (l < 1e-9) continue
            val t = if (w.epaisseurM > 0.0 && w.epaisseurM.isFinite()) w.epaisseurM else 0.10
            val ux = (w.fin.x - w.debut.x) / l
            val uy = (w.fin.y - w.debut.y) / l
            // Repère 3D : x = plan x, z = -plan y (Y vers le haut).
            val nx = -uy
            val ny = ux
            val hx = t / 2.0
            // 8 coins de la boîte.
            fun pt(dist: Double, lat: Double, y: Double): FloatArray {
                val px = w.debut.x + ux * dist + nx * lat
                val py = w.debut.y + uy * dist + ny * lat
                return floatArrayOf(px.toFloat(), y.toFloat(), (-py).toFloat())
            }
            val a0 = pt(0.0, -hx, 0.0); val a1 = pt(0.0, hx, 0.0)
            val b0 = pt(l, -hx, 0.0); val b1 = pt(l, hx, 0.0)
            val a0h = pt(0.0, -hx, h); val a1h = pt(0.0, hx, h)
            val b0h = pt(l, -hx, h); val b1h = pt(l, hx, h)
            // Deux grandes faces verticales.
            quad(m, b0, a0, a0h, b0h)
            quad(m, a1, b1, b1h, a1h)
            // Deux faces d'about.
            quad(m, a0, a1, a1h, a0h)
            quad(m, b1, b0, b0h, b1h)
            // Dessus et dessous.
            quad(m, a0h, a1h, b1h, b0h)
            quad(m, a0, b0, b1, a1)
        }

        // Sol et plafond : polygone du contour de la pièce, triangulé par oreilles.
        val poly = polygone2d(piece)
        if (poly.size >= 3) {
            val tris = trianguler(poly)
            // Sol (normale +Y) : le polygone est orienté dans le sens anti-horaire du plan.
            for (tri in tris) {
                val p0 = floatArrayOf(tri[0].first.toFloat(), 0f, (-tri[0].second).toFloat())
                val p1 = floatArrayOf(tri[1].first.toFloat(), 0f, (-tri[1].second).toFloat())
                val p2 = floatArrayOf(tri[2].first.toFloat(), 0f, (-tri[2].second).toFloat())
                tri3(m, p0, p1, p2, floatArrayOf(0f, 1f, 0f))
            }
            // Plafond (normale -Y) : mêmes triangles, hauteur h, orientation inversée.
            for (tri in tris) {
                val p0 = floatArrayOf(tri[0].first.toFloat(), h.toFloat(), (-tri[0].second).toFloat())
                val p2 = floatArrayOf(tri[1].first.toFloat(), h.toFloat(), (-tri[1].second).toFloat())
                val p1 = floatArrayOf(tri[2].first.toFloat(), h.toFloat(), (-tri[2].second).toFloat())
                tri3(m, p0, p1, p2, floatArrayOf(0f, -1f, 0f))
            }
        }
        return m
    }

    /** Polygone 2D du contour (débuts des murs), orienté anti-horaire ; longueur totale pour le tri. */
    private fun polygone2d(piece: Piece): List<Pair<Double, Double>> {
        val pts = ArrayList<Pair<Double, Double>>()
        for (w in piece.murs) {
            if (w.longueur() < 1e-9) continue
            val p = w.debut
            if (pts.isEmpty() || hypot(pts.last().first - p.x, pts.last().second - p.y) > 1e-6) {
                pts.add(p.x to p.y)
            }
        }
        if (pts.size > 1 && hypot(pts.first().first - pts.last().first, pts.first().second - pts.last().second) < 1e-6) {
            pts.removeAt(pts.size - 1)
        }
        if (pts.size < 3) return emptyList()
        var aire = 0.0
        for (i in pts.indices) {
            val j = (i + 1) % pts.size
            aire += pts[i].first * pts[j].second - pts[j].first * pts[i].second
        }
        if (aire < 0.0) pts.reverse()
        return pts
    }

    /** Triangulation par oreilles d'un polygone simple (anti-horaire). */
    private fun trianguler(polyIn: List<Pair<Double, Double>>): List<List<Pair<Double, Double>>> {
        val poly = polyIn.toMutableList()
        val tris = ArrayList<List<Pair<Double, Double>>>()
        var garde = 0
        while (poly.size > 3 && garde < 10000) {
            garde++
            var trouve = false
            val n = poly.size
            for (i in 0 until n) {
                val a = poly[(i - 1 + n) % n]
                val b = poly[i]
                val c = poly[(i + 1) % n]
                val cross = (b.first - a.first) * (c.second - a.second) - (b.second - a.second) * (c.first - a.first)
                if (cross <= 1e-12) continue // concave ou colinéaire
                var estOreille = true
                for (k in 0 until n) {
                    if (k == i || k == (i - 1 + n) % n || k == (i + 1) % n) continue
                    if (dansTriangle(poly[k], a, b, c)) { estOreille = false; break }
                }
                if (!estOreille) continue
                // Sommets strictement à l'intérieur ou sur les bords ? On ignore les points confondus.
                tris.add(listOf(a, b, c))
                poly.removeAt(i)
                trouve = true
                break
            }
            if (!trouve) break
        }
        if (poly.size == 3) tris.add(listOf(poly[0], poly[1], poly[2]))
        return tris
    }

    private fun dansTriangle(
        p: Pair<Double, Double>, a: Pair<Double, Double>, b: Pair<Double, Double>, c: Pair<Double, Double>
    ): Boolean {
        fun signe(p1: Pair<Double, Double>, p2: Pair<Double, Double>, p3: Pair<Double, Double>): Double =
            (p1.first - p3.first) * (p2.second - p3.second) - (p2.first - p3.first) * (p1.second - p3.second)
        val d1 = signe(p, a, b)
        val d2 = signe(p, b, c)
        val d3 = signe(p, c, a)
        val neg = d1 < -1e-12 || d2 < -1e-12 || d3 < -1e-12
        val pos = d1 > 1e-12 || d2 > 1e-12 || d3 > 1e-12
        return !(neg && pos)
    }

    /** Ajoute un quad avec normale recalculée (orientée vers l'extérieur par rapport au centre de la pièce). */
    private fun quad(m: Maillage, p0: FloatArray, p1: FloatArray, p2: FloatArray, p3: FloatArray) {
        val n = normale(p0, p1, p2)
        tri3(m, p0, p1, p2, n)
        tri3(m, p0, p2, p3, n)
    }

    private fun normale(a: FloatArray, b: FloatArray, c: FloatArray): FloatArray {
        val ux = b[0] - a[0]; val uy = b[1] - a[1]; val uz = b[2] - a[2]
        val vx = c[0] - a[0]; val vy = c[1] - a[1]; val vz = c[2] - a[2]
        var nx = uy * vz - uz * vy
        var ny = uz * vx - ux * vz
        var nz = ux * vy - uy * vx
        val l = Math.sqrt((nx * nx + ny * ny + nz * nz).toDouble()).toFloat()
        if (l > 1e-9f) { nx /= l; ny /= l; nz /= l }
        return floatArrayOf(nx, ny, nz)
    }

    /**
     * Ajoute un triangle. Les sommets sont dupliqués (normale par face) et l'ordre est retourné si
     * le produit vectoriel ne correspond pas à la normale voulue (face avant = sens anti-horaire).
     */
    private fun tri3(m: Maillage, a: FloatArray, b: FloatArray, c: FloatArray, n: FloatArray) {
        val nCalc = normale(a, b, c)
        val dot = nCalc[0] * n[0] + nCalc[1] * n[1] + nCalc[2] * n[2]
        val base = m.nbSommets
        val v1 = if (dot >= 0f) b else c
        val v2 = if (dot >= 0f) c else b
        for (v in listOf(a, v1, v2)) {
            m.positions.add(v[0]); m.positions.add(v[1]); m.positions.add(v[2])
            m.normales.add(n[0]); m.normales.add(n[1]); m.normales.add(n[2])
        }
        m.indices.add(base); m.indices.add(base + 1); m.indices.add(base + 2)
    }

    private fun nbTrianglesMurs(piece: Piece): Int {
        var n = 0
        for (w in piece.murs) if (w.longueur() >= 1e-9) n += 12
        return n
    }

    private fun nbTrianglesPolygone(piece: Piece): Int {
        val p = polygone2d(piece)
        return if (p.size < 3) 0 else trianguler(p).size
    }

    // -----------------------------------------------------------------------------------
    // Écriture GLB
    // -----------------------------------------------------------------------------------

    private fun glb(m: Maillage, hauteur: Double): ByteArray {
        val nbS = m.nbSommets
        val positions = FloatArray(m.positions.size) { m.positions[it] }
        val normales = FloatArray(m.normales.size) { m.normales[it] }
        val indicesInt = m.indices
        val utiliserUint32 = nbS > 65535

        // Tampon BIN : positions, normales, indices (alignés sur 4 octets).
        val bin = ByteArrayOutputStream()
        fun aligner4() {
            while (bin.size() % 4 != 0) bin.write(0)
        }
        val offPos = bin.size()
        val bbPos = ByteBuffer.allocate(positions.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (f in positions) bbPos.putFloat(f)
        bin.write(bbPos.array())
        aligner4()
        val offNor = bin.size()
        val bbNor = ByteBuffer.allocate(normales.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        for (f in normales) bbNor.putFloat(f)
        bin.write(bbNor.array())
        aligner4()
        val offIdx = bin.size()
        val tailleIdx = if (utiliserUint32) 4 else 2
        val bbIdx = ByteBuffer.allocate(indicesInt.size * tailleIdx).order(ByteOrder.LITTLE_ENDIAN)
        for (i in indicesInt) {
            if (utiliserUint32) bbIdx.putInt(i) else bbIdx.putShort(i.toShort())
        }
        bin.write(bbIdx.array())
        aligner4()
        val binBytes = bin.toByteArray()

        // Min / max des positions (obligatoires pour POSITION).
        val min = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE)
        val max = doubleArrayOf(-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (i in 0 until nbS) {
            for (k in 0..2) {
                val v = positions[3 * i + k].toDouble()
                if (v < min[k]) min[k] = v
                if (v > max[k]) max[k] = v
            }
        }
        if (nbS == 0) {
            for (k in 0..2) { min[k] = 0.0; max[k] = 0.0 }
        }

        val json = JSONObject()
        json.put("asset", JSONObject().put("version", "2.0").put("generator", "Plan3D"))
        json.put("scene", 0)
        json.put("scenes", JSONArray().put(JSONObject().put("nodes", JSONArray().put(0))))
        json.put("nodes", JSONArray().put(
            JSONObject()
                .put("name", "Piece")
                .put("mesh", 0)
        ))
        json.put("materials", JSONArray().put(
            JSONObject()
                .put("name", "gris_clair")
                .put("pbrMetallicRoughness", JSONObject()
                    .put("baseColorFactor", JSONArray().put(0.8).put(0.8).put(0.8).put(1.0))
                    .put("metallicFactor", 0.0)
                    .put("roughnessFactor", 0.85))
        ))

        val views = JSONArray()
        views.put(JSONObject().put("buffer", 0).put("byteOffset", offPos)
            .put("byteLength", positions.size * 4).put("target", 34962))
        views.put(JSONObject().put("buffer", 0).put("byteOffset", offNor)
            .put("byteLength", normales.size * 4).put("target", 34962))
        views.put(JSONObject().put("buffer", 0).put("byteOffset", offIdx)
            .put("byteLength", indicesInt.size * tailleIdx).put("target", 34963))
        json.put("bufferViews", views)
        json.put("buffers", JSONArray().put(JSONObject().put("byteLength", binBytes.size)))

        val accessors = JSONArray()
        accessors.put(JSONObject()
            .put("bufferView", 0).put("componentType", 5126).put("count", nbS)
            .put("type", "VEC3")
            .put("min", JSONArray(min.toList()))
            .put("max", JSONArray(max.toList())))
        accessors.put(JSONObject()
            .put("bufferView", 1).put("componentType", 5126).put("count", nbS)
            .put("type", "VEC3"))
        accessors.put(JSONObject()
            .put("bufferView", 2)
            .put("componentType", if (utiliserUint32) 5125 else 5123)
            .put("count", indicesInt.size)
            .put("type", "SCALAR"))
        json.put("accessors", accessors)

        val primitive = JSONObject()
            .put("attributes", JSONObject()
                .put("POSITION", 0)
                .put("NORMAL", 1))
            .put("indices", 2)
            .put("material", 0)
            .put("mode", 4)
        json.put("meshes", JSONArray().put(JSONObject().put("name", "Piece").put("primitives", JSONArray().put(primitive))))

        val jsonBytes = json.toString().toByteArray(Charsets.UTF_8)
        // Remplissage JSON avec des espaces (0x20) à un multiple de 4.
        val padJson = (4 - jsonBytes.size % 4) % 4
        val jsonTotal = jsonBytes.size + padJson
        val binPad = (4 - binBytes.size % 4) % 4
        val binTotal = binBytes.size + binPad

        val total = 12 + 8 + jsonTotal + 8 + binTotal
        val out = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        out.putInt(0x46546C67) // "glTF"
        out.putInt(2)
        out.putInt(total)
        out.putInt(jsonTotal)
        out.putInt(0x4E4F534A) // "JSON"
        out.put(jsonBytes)
        repeat(padJson) { out.put(0x20.toByte()) }
        out.putInt(binTotal)
        out.putInt(0x004E4942) // "BIN\0"
        out.put(binBytes)
        repeat(binPad) { out.put(0) }
        return out.array()
    }
}
