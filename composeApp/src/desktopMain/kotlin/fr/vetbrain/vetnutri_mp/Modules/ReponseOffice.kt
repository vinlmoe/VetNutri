package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Modules.ProtocoleOffice.ligne
import fr.vetbrain.vetnutri_mp.Modules.ProtocoleOffice.ligneTableau
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import java.io.File
import kotlin.random.Random

/**
 * Lignes de la réponse à la demande [numero] d'une macro, relues dans [source]. Les figures sont écrites dans
 * [dossier], à côté de la réponse.
 */
internal class ReponseOffice(
    private val source: SourceModules, private val enregistres: Enregistres, private val dossier: File,
    private val numero: String
) {
    private var images = 0

    /** Ce que l'utilisateur vient de choisir, pour un document qui connaît déjà [documents]. */
    suspend fun inserer(choix: Choix, documents: List<DossierDocument>): List<String>? = when (choix) {
        is Choix.Libre -> listOf(libre(choix.genre, choix.nom, nombreBrut(choix.largeur)))
        is Choix.Element -> {
            val x = source.dossier(choix.animal, choix.consultation)
            // Tiré au hasard : une valeur copiée dans un autre document n'y est pas reconnue
            val connu = documents.firstOrNull { it.animal == choix.animal && it.consultation == choix.consultation }
            val code = connu?.code
                ?: generateSequence { nouveauCode() }.first { neuf -> documents.none { it.code == neuf } }
            val valeurs = lazy { x.valeurs() }
            listOf(
                ligne("courant", code), ligneDossier(x, code, choix.animal, choix.consultation),
                element(x, valeurs, ElementDocument(code, choix.genre, choix.nom), nombreBrut(choix.largeur)).first()
            )
        }
        is Choix.Animal -> null
    }

    /** Valeurs, figures et tableaux du document, relus dans la base. */
    suspend fun actualiser(documents: List<DossierDocument>, elements: List<ElementDocument>): List<String> =
        elements.groupBy { it.code }.flatMap { (code, siens) ->
            val document = documents.firstOrNull { it.code == code }
            when {
                code.lowercase() in ContenuLibre.CODES -> siens.map { libreOuPerdu(it) }
                document == null -> siens.map { ligne("inconnu", code, it.nom) }
                else -> consultation(document, siens)
            }
        }

    private suspend fun consultation(document: DossierDocument, elements: List<ElementDocument>): List<String> {
        val x = try {
            source.dossier(document.animal, document.consultation)
        } catch (e: ErreurModule) {
            AppLog.d(TAG, "Consultation : ${e.message}")
            return listOf(ligne("perdu", document.code, document.libelle))
        }
        val valeurs = lazy { x.valeurs() }
        return listOf(ligneDossier(x, document.code, document.animal, document.consultation)) +
            elements.flatMap { element(x, valeurs, it, largeur = "") }
    }

    private suspend fun libreOuPerdu(e: ElementDocument): String = try {
        libre(e.genre, e.nom, largeur = "")
    } catch (erreur: ErreurModule) {
        AppLog.d(TAG, "${e.nom} : ${erreur.message}")
        val nom = e.nom.split('.').getOrElse(1) { "" }
        ligne("perdu", e.code, translate("documents.office.${e.code.lowercase()}", nom))
    }

    /** Comparaison de rations ou analyse d'aliments : son code tient lieu de celui d'un animal. */
    private suspend fun libre(genre: Genre, nom: String, largeur: String): String {
        val contenu = source.contenuLibre(nom, genre, enregistres)
            ?: throw ErreurModule(translate("documents.erreur.comparaisonInconnue", nom))
        if (genre == Genre.TABLEAU) return ligneTableau(contenu.code, nom, contenu.titre, contenu.tableau())
        val f = contenu.figure() ?: figureVide()
        return ligne("figure", contenu.code, nom, f.description, image(f), largeur)
    }

    /** Ligne de l'élément, puis, s'il manque à cette consultation, celle qui le dit absent. */
    private suspend fun element(
        x: DossierConsultation, valeurs: Lazy<List<ValeurModule>>, e: ElementDocument, largeur: String
    ): List<String> {
        val nom = e.nom
        fun sansContenu(libelle: (String?) -> String?) =
            listOf(libelle(NomElement.lire(nom)?.nom) ?: nom, x.animal.nom).joinToString(", ")

        val description: String
        val ligne: String
        val absent: Boolean
        when (e.genre) {
            Genre.VALEUR -> {
                val v = valeurs.value.nommee(nom)
                description = v?.description ?: nom
                ligne = ligne("valeur", e.code, nom, description, v?.texte ?: ABSENT)
                absent = v?.texte == null
            }
            Genre.FIGURE -> {
                val f = ouRien(nom) { x.figure(nom) { source.historique(x) } }
                description = f?.description
                    ?: sansContenu { cle -> NomFigure.entries.firstOrNull { it.cle == cle }?.libelle }
                ligne = ligne("figure", e.code, nom, description, image(f ?: figureVide()), largeur)
                absent = f == null
            }
            Genre.TABLEAU -> {
                val t = ouRien(nom) { x.tableau(nom) }
                description = t?.titre
                    ?: sansContenu { cle -> NomTableau.entries.firstOrNull { it.cle == cle }?.libelle }
                ligne = ligneTableau(e.code, nom, description, t)
                absent = t == null
            }
        }
        return if (absent) listOf(ligne, ligne("absent", e.code, description)) else listOf(ligne)
    }

    /** Null si [lire] échoue : un élément qui ne se calcule pas n'empêche pas de mettre à jour le reste du document. */
    private suspend fun <T : Any> ouRien(nom: String, lire: suspend () -> T?): T? = try {
        lire()
    } catch (e: ErreurModule) {
        AppLog.d(TAG, "$nom : ${e.message}")
        null
    } catch (e: Exception) {
        e.rethrowIfCancellation()
        AppLog.w(TAG, "$nom : ${e.message}", e)
        null
    }

    private fun image(f: FigureModule): String =
        "$numero-figure${++images}.png".also { f.ecrirePng(File(dossier, it)) }

    /** [consultation] vide : toujours la dernière. */
    private fun ligneDossier(x: DossierConsultation, code: String, animal: String, consultation: String): String {
        val libelle = listOfNotNull(
            x.animal.nom.ifBlank { translate("commun.sansNom") },
            translate("documents.office.derniere").takeIf { consultation.isEmpty() },
            x.consultation.date?.let { dateCourte(it) }
        ).joinToString(", ")
        return ligne("dossier", code, animal, consultation, libelle)
    }

    private companion object {
        const val TAG = "Modules"
        const val LETTRES = "abcdefghijklmnopqrstuvwxyz0123456789"

        fun nouveauCode(): String = String(CharArray(4) { LETTRES.random(Random) })
    }
}
