package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.lireOuNull
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import java.io.File
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json

/**
 * Lien avec les documents LaTeX, dont la liste est gardée dans [fichier] : vetnutri.sty dépose une demande pendant la
 * compilation, le logiciel écrit ce qui manque dans le dossier « vetnutri » du document, puis le numéro de la demande
 * dans sa réponse.
 */
internal class LienLatex(fichier: File, private val enregistres: Enregistres, private val base: BasePartagee) {
    val documents = DocumentsLatex(fichier)

    /** Demandes d'une même compilation, qui se suivent ; [faits] : ce qu'elle a déjà fait écrire. */
    private class Compilation(var numero: Int = 0, val faits: MutableSet<String> = mutableSetOf())

    private val compilations = mutableMapOf<File, Compilation>()

    /** Répond aux demandes en attente ; vrai s'il y en avait. [relister] : cherche aussi de nouveaux sous-dossiers. */
    suspend fun relever(relister: Boolean): Boolean {
        val enAttente = documents.demandes(relister)
        enAttente.forEach { repondre(it) }
        return enAttente.isNotEmpty()
    }

    private suspend fun repondre(fichier: File) {
        val texte = try {
            fichier.readText()
        } catch (e: IOException) {
            // LaTeX l'écrit peut-être à cet instant
            AppLog.d(TAG, "Demande LaTeX illisible : ${e.message}")
            return
        }
        val champs = texte.lines().filter { '=' in it }
            .associate { it.substringBefore('=') to it.substringAfter('=').trim() }
        fun champ(nom: String) = champs[nom].orEmpty()
        // Fichier encore en cours d'écriture : au prochain passage
        if ("fin" !in champs) return
        fichier.delete()
        val sortie = File(documents.dossierDe(fichier), VETNUTRI)
        val reponse = File(sortie, REPONSE)
        val numero = champ("demande").toIntOrNull() ?: return
        // Fin de la compilation : le même contenu qu'au début, sans quoi latexmk recompilerait sans fin
        if (numero == 0) {
            compilations -= sortie
            return ecrireSurPlace(reponse, "0")
        }
        ecrireSurPlace(reponse, "-$numero")
        val compilation = compilations[sortie]?.takeIf { it.numero == numero - 1 } ?: Compilation()
        compilation.numero = numero
        compilations[sortie] = compilation
        try {
            base.lire { source ->
                EcritureLatex(source, enregistres, sortie, compilation.faits)
                    .repondre(DemandeLatex(champ("animal"), champ("consultation"), champ("figure"), champ("tableau")))
            }
        } catch (e: Throwable) {
            // Aussi un manque de mémoire : une demande qui échoue ne coupe pas le lien des autres documents
            e.rethrowIfCancellation()
            AppLog.w(TAG, "Demande LaTeX : ${e.message}", e)
        } finally {
            ecrireSurPlace(reponse, "$numero")
        }
    }

    /**
     * Prépare le document [tex] et le relie au logiciel, qui répondra pendant ses compilations. Rend les erreurs à
     * montrer.
     */
    suspend fun relier(tex: File, sty: String): List<String> = withContext(AppDispatchers.IO) {
        val document = tex.absoluteFile
        val sortie = File(document.parentFile, VETNUTRI)
        sortie.mkdirs()
        File(sortie, "lien.txt").writeText(translate("documents.latex.lien") + "\n")
        ecrireSurPlace(File(sortie, REPONSE), "0")
        File(document.parentFile, InstallationModules.STYLE).writeText(sty)
        documents.ajouter(document)
        base.lire { source -> EcritureLatex(source, enregistres, sortie).preparer(tex) }
    }

    /**
     * Au démarrage et au changement de langue : le vetnutri.sty des documents reliés suit la version du logiciel,
     * comme les modules.
     */
    fun mettreAJourStyles(sty: String) {
        val styles = documents.liste.value.map { File(File(it).absoluteFile.parentFile, InstallationModules.STYLE) }
        styles.distinct().forEach { style ->
            lireOuNull(TAG, "${style.name} non mis à jour") {
                if (style.isFile && style.readText() != sty) style.writeText(sty)
            }
        }
    }

    /** Windows refuse de remplacer un fichier que LaTeX lit au même instant : quelques essais. */
    private suspend fun ecrireSurPlace(fichier: File, texte: String) {
        repeat(ESSAIS) {
            try {
                return fichier.writeText(texte + "\n")
            } catch (e: IOException) {
                if (it == ESSAIS - 1) AppLog.w(TAG, "Réponse LaTeX non écrite : ${e.message}")
            }
            delay(20)
        }
    }

    private companion object {
        const val TAG = "Modules"
        const val VETNUTRI = "vetnutri"
        const val REPONSE = "reponse.txt"
        const val ESSAIS = 20
    }
}

/** Documents LaTeX reliés au logiciel : il surveille leur dossier, où vetnutri.sty dépose ses demandes. */
internal class DocumentsLatex(fichier: File) {
    private val carnet = CarnetFichier(fichier)
    private val _liste = MutableStateFlow(
        lireOuNull("Modules", "Liste des documents LaTeX illisible") {
            carnet.lire()?.let { Json.decodeFromString<List<String>>(it) }
        }.orEmpty()
    )

    /** Du plus récemment relié au plus ancien. */
    val liste: StateFlow<List<String>> = _liste.asStateFlow()

    private var sousDossiers: Map<File, List<File>> = emptyMap()

    fun ajouter(tex: File) = garder(listOf(tex.path) + (_liste.value - tex.path))

    fun retirer(tex: String) = garder(_liste.value - tex)

    private fun garder(documents: List<String>) {
        carnet.ecrire(Json.encodeToString(documents))
        _liste.value = documents
        sousDossiers = emptyMap()
    }

    /**
     * Demandes en attente : à côté du document, ou dans le sous-dossier de sortie d'une compilation
     * (« -output-directory »).
     */
    fun demandes(relister: Boolean): List<File> {
        if (relister || sousDossiers.isEmpty()) {
            sousDossiers = _liste.value.mapNotNull { File(it).parentFile }.distinct()
                .associateWith { d -> listOf(d) + d.listFiles { f -> f.isDirectory && !f.isHidden }.orEmpty() }
        }
        return sousDossiers.values.flatten().distinct().map { File(it, "vetnutri-demande.txt") }.filter { it.isFile }
    }

    /** Dossier du document qui a fait cette demande. */
    fun dossierDe(demande: File): File {
        val depot = demande.parentFile
        if (depot in sousDossiers) return depot
        return sousDossiers.entries.firstOrNull { depot in it.value }?.key ?: depot
    }
}
