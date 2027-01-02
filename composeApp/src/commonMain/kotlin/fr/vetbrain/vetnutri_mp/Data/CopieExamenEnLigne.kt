package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Examens.CopieRemise
import fr.vetbrain.vetnutri_mp.Examens.DetailNotePubliee
import fr.vetbrain.vetnutri_mp.Examens.NoteAEnvoyer
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide

/*
 * Outils purs de la notation d'examen en ligne (docs/NOTATION_EXAMEN_EN_LIGNE.tex) :
 *  - côté étudiant, la copie figée à rendre (export JSON de l'animal réduit à la consultation
 *    choisie, rattachée à l'examen) ;
 *  - côté enseignant, la copie remise prête à importer dans la notation (identifiants propres à
 *    la remise, fiches déjà connues retirées) et les notes à publier.
 */

/** Préfixe des identifiants des lignes importées d'une copie remise en ligne. */
const val PREFIXE_COPIE_EN_LIGNE = "copie-"

/** Une remise (ou un cas) a un UUID : 36 caractères. */
internal const val LONGUEUR_ID_REMISE = 36
private val idSimple = Regex("^[A-Za-z0-9_-]{1,64}$")

/**
 * Préfixe des identifiants d'une remise : « copie-<remise>-<n° de remise>- ». Une nouvelle remise
 * de l'étudiant donne d'autres identifiants (l'ancienne copie importée est retirée, jamais
 * réécrite) ; deux remises différentes ne peuvent pas se rencontrer.
 */
fun prefixeCopieRemise(submissionId: String, attempt: Int): String = "$PREFIXE_COPIE_EN_LIGNE$submissionId-$attempt-"

/** Remise d'où vient un animal importé d'une copie en ligne (null pour un autre animal). */
fun remiseDeLAnimal(animalId: String?): String? {
    val id = animalId ?: return null
    val fin = PREFIXE_COPIE_EN_LIGNE.length + LONGUEUR_ID_REMISE
    if (!id.startsWith(PREFIXE_COPIE_EN_LIGNE) || id.length <= fin || id[fin] != '-') return null
    return id.substring(PREFIXE_COPIE_EN_LIGNE.length, fin)
}

/** Numéro écrit dans les identifiants d'une fiche importée d'une remise ou d'un cas (null pour une autre fiche). */
internal fun numeroDImport(animalId: String?): Int? {
    if (animalId == null || remiseDeLAnimal(animalId) == null) return null
    val debut = PREFIXE_COPIE_EN_LIGNE.length + LONGUEUR_ID_REMISE + 1
    return animalId.substring(debut).substringBefore('-', "").toIntOrNull()
}

/**
 * Numéro de la remise (attempt) d'où vient un animal importé d'une copie en ligne : celle que
 * l'enseignant a chargée, donc notée (null pour un autre animal).
 */
fun tentativeDeLAnimal(animalId: String?): Int? = numeroDImport(animalId)?.takeIf { it >= 1 }

/**
 * Copie à rendre : export JSON de l'animal ([exportJson], comme l'export d'un animal), réduit à
 * la consultation [consultationId] (et à ses rations) et rattachée à l'examen (identifiants
 * d'examen et d'exercice, numéro d'étudiant). Lève [IllegalArgumentException] sans animal ou
 * sans la consultation.
 */
fun preparerCopieARendre(
    exportJson: String,
    consultationId: String,
    examCode: String,
    exerciseCode: String,
    numeroEtudiant: String?
): String {
    val envelope = jsonEchange.decodeFromString(ApiEnvelope.serializer(), exportJson)
    val animal = requireNotNull(envelope.animals.singleOrNull()) { translate("examens.copie.unSeulAnimal") }
    val consultation = requireNotNull(animal.consultations.firstOrNull { it.uuid == consultationId }) {
        translate("examens.copie.consultationIntrouvable")
    }
    val rendu = animal.copy(
        exam = true,
        examStudentNumber = examCode.trim(),
        examExerciseId = exerciseCode.trim(),
        examStudentId = numeroEtudiant.ouNullSiVide() ?: animal.examStudentId,
        consultations = listOf(consultation)
    )
    return jsonEchange.encodeToString(ApiEnvelope.serializer(), envelope.copy(animals = listOf(rendu)))
}

/** Copie remise prête à importer : contenu, identifiant de l'animal importé, ou erreur de lecture. */
data class CopieRemisePreparee(
    val enveloppe: ApiEnvelope? = null, val animalId: String? = null, val erreur: String? = null
) {
    val json: String? by lazy { enveloppe?.let { jsonEchange.encodeToString(ApiEnvelope.serializer(), it) } }
}

/**
 * Identifiant de l'étudiant d'une copie remise (examStudentId de l'animal importé, identifiant de
 * la copie dans la notation et ses exports). Il repose sur le courriel du compte, propre à chaque
 * étudiant et vérifié à l'inscription : le numéro d'étudiant, que l'étudiant déclare librement
 * (deux étudiants peuvent déclarer le même), n'est qu'un complément affiché devant lui
 * (« numéro (courriel) »). Sans courriel : le nom, sinon l'identifiant de la remise (jamais le
 * numéro seul). Copie rendue sans compte : l'identifiant vient de la liste de l'enseignant, unique
 * dans l'examen ; le nom le complète.
 */
fun identifiantEtudiant(copie: CopieRemise): String {
    val courriel = copie.email.ouNullSiVide()
    val numero = copie.studentNumber.ouNullSiVide()
    val nom = copie.displayName.ouNullSiVide()
    return when {
        copie.withoutAccount && numero != null -> if (nom == null) numero else "$numero ($nom)"
        courriel != null && numero != null -> "$numero ($courriel)"
        courriel != null -> courriel
        else -> nom ?: copie.id
    }
}

/**
 * Prépare une copie remise pour l'import dans la base de l'enseignant (espace de l'école). La
 * copie est un contenu libre de l'étudiant : rien de ce qu'elle contient ne doit réécrire une
 * fiche de l'enseignant ni réutiliser un identifiant pris ailleurs (clés globales côté serveur).
 *  - animal, pesées, consultation, rations et lignes reçoivent des identifiants propres à la
 *    remise ([prefixeCopieRemise]) : les identifiants de l'espace de l'étudiant ne sont jamais
 *    réutilisés (ils y sont déjà pris) et deux copies ne s'écrasent pas ;
 *  - aliments et référentiels déjà connus de l'enseignant ([alimentsConnus], [referencesConnues] :
 *    base partagée, école) sont retirés de la copie (cités, pas réécrits) ; un aliment ou un
 *    référentiel inconnu (fiche personnelle de l'étudiant, d'un groupe…) est importé sous un
 *    identifiant propre à la remise, avec ses coefficients K, et la consultation (référentiel
 *    général, maladies, groupes d'un troupeau) suit ces nouveaux identifiants ;
 *  - équations : seules celles des référentiels importés sont gardées, sous un identifiant propre
 *    à la remise (celles des référentiels connus sont déjà chez l'enseignant) ; références
 *    bibliographiques, conseils, recettes, rations isolées et mots-clés de consultation sont
 *    retirés (propres à l'espace de l'étudiant, inutiles à la notation) ;
 *  - animal rattaché à l'examen : [examCode], [exerciseCode], identifiant de l'étudiant
 *    ([identifiantEtudiant]).
 */
fun preparerCopieRemise(
    copie: CopieRemise,
    examCode: String,
    exerciseCode: String,
    alimentsConnus: Set<String>,
    referencesConnues: Set<String>,
    /** La copie, si elle a déjà été lue. */
    lue: ApiEnvelope? = null
): CopieRemisePreparee {
    val texte = copie.copy ?: return CopieRemisePreparee(erreur = translate("copie.absente"))
    val envelope = lue ?: lireEnveloppe(texte, "CopieExamenEnLigne")
        ?: return CopieRemisePreparee(erreur = translate("copie.illisible"))
    val animal = envelope.animals.singleOrNull()
        ?: return CopieRemisePreparee(erreur = translate("copie.unSeulAnimal"))
    val prefixe = prefixeCopieRemise(copie.id, copie.attempt)
    val ids = mutableMapOf<String, String>()
    fun id(original: String): String = ids.getOrPut(original) {
        prefixe + if (idSimple.matches(original)) original else "n${ids.size}"
    }
    val aliments = envelope.foods.filter { it.uuid !in alimentsConnus }
    val alimentsRenommes = aliments.associate { it.uuid to id(it.uuid) }
    fun aliment(original: String) = alimentsRenommes[original] ?: original

    // Référentiels inconnus de l'enseignant : renommés, avec leurs coefficients et leurs équations
    val referencesImportees = envelope.references.filter { it.uuid !in referencesConnues }
    val equationsCitees = referencesImportees.flatMap { it.equationsCitees() }.toSet()
    val equations = envelope.equations.filter { it.uuid in equationsCitees }
    val equationsRenommees = equations.associate { it.uuid to id(it.uuid) }
    fun equation(original: String) = equationsRenommees[original] ?: original
    val referencesRenommees = referencesImportees.associate { it.uuid to id(it.uuid) }
    fun reference(original: String) = referencesRenommees[original] ?: original
    val references = referencesImportees.map { r ->
        r.copy(
            uuid = reference(r.uuid),
            equationBW = r.equationBW?.let(::equation),
            equationBEE = r.equationBEE?.let(::equation),
            equationDEcom = r.equationDEcom?.let(::equation),
            equationDEraw = r.equationDEraw?.let(::equation),
            equationME = r.equationME?.let(::equation),
            equationsNut = r.equationsNut.map(::equation),
            coefficients = r.coefficients.map { it.copy(uuid = id(it.uuid)) }
        )
    }

    val consultations = animal.consultations.map { c ->
        c.copy(
            uuid = id(c.uuid),
            keywords = emptyList(),
            referenceGeneraleId = c.referenceGeneraleId?.let(::reference),
            diseaseReferences = c.diseaseReferences.map(::reference),
            herdParameters = c.herdParameters.map { it.copy(referenceId = it.referenceId?.let(::reference)) },
            rations = c.rations.map { r ->
                r.copy(
                    uuid = id(r.uuid),
                    consultationId = id(c.uuid),
                    parentRationId = r.parentRationId?.let(::id),
                    items = r.items.map { it.copy(uuid = id(it.uuid), foodId = aliment(it.foodId)) }
                )
            },
            prescriptionSelectedRationIds = c.prescriptionSelectedRationIds.map(::id),
            weightForecastSelection = c.weightForecastSelection?.let { s ->
                s.copy(actuelles = s.actuelles.map(::id), proposees = s.proposees.map(::id))
            }
        )
    }
    val animalImporte = animal.copy(
        uuid = id(animal.uuid),
        exam = true,
        examStudentNumber = examCode.trim(),
        examExerciseId = exerciseCode.trim(),
        examStudentId = identifiantEtudiant(copie),
        weights = animal.weights.map { it.copy(uuid = id(it.uuid)) },
        consultations = consultations
    )
    val importee = envelope.copy(
        animals = listOf(animalImporte),
        foods = aliments.map { f -> f.copy(uuid = aliment(f.uuid), rationId = f.rationId?.let { ids[it] ?: it }) },
        rations = emptyList(),
        recipes = emptyList(),
        equations = equations.map { it.copy(uuid = equation(it.uuid)) },
        biblioRefs = emptyList(),
        references = references,
        conseils = emptyList(),
        consultationKeywords = emptyList()
    )
    return CopieRemisePreparee(
        enveloppe = importee,
        animalId = animalImporte.uuid
    )
}

/** Aliments puis référentiels donnés avec une copie (pour savoir lesquels l'enseignant connaît déjà). */
internal fun fichesCitees(copie: ApiEnvelope?): Pair<Set<String>, Set<String>> =
    copie?.foods.orEmpty().map { it.uuid }.toSet() to copie?.references.orEmpty().map { it.uuid }.toSet()

/** Longueur d'un libellé acceptée par le serveur. */
private const val LIBELLE_PUBLIE_MAX = 200

/**
 * Notes à publier : une par note calculée dont l'animal vient d'une copie remise en ligne
 * ([remiseDeLAnimal]), avec la remise réellement notée ([tentativeDeLAnimal] : le serveur garde
 * une note d'une remise précédente signalée « périmée ») ; pour une même remise, la note de la
 * remise la plus récente l'emporte. Détail par critère du barème actif ([criteresBareme]) avec
 * les points obtenus. [libelle] nomme un critère (langue de l'interface).
 */
fun notesAPublier(
    grades: List<ExamGrade>,
    rule: ExamGradingRuleSet?,
    libelle: (CritereBareme) -> String
): List<NoteAEnvoyer> {
    val criteres = rule?.let { criteresBareme(it) }.orEmpty()
    val noteMax = rule?.autoScoreMax ?: NOTE_MAX_PAR_DEFAUT
    return grades.mapNotNull { g ->
        val remise = remiseDeLAnimal(g.animalId) ?: return@mapNotNull null
        val tentative = tentativeDeLAnimal(g.animalId) ?: return@mapNotNull null
        val detail = criteres.map { c ->
            val ok = critereValide(c, g.detail)
            DetailNotePubliee(libelle(c), if (ok) c.points else 0.0, c.points, ok)
        } + g.detail.questionResults.map { q ->
            DetailNotePubliee(q.text.take(LIBELLE_PUBLIE_MAX), q.points, q.maxPoints, q.points >= q.maxPoints)
        }
        NoteAEnvoyer(remise, tentative, score = g.finalScore, maxScore = noteMax, detail = detail)
    }.sortedByDescending { it.attempt }.distinctBy { it.submissionId }
}
