package fr.fh.plan3d.data

import android.content.Context
import fr.fh.plan3d.export.PlanJson
import fr.fh.plan3d.model.Project
import fr.fh.plan3d.util.Diag
import java.io.File

/**
 * Stockage local des projets : un fichier JSON par projet dans le stockage
 * privé de l'application. Aucune donnée ne sort du téléphone sans export
 * volontaire (ENF-01, ENF-02).
 */
object PlanStore {

    private const val DOSSIER = "projets"
    private const val EXPORTS = "exports"

    fun dossier(ctx: Context): File =
        File(ctx.filesDir, DOSSIER).also { if (!it.exists()) it.mkdirs() }

    fun dossierExports(ctx: Context): File =
        File(ctx.filesDir, EXPORTS).also { if (!it.exists()) it.mkdirs() }

    fun lister(ctx: Context): List<Project> {
        val fichiers = dossier(ctx).listFiles { f -> f.extension == "json" } ?: return emptyList()
        return fichiers.mapNotNull { f ->
            runCatching { PlanJson.importerProjet(f.readText()) }
                .onFailure { Diag.record("store/lecture", it) }
                .getOrNull()
        }.sortedByDescending { it.creeLe }
    }

    fun enregistrer(ctx: Context, projet: Project) {
        val f = File(dossier(ctx), "${projet.id}.json")
        f.writeText(PlanJson.exporterProjet(projet))
    }

    fun supprimer(ctx: Context, projet: Project) {
        File(dossier(ctx), "${projet.id}.json").delete()
    }

    /** Écrit un export dans le dossier privé et retourne le fichier. */
    fun ecrireExport(ctx: Context, nomFichier: String, contenu: ByteArray): File {
        val f = File(dossierExports(ctx), nomFichier)
        f.writeBytes(contenu)
        return f
    }

    fun ecrireExportTexte(ctx: Context, nomFichier: String, contenu: String): File =
        ecrireExport(ctx, nomFichier, contenu.toByteArray(Charsets.UTF_8))
}
