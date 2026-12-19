package fr.fh.plan3d

import fr.fh.plan3d.export.PlanCsv
import fr.fh.plan3d.export.PlanDxf
import fr.fh.plan3d.export.PlanGltf
import fr.fh.plan3d.export.PlanJson
import fr.fh.plan3d.export.PlanPdf
import fr.fh.plan3d.export.PlanSvg
import fr.fh.plan3d.metre.Metre
import fr.fh.plan3d.metre.RegleDeduction
import fr.fh.plan3d.model.Level
import fr.fh.plan3d.model.Opening
import fr.fh.plan3d.model.Piece
import fr.fh.plan3d.model.Poi
import fr.fh.plan3d.model.Project
import fr.fh.plan3d.model.Pt
import fr.fh.plan3d.model.Wall
import fr.fh.plan3d.ui.Evaluation
import fr.fh.plan3d.ui.pieceDemo
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Génère des fichiers d'exemple réels dans app/build/samples pour inspection
 * (rendu PDF, valibilité GLB/DXF/SVG) : ces fichiers servent de preuve de sortie.
 */
class SampleFilesTest {

    @Test
    fun genere_les_fichiers_de_demonstration() {
        val dossier = File("build/samples").also { it.mkdirs() }
        val piece = pieceDemo()
        piece.pointsInteret.add(Poi("p1", "prise", 1.0, 0.05, 1.1, "m1"))
        piece.pointsInteret.add(Poi("p2", "radiateur", 4.05, 1.5, 0.15, "m2"))
        piece.score = Evaluation.calculer(piece)

        val projet = Project("demo", "Appartement Asnières")
        projet.niveaux.add(Level("n1", "RDC").apply { pieces.add(piece) })

        val pdf = File(dossier, "demo-plan.pdf")
        pdf.writeBytes(PlanPdf.exporter(piece))
        val glb = File(dossier, "demo-modele.glb")
        glb.writeBytes(PlanGltf.exporterGlb(piece))
        File(dossier, "demo-plan.svg").writeText(PlanSvg.exporter(piece))
        File(dossier, "demo-plan.dxf").writeText(PlanDxf.exporter(piece))
        File(dossier, "demo-plan3d.json").writeText(PlanJson.exporter(piece, projet))
        File(dossier, "demo-pieces.csv").writeText(PlanCsv.exporter(listOf(piece)))
        File(dossier, "demo-modele.obj").writeText(PlanGltf.exporterObj(piece))
        File(dossier, "demo-modele.mtl").writeText(PlanGltf.exporterMtl())
        val mp = Metre.calculer(piece, RegleDeduction.TOUTES, 0.0, "RDC")
        File(dossier, "demo-metre.json").writeText(Metre.jsonProjet(projet.nom, listOf(mp), RegleDeduction.TOUTES))

        assertTrue(pdf.length() > 1000)
        assertTrue(glb.length() > 1000)
        // Réimport du JSON natif
        val relu = PlanJson.importerProjet(File(dossier, "demo-plan3d.json").readText())
        assertTrue(relu.niveaux.first().pieces.first().murs.size == piece.murs.size)
    }
}
