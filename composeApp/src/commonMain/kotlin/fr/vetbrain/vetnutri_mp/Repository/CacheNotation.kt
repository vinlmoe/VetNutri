package fr.vetbrain.vetnutri_mp.Repository

import fr.vetbrain.vetnutri_mp.Data.ExamCopyImportSession
import fr.vetbrain.vetnutri_mp.Data.RuleSnapshotEntry
import fr.vetbrain.vetnutri_mp.Data.jsonNotation
import fr.vetbrain.vetnutri_mp.Examens.ReponsesRendues
import fr.vetbrain.vetnutri_mp.PlatformFile.PlatformFile
import fr.vetbrain.vetnutri_mp.Service.FileService
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer

private const val ORIGINE = "CacheNotation"
private const val HISTORIQUE_MAX = 20
private const val REPONSES = "reponses.json"
private val lecteurReponses = MapSerializer(String.serializer(), ReponsesRendues.serializer())
private const val PREFIXE_SESSION = "import_session_"
private const val DERNIERE_SESSION = "import_session.json"
private const val PREFIXE_VERSION = "rule_snapshot_"
private val INTERDITS_DANS_UN_NOM = Regex("[^a-zA-Z0-9._-]")

/** Fichiers d'une notation gardés sur l'appareil, par examen : imports, versions du barème et copies téléchargées. */
internal class CacheNotation(private val fichiers: FileService) {

    /** Réponses déjà lues : la version web n'a pas de fichiers. */
    private val enMemoire = mutableMapOf<Pair<String, String>, Map<String, ReponsesRendues>>()

    private fun nomSur(texte: String) = texte.replace(INTERDITS_DANS_UN_NOM, "_")

    private suspend fun sousDossier(parent: PlatformFile, nom: String): PlatformFile =
        fichier(parent, nom).also { fichiers.createDirectoryIfNotExists(it) }

    private fun fichier(dossier: PlatformFile, nom: String) = PlatformFile.create("${dossier.absolutePath}/$nom")

    private suspend fun dossierExamen(examId: String, exerciseId: String): PlatformFile = sousDossier(
        sousDossier(fichiers.getDataDirectory(), "exam_grading_cache"), "${nomSur(examId)}_${nomSur(exerciseId)}"
    )

    private suspend fun ecrire(fichier: PlatformFile, texte: String) {
        fichiers.writeText(fichier, texte)
            .onFailure { AppLog.w(ORIGINE, "${fichier.name} non écrit : ${it.message}") }
    }

    private suspend fun lire(fichier: PlatformFile): String? =
        fichiers.readText(fichier)
            .onFailure { AppLog.w(ORIGINE, "${fichier.name} non lu : ${it.message}") }
            .getOrNull()?.takeIf { it.isNotBlank() }

    private suspend fun <T> lire(fichier: PlatformFile, lecteur: KSerializer<T>): T? {
        val texte = lire(fichier) ?: return null
        return try {
            jsonNotation.decodeFromString(lecteur, texte)
        } catch (e: IllegalArgumentException) {
            AppLog.w(ORIGINE, "${fichier.name} illisible : ${e.message}")
            null
        }
    }

    /** Fichiers de l'examen dont le nom commence par [prefixe], lus ; les plus récents selon [date]. */
    private suspend fun <T> historique(
        examId: String,
        exerciseId: String,
        prefixe: String,
        lecteur: KSerializer<T>,
        date: (T) -> Long
    ): List<Pair<PlatformFile, T>> =
        fichiers.listFiles(dossierExamen(examId, exerciseId))
            .filter { it.name.startsWith(prefixe) && it.name.endsWith(".json") }
            .mapNotNull { fichier -> lire(fichier, lecteur)?.let { fichier to it } }
            .sortedByDescending { (_, valeur) -> date(valeur) }
            .take(HISTORIQUE_MAX)

    /** Garde [session] dans l'historique, et comme dernier import de son examen. */
    suspend fun ecrireSession(session: ExamCopyImportSession) {
        val id = session.sessionId.ifBlank { session.importedAtEpochMs.toString() }
        val texte = jsonNotation.encodeToString(ExamCopyImportSession.serializer(), session.copy(sessionId = id))
        val dossier = dossierExamen(session.examId, session.exerciseId)
        ecrire(fichier(dossier, DERNIERE_SESSION), texte)
        ecrire(fichier(dossier, "$PREFIXE_SESSION$id.json"), texte)
    }

    /** Dernier import de l'examen ; null s'il n'y en a pas. */
    suspend fun derniereSession(examId: String, exerciseId: String): ExamCopyImportSession? =
        fichier(dossierExamen(examId, exerciseId), DERNIERE_SESSION).takeIf { fichiers.fileExists(it) }
            ?.let { lire(it, ExamCopyImportSession.serializer()) }

    /** Imports de l'examen, du plus récent au plus ancien. */
    suspend fun sessions(examId: String, exerciseId: String): List<ExamCopyImportSession> =
        historique(examId, exerciseId, PREFIXE_SESSION, ExamCopyImportSession.serializer()) { it.importedAtEpochMs }
            .map { (fichier, session) ->
                // Anciennes sessions sans identifiant : il se lit dans le nom du fichier
                val id = session.sessionId.ifBlank { fichier.name.removePrefix(PREFIXE_SESSION).removeSuffix(".json") }
                session.copy(sessionId = id)
            }

    suspend fun ecrireVersion(version: RuleSnapshotEntry) {
        val dossier = dossierExamen(version.rule.examId, version.rule.exerciseId)
        ecrire(
            fichier(dossier, "$PREFIXE_VERSION${nomSur(version.snapshotId)}.json"),
            jsonNotation.encodeToString(RuleSnapshotEntry.serializer(), version)
        )
    }

    /** Versions enregistrées du barème, de la plus récente à la plus ancienne. */
    suspend fun versions(examId: String, exerciseId: String): List<RuleSnapshotEntry> =
        historique(examId, exerciseId, PREFIXE_VERSION, RuleSnapshotEntry.serializer()) { it.savedAtEpochMs }
            .map { it.second }

    /** Questions et réponses des copies remises en ligne, par animal importé. */
    suspend fun ecrireReponses(examId: String, exerciseId: String, reponses: Map<String, ReponsesRendues>) {
        enMemoire[examId to exerciseId] = reponses
        ecrire(fichier(dossierExamen(examId, exerciseId), REPONSES), jsonNotation.encodeToString(lecteurReponses, reponses))
    }

    suspend fun reponses(examId: String, exerciseId: String): Map<String, ReponsesRendues> =
        enMemoire[examId to exerciseId] ?: fichier(dossierExamen(examId, exerciseId), REPONSES).takeIf { fichiers.fileExists(it) }
            ?.let { lire(it, lecteurReponses) }.orEmpty()

    /** Dossier des copies téléchargées de l'examen. */
    suspend fun dossierCopies(examId: String, exerciseId: String): PlatformFile =
        sousDossier(dossierExamen(examId, exerciseId), "bins")

    /** Copie [id] déjà téléchargée ; null si elle ne l'est pas. */
    suspend fun lireCopie(dossier: PlatformFile, id: String): String? =
        fichier(dossier, "${nomSur(id)}.json").takeIf { fichiers.fileExists(it) }?.let { lire(it) }

    suspend fun ecrireCopie(dossier: PlatformFile, id: String, json: String) =
        ecrire(fichier(dossier, "${nomSur(id)}.json"), json)
}
