package fr.fh.plan3d.export

import fr.fh.plan3d.model.Correction
import fr.fh.plan3d.model.Level
import fr.fh.plan3d.model.NordInfo
import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Poi
import fr.fh.plan3d.model.Project
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Score
import fr.fh.plan3d.model.Wall
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.abs

class PlanExportTest {

    private fun piece(avecOuvertures: Boolean = true): Piece {
        val p = Piece(
            id = "piece-1", nom = "Séjour <A&B> \"principal\"", type = "sejour",
            hauteurM = 2.52, date = "2026-12-19", telephone = "Pixel 9", solPentePct = 0.4
        )
        p.score = Score(total = 88, tronconsValidesPct = 96, anglesValidesPct = 100,
            confianceMoyennePct = 90, ecartBouclageCm = 1.2, partExtrapolePct = 4)
        p.nord = NordInfo(reference = "magnetique", angleAxeXDeg = 37.5, dispersionDeg = 6.2,
            mesuresValides = 7, statut = "approximatif", declinaisonDeg = 1.5)
        p.murs.add(Wall("m1", Pt(0.0, 0.0), Pt(4.12, 0.0), statut = "mesure", epaisseurM = 0.10,
            incertitudeM = 0.03,
            corrections = listOf(Correction("orthogonalisation", 1.4, 0.0, true, "angle force a 90"))))
        p.murs.add(Wall("m2", Pt(4.12, 0.0), Pt(4.12, 3.00), statut = "extrapole", epaisseurM = 0.15))
        p.murs.add(Wall("m3", Pt(4.12, 3.00), Pt(0.0, 3.00)))
        p.murs.add(Wall("m4", Pt(0.0, 3.00), Pt(0.0, 0.0)))
        if (avecOuvertures) {
            p.ouvertures.add(Opening("o1", "m1", "porte", 0.85, 0.83, 2.04, 0.0))
            p.ouvertures.add(Opening("o2", "m2", "fenetre", 1.00, 1.20, 1.35, 0.95))
        }
        p.pointsInteret.add(Poi("pt1", "prise", 1.0, 0.0, 1.1, "m1", note = "mur gauche"))
        p.pointsInteret.add(Poi("pt2", "radiateur", 4.12, 1.5, 0.3, "m2", statut = "valide"))
        p.fichiers["maillage"] = "mesh.glb"
        return p
    }

    // -----------------------------------------------------------------------------------
    // SVG
    // -----------------------------------------------------------------------------------

    @Test fun svg_bien_forme_avec_groupes_et_textes() {
        val svg = PlanSvg.exporter(piece())
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(svg.toByteArray(Charsets.UTF_8)))
        val root = doc.documentElement
        assertEquals("svg", root.tagName)
        assertEquals("1.1", root.getAttribute("version"))
        assertTrue(root.getAttribute("viewBox").startsWith("0 0 "))
        val groupes = doc.getElementsByTagName("g")
        val ids = HashSet<String>()
        for (i in 0 until groupes.length) ids.add((groupes.item(i) as Element).getAttribute("id"))
        for (id in listOf("murs", "ouvertures", "cotes", "textes", "points")) {
            assertTrue("groupe $id", ids.contains(id))
        }
        assertTrue(svg.contains("Surface : 12,36 m²"))
        assertTrue(svg.contains("Périmètre : 14,24 m"))
        assertTrue(svg.contains("Hauteur : 2,52 m"))
        assertTrue(svg.contains("Cotes indicatives, ne constitue pas un mesurage légal"))
        // Cotes en cm arrondies au cm.
        assertTrue(svg.contains(">412 cm<"))
        assertTrue(svg.contains(">300 cm<"))
        // Fleche du nord : N magnetique + approximatif.
        assertTrue(svg.contains("N magnétique (approximatif)"))
        // Tronçon extrapolé en pointillés.
        assertTrue(svg.contains("stroke-dasharray"))
        // Porte en arc, fenetre en double trait.
        assertTrue(svg.contains("<path d=\"M "))
        assertTrue(svg.contains("83 cm"))
        assertTrue(svg.contains("120 cm"))
        // Legende des points.
        assertTrue(svg.contains("Légende des points"))
        assertTrue(svg.contains("prise : 1"))
    }

    @Test fun svg_echappe_le_xml() {
        val svg = PlanSvg.exporter(piece())
        assertFalse(svg.contains("<A&B>"))
        assertTrue(svg.contains("&lt;A&amp;B&gt;"))
        assertTrue(svg.contains("&quot;principal&quot;"))
        // Toujours bien forme apres echappement.
        DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(svg.toByteArray(Charsets.UTF_8)))
    }

    @Test fun svg_sans_cotes_et_piece_vide() {
        val svg = PlanSvg.exporter(piece(), avecCotes = false)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(svg.toByteArray(Charsets.UTF_8)))
        assertFalse(svg.contains("#2563eb"))
        assertTrue(svg.contains("id=\"cotes\""))
        val vide = PlanSvg.exporter(Piece(id = "", nom = ""))
        assertTrue(vide.contains("<svg"))
        assertTrue(vide.contains("</svg>"))
        DocumentBuilderFactory.newInstance().newDocumentBuilder()
            .parse(ByteArrayInputStream(vide.toByteArray(Charsets.UTF_8)))
    }

    // -----------------------------------------------------------------------------------
    // DXF
    // -----------------------------------------------------------------------------------

    @Test fun dxf_r12_layers_entites_et_eof() {
        val dxf = PlanDxf.exporter(piece())
        assertTrue(dxf.contains("0\nSECTION\n2\nHEADER\n"))
        assertTrue(dxf.contains("9\n\$ACADVER\n1\nAC1009\n"))
        assertTrue(dxf.contains("9\n\$INSUNITS\n70\n6\n"))
        // Calques presents dans la table LAYER.
        for (calque in listOf("MURS", "PORTES", "FENETRES", "COTES", "TEXTES", "POINTS")) {
            assertTrue("calque $calque", dxf.contains("0\nLAYER\n2\n$calque\n"))
        }
        assertTrue(dxf.contains("SECTION\n2\nENTITIES\n"))
        assertTrue(dxf.contains("0\nLINE\n8\nMURS\n"))
        assertTrue(dxf.contains("0\nARC\n8\nPORTES\n"))
        assertTrue(dxf.contains("0\nLINE\n8\nFENETRES\n"))
        assertTrue(dxf.contains("0\nLINE\n8\nCOTES\n"))
        assertTrue(dxf.contains("0\nTEXT\n8\nTEXTES\n"))
        assertTrue(dxf.contains("0\nPOINT\n8\nPOINTS\n"))
        assertTrue(dxf.trimEnd().endsWith("0\nEOF"))
        // Coordonnees en metres (pas en mm).
        assertTrue(dxf.contains("10\n4.1200\n"))
        // Titre du calque TEXTES avec la surface.
        assertTrue(dxf.contains("Surface: 12.36 m2"))
    }

    @Test fun dxf_piece_vide_reste_valide() {
        val dxf = PlanDxf.exporter(Piece(id = "v", nom = "Vide"))
        assertTrue(dxf.startsWith("0\nSECTION\n2\nHEADER\n"))
        assertTrue(dxf.trimEnd().endsWith("0\nEOF"))
        assertTrue(dxf.contains("ENDSEC"))
    }

    // -----------------------------------------------------------------------------------
    // JSON natif
    // -----------------------------------------------------------------------------------

    @Test fun json_natif_structure_du_10_4() {
        val json = PlanJson.exporter(piece())
        val root = JSONObject(json)
        assertEquals("plan3d", root.getString("format"))
        assertEquals(1, root.getInt("version"))
        assertEquals("", root.getJSONObject("projet").getString("id"))
        val lv = root.getJSONArray("niveaux").getJSONObject(0)
        val pj = lv.getJSONArray("pieces").getJSONObject(0)
        assertEquals("piece-1", pj.getString("id"))
        assertEquals("Séjour <A&B> \"principal\"", pj.getString("nom"))
        assertEquals("sejour", pj.getString("type"))
        assertEquals(2.52, pj.getDouble("hauteur_m"), 1e-9)
        assertEquals(12.36, pj.getDouble("surface_m2"), 1e-6)
        assertEquals(14.24, pj.getDouble("perimetre_m"), 1e-6)
        assertEquals(88, pj.getJSONObject("score").getInt("total"))
        assertEquals(37.5, pj.getJSONObject("nord").getDouble("angle_axe_x_deg"), 1e-9)
        assertEquals(1.5, pj.getJSONObject("nord").getDouble("declinaison_deg"), 1e-9)
        assertEquals(0.4, pj.getDouble("sol_pente_pct"), 1e-9)
        val m = pj.getJSONArray("murs").getJSONObject(0)
        assertEquals("m1", m.getString("id"))
        assertEquals(0.0, m.getJSONArray("debut").getDouble(0), 1e-9)
        assertEquals(4.12, m.getJSONArray("fin").getDouble(0), 1e-9)
        assertEquals(4.12, m.getDouble("longueur_m"), 1e-6)
        assertEquals("mesure", m.getString("statut"))
        assertEquals(0.10, m.getDouble("epaisseur_m"), 1e-9)
        assertEquals("orthogonalisation", m.getJSONArray("corrections").getJSONObject(0).getString("type"))
        val o = pj.getJSONArray("ouvertures").getJSONObject(0)
        assertEquals("porte", o.getString("type"))
        assertEquals("m1", o.getString("mur_id"))
        assertEquals(0.83, o.getDouble("largeur_m"), 1e-9)
        assertEquals(2, pj.getJSONArray("points_interet").length())
        assertEquals("mesh.glb", pj.getJSONObject("fichiers").getString("maillage"))
        assertEquals(16, pj.getJSONArray("transform_niveau").length())
    }

    @Test fun json_natif_aller_retour_piece_equivalente() {
        val src = piece()
        val json = PlanJson.exporter(src)
        val dst = PlanJson.importer(json)
        assertEquals(src.id, dst.id)
        assertEquals(src.nom, dst.nom)
        assertEquals(src.type, dst.type)
        assertEquals(src.hauteurM, dst.hauteurM, 1e-9)
        assertEquals(src.nom, dst.nom)
        assertEquals(src.score!!.total, dst.score!!.total)
        assertEquals(src.score!!.ecartBouclageCm, dst.score!!.ecartBouclageCm, 1e-9)
        assertEquals(src.nord!!.reference, dst.nord!!.reference)
        assertEquals(src.nord!!.angleAxeXDeg, dst.nord!!.angleAxeXDeg, 1e-9)
        assertEquals(src.nord!!.declinaisonDeg!!, dst.nord!!.declinaisonDeg!!, 1e-9)
        assertEquals(src.solPentePct, dst.solPentePct, 1e-9)
        assertEquals(src.murs.size, dst.murs.size)
        for (i in src.murs.indices) {
            val a = src.murs[i]; val b = dst.murs[i]
            assertEquals(a.id, b.id)
            assertEquals(a.debut.x, b.debut.x, 1e-9)
            assertEquals(a.debut.y, b.debut.y, 1e-9)
            assertEquals(a.fin.x, b.fin.x, 1e-9)
            assertEquals(a.fin.y, b.fin.y, 1e-9)
            assertEquals(a.statut, b.statut)
            assertEquals(a.epaisseurM, b.epaisseurM, 1e-9)
            assertEquals(a.incertitudeM, b.incertitudeM, 1e-9)
            assertEquals(a.corrections.size, b.corrections.size)
            if (a.corrections.isNotEmpty()) {
                assertEquals(a.corrections[0].type, b.corrections[0].type)
                assertEquals(a.corrections[0].avant, b.corrections[0].avant, 1e-9)
                assertEquals(a.corrections[0].appliquee, b.corrections[0].appliquee)
            }
        }
        assertEquals(src.ouvertures.size, dst.ouvertures.size)
        for (i in src.ouvertures.indices) {
            val a = src.ouvertures[i]; val b = dst.ouvertures[i]
            assertEquals(a.id, b.id); assertEquals(a.murId, b.murId); assertEquals(a.type, b.type)
            assertEquals(a.positionM, b.positionM, 1e-9)
            assertEquals(a.largeurM, b.largeurM, 1e-9)
            assertEquals(a.hauteurM, b.hauteurM, 1e-9)
            assertEquals(a.allegeM, b.allegeM, 1e-9)
            assertEquals(a.sensOuverture, b.sensOuverture)
        }
        assertEquals(2, dst.pointsInteret.size)
        assertEquals("prise", dst.pointsInteret[0].type)
        assertEquals("m1", dst.pointsInteret[0].murId)
        assertEquals("mur gauche", dst.pointsInteret[0].note)
        assertEquals("mesh.glb", dst.fichiers["maillage"])
        assertEquals(src.surfaceM2(), dst.surfaceM2(), 1e-6)
        assertEquals(src.perimetreM(), dst.perimetreM(), 1e-6)
    }

    @Test fun json_natif_aller_retour_projet() {
        val projet = Project(id = "prj", nom = "Appartement", creeLe = "2026-12-19T10:00:00Z")
        val rdc = Level(id = "n1", nom = "RDC", altitudeM = 0.0)
        rdc.pieces.add(piece())
        val etage = Level(id = "n2", nom = "R+1", altitudeM = 2.8)
        val p2 = Piece(id = "piece-2", nom = "Chambre", type = "chambre")
        p2.murs.add(Wall("m1", Pt(0.0, 0.0), Pt(3.0, 0.0)))
        p2.murs.add(Wall("m2", Pt(3.0, 0.0), Pt(3.0, 2.5)))
        p2.murs.add(Wall("m3", Pt(3.0, 2.5), Pt(0.0, 2.5)))
        p2.murs.add(Wall("m4", Pt(0.0, 2.5), Pt(0.0, 0.0)))
        etage.pieces.add(p2)
        projet.niveaux.add(rdc)
        projet.niveaux.add(etage)
        val json = PlanJson.exporterProjet(projet)
        val back = PlanJson.importerProjet(json)
        assertEquals("prj", back.id)
        assertEquals("Appartement", back.nom)
        assertEquals("2026-12-19T10:00:00Z", back.creeLe)
        assertEquals(2, back.niveaux.size)
        assertEquals("RDC", back.niveaux[0].nom)
        assertEquals("R+1", back.niveaux[1].nom)
        assertEquals(2.8, back.niveaux[1].altitudeM, 1e-9)
        assertEquals("Séjour <A&B> \"principal\"", back.niveaux[0].pieces[0].nom)
        assertEquals("Chambre", back.niveaux[1].pieces[0].nom)
        assertEquals(4, back.niveaux[1].pieces[0].murs.size)
        assertEquals(7.5, back.niveaux[1].pieces[0].surfaceM2(), 1e-9)
    }

    @Test fun json_importer_json_invalide_ou_vide_ne_plante_pas() {
        val p = PlanJson.importer("{\"format\":\"plan3d\",\"version\":1,\"niveaux\":[]}")
        assertEquals("", p.id)
        assertTrue(p.murs.isEmpty())
        val prj = PlanJson.importerProjet("{\"format\":\"plan3d\",\"version\":1}")
        assertEquals("", prj.nom)
        assertTrue(prj.niveaux.isEmpty())
    }

    // -----------------------------------------------------------------------------------
    // CSV
    // -----------------------------------------------------------------------------------

    @Test fun csv_pieces_bom_crlf_et_colonnes() {
        val p2 = Piece(id = "p2", nom = "WC; \"nord\"", type = "wc", hauteurM = 2.50)
        p2.murs.add(Wall("m1", Pt(0.0, 0.0), Pt(2.0, 0.0)))
        p2.murs.add(Wall("m2", Pt(2.0, 0.0), Pt(2.0, 2.0)))
        p2.murs.add(Wall("m3", Pt(2.0, 2.0), Pt(0.0, 2.0)))
        p2.murs.add(Wall("m4", Pt(0.0, 2.0), Pt(0.0, 0.0)))
        val csv = PlanCsv.exporter(listOf(piece(), p2))
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\r\n"))
        val lignes = csv.trimEnd('\r', '\n').split("\r\n")
        assertEquals(3, lignes.size)
        assertEquals("nom;type;surface_m2;perimetre_m;hauteur_m;nb_ouvertures;score", lignes[0].trimStart('\uFEFF'))
        val c = lignes[1].split(';')
        assertEquals("\"Séjour <A&B> \"\"principal\"\"\"", c[0])
        assertEquals("sejour", c[1])
        assertEquals("12.36", c[2])
        assertEquals("14.24", c[3])
        assertEquals("2.52", c[4])
        assertEquals("2", c[5])
        assertEquals("88", c[6])
        // Nom contenant ; et " : echappe et entre guillemets.
        assertTrue(lignes[2].startsWith("\"WC; \"\"nord\"\"\";wc;4.00;8.00;2.50;0;"))
    }

    // -----------------------------------------------------------------------------------
    // GLB / OBJ / MTL
    // -----------------------------------------------------------------------------------

    @Test fun glb_en_tete_chunks_et_json_valides() {
        val bytes = PlanGltf.exporterGlb(piece())
        assertTrue(bytes.size > 100)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, buf.getInt(0)) // "glTF"
        assertEquals(2, buf.getInt(4))
        assertEquals(bytes.size, buf.getInt(8))
        val jsonLen = buf.getInt(12)
        assertEquals(0x4E4F534A, buf.getInt(16)) // "JSON"
        assertEquals(0, jsonLen % 4)
        val jsonBytes = bytes.copyOfRange(20, 20 + jsonLen)
        val json = JSONObject(String(jsonBytes, Charsets.UTF_8))
        assertEquals("2.0", json.getJSONObject("asset").getString("version"))
        val binHeaderOff = 20 + jsonLen
        val binLen = buf.getInt(binHeaderOff)
        assertEquals(0x004E4942, buf.getInt(binHeaderOff + 4)) // "BIN\0"
        assertEquals(bytes.size, binHeaderOff + 8 + binLen)
        assertEquals(0, binLen % 4)
        // Buffer unique coherent avec le chunk BIN.
        val buffer = json.getJSONArray("buffers").getJSONObject(0)
        assertEquals(binLen, buffer.getInt("byteLength"))
        // Material gris clair.
        val mat = json.getJSONArray("materials").getJSONObject(0)
        val base = mat.getJSONObject("pbrMetallicRoughness").getJSONArray("baseColorFactor")
        assertEquals(0.8, base.getDouble(0), 1e-9)
        assertEquals(1.0, base.getDouble(3), 1e-9)
        // Accesaires : POSITION et NORMAL de meme taille, indices multiples de 3.
        val acc = json.getJSONArray("accessors")
        val pos = acc.getJSONObject(0)
        val nor = acc.getJSONObject(1)
        val idx = acc.getJSONObject(2)
        assertEquals("VEC3", pos.getString("type"))
        assertEquals(5126, pos.getInt("componentType"))
        assertEquals(pos.getInt("count"), nor.getInt("count"))
        assertTrue(pos.getInt("count") > 0)
        assertEquals(0, idx.getInt("count") % 3)
        assertTrue(idx.getInt("count") > 0)
        assertEquals("SCALAR", idx.getString("type"))
        assertTrue(idx.getInt("componentType") == 5123 || idx.getInt("componentType") == 5125)
        // min / max obligatoires et coherents avec les donnees du chunk BIN.
        assertNotNull(pos.getJSONArray("min"))
        assertNotNull(pos.getJSONArray("max"))
        assertEquals(3, pos.getJSONArray("min").length())
        assertEquals(3, pos.getJSONArray("max").length())
        val views = json.getJSONArray("bufferViews")
        for (i in 0 until views.length()) {
            val v = views.getJSONObject(i)
            assertEquals(0, v.getInt("byteOffset") % 4)
            assertTrue(v.getInt("byteOffset") + v.getInt("byteLength") <= binLen)
        }
        // Verification des tableaux binaires.
        val binStart = binHeaderOff + 8
        val nbS = pos.getInt("count")
        val posView = views.getJSONObject(pos.getInt("bufferView"))
        var minX = Double.MAX_VALUE; var maxY = -Double.MAX_VALUE; var minZ = Double.MAX_VALUE
        for (i in 0 until nbS) {
            val off = binStart + posView.getInt("byteOffset") + i * 12
            val x = buf.getFloat(off).toDouble()
            val y = buf.getFloat(off + 4).toDouble()
            val z = buf.getFloat(off + 8).toDouble()
            if (x < minX) minX = x
            if (y > maxY) maxY = y
            if (z < minZ) minZ = z
        }
        assertEquals(pos.getJSONArray("min").getDouble(0), minX, 1e-4)
        assertEquals(pos.getJSONArray("max").getDouble(1), maxY, 1e-4)
        assertEquals(pos.getJSONArray("min").getDouble(2), minZ, 1e-4)
        // Les indices restent dans les bornes des sommets.
        val idxView = views.getJSONObject(idx.getInt("bufferView"))
        var maxIdx = -1
        val nIdx = idx.getInt("count")
        for (i in 0 until nIdx) {
            val off = binStart + idxView.getInt("byteOffset") + if (idx.getInt("componentType") == 5123) i * 2 else i * 4
            val v = if (idx.getInt("componentType") == 5123) buf.getShort(off).toInt() and 0xFFFF else buf.getInt(off)
            if (v > maxIdx) maxIdx = v
        }
        assertTrue(maxIdx < nbS)
        // Triangulation attendue : 4 murs x 12 triangles + 2 sol + 2 plafond = 52 triangles.
        assertEquals(52 * 3, nIdx)
    }

    @Test fun glb_piece_vide_reste_valide() {
        val bytes = PlanGltf.exporterGlb(Piece(id = "v", nom = "Vide"))
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(0x46546C67, buf.getInt(0))
        assertEquals(bytes.size, buf.getInt(8))
        val jsonLen = buf.getInt(12)
        val json = JSONObject(String(bytes.copyOfRange(20, 20 + jsonLen), Charsets.UTF_8))
        assertEquals("2.0", json.getJSONObject("asset").getString("version"))
        assertEquals(0, json.getJSONArray("accessors").getJSONObject(0).getInt("count"))
    }

    @Test fun obj_groupes_et_mtl() {
        val obj = PlanGltf.exporterObj(piece())
        assertTrue(obj.contains("mtllib plan3d.mtl"))
        assertTrue(obj.contains("g murs"))
        assertTrue(obj.contains("g sol"))
        assertTrue(obj.contains("g plafond"))
        assertTrue(obj.contains("usemtl gris_clair"))
        assertTrue(obj.contains("\nv 0.0000"))
        assertTrue(obj.contains("\nvn "))
        assertTrue(obj.contains("\nf "))
        // 52 triangles => 52 lignes "f ".
        assertEquals(52, obj.lines().count { it.startsWith("f ") })
        val mtl = PlanGltf.exporterMtl()
        assertTrue(mtl.contains("newmtl gris_clair"))
        assertTrue(mtl.contains("Kd 0.8000 0.8000 0.8000"))
        val vide = PlanGltf.exporterObj(Piece(id = "v", nom = "Vide"))
        assertTrue(vide.contains("mtllib"))
        assertFalse(vide.contains("\nf "))
        val glbVide = PlanGltf.exporterGlb(Piece(id = "v", nom = "Vide"))
        assertTrue(abs(glbVide.size) > 0)
    }
}
