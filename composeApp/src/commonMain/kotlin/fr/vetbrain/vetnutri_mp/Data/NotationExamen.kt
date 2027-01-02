package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Examens.ReponsesRendues
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import kotlin.math.pow
import kotlin.math.sqrt
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

private const val ORIGINE = "NotationExamen"

/** Note maximale d'un examen sans barème. */
const val NOTE_MAX_PAR_DEFAUT = 20.0

/** Début de l'identifiant d'une copie sans numéro d'étudiant ([identifiantsCopies]). */
internal const val PREFIXE_COPIE_SANS_NUMERO = "animal:"

private const val CLASSES_DE_NOTES = 10

/** Type de critère du barème, pour regrouper les taux de réussite. */
enum class TypeCritereNotation { INGREDIENTS, QUANTITE, DENSITE, NUTRIMENT, REFERENCE, CONSEILS, PERSONNALISE }

/**
 * Un critère évaluable du barème : actif, configuré (une condition au moins) et ses points. [cle] : type et,
 * pour un nutriment, son rang dans le barème ; pour un critère personnalisé, son identifiant.
 */
data class CritereBareme(val cle: String, val type: TypeCritereNotation, val libelle: String, val points: Double)

private fun MinMaxPointsRule.configure() = enabled && (min != null || max != null)

private fun auMoinsUnMot(vararg listes: List<String>) = listes.any { mots -> mots.any { it.isNotBlank() } }

private fun FlexibleCriterionRule.configure() =
    enabled && if (metric.textuelle) auMoinsUnMot(includes, excludes) else min != null || max != null

/**
 * Critères qui peuvent rapporter des points : un critère désactivé ou sans condition (ni bornes, ni
 * mots) ne rapporte jamais rien, comme dans le calcul des notes.
 */
fun criteresBareme(rule: ExamGradingRuleSet): List<CritereBareme> = buildList {
    fun ajouter(cle: String, type: TypeCritereNotation, points: Number, libelle: String = "") =
        add(CritereBareme(cle, type, libelle, points.toDouble()))

    val ingredients = rule.ingredientRule
    if (ingredients.enabled && auMoinsUnMot(ingredients.required, ingredients.forbidden))
        ajouter("ingredients", TypeCritereNotation.INGREDIENTS, ingredients.points)
    if (rule.rationQuantityRule.configure())
        ajouter("quantite", TypeCritereNotation.QUANTITE, rule.rationQuantityRule.points)
    if (rule.energyDensityRule.configure())
        ajouter("densite", TypeCritereNotation.DENSITE, rule.energyDensityRule.points)
    rule.nutrientRules.forEachIndexed { i, n ->
        if (n.enabled && n.nutrientLabel.isNotBlank() && (n.min != null || n.max != null))
            ajouter("nutriment:$i", TypeCritereNotation.NUTRIMENT, n.points, n.nutrientLabel)
    }
    val reference = rule.referenceRule
    if (reference.enabled && auMoinsUnMot(reference.allowedReferenceIds))
        ajouter("reference", TypeCritereNotation.REFERENCE, reference.points)
    val conseils = rule.adviceRule
    if (conseils.enabled && auMoinsUnMot(conseils.requiredWords, conseils.forbiddenWords))
        ajouter("conseils", TypeCritereNotation.CONSEILS, conseils.points)
    rule.customCriteria.forEachIndexed { i, c ->
        val id = c.id.ifBlank { "$i" }
        if (c.configure()) ajouter("perso:$id", TypeCritereNotation.PERSONNALISE, c.points, c.label)
    }
}

/** Total des points que le barème peut attribuer. */
fun pointsBareme(rule: ExamGradingRuleSet): Double = criteresBareme(rule).sumOf { it.points }

/**
 * Note automatique à partir des points obtenus : ramenée à la note maximale si le barème est
 * proportionnel, sinon plafonnée à cette note. Arrondie au centième. [pointsDesQuestions] s'ajoutent au total du barème.
 */
fun noteAutomatique(pointsObtenus: Double, rule: ExamGradingRuleSet, pointsDesQuestions: Double = 0.0): Double {
    val max = rule.autoScoreMax.coerceAtLeast(0.0)
    val total = pointsBareme(rule) + pointsDesQuestions
    val brute = if (rule.notationProportionnelle && total > 0.0) pointsObtenus * max / total else pointsObtenus
    return arrondirA(brute.coerceIn(0.0, max), 2)
}

/** Réussite d'un critère sur l'ensemble des copies notées. */
data class ReussiteCritere(val critere: CritereBareme, val valides: Int, val copies: Int) {
    val taux: Double get() = if (copies == 0) 0.0 else valides.toDouble() / copies
}

/** Une classe de l'histogramme des notes : [de, a[ (la dernière inclut la note maximale). */
data class ClasseNotes(val de: Double, val a: Double, val copies: Int)

/** Distribution des notes finales d'un examen et réussite de chaque critère de son barème. */
data class StatistiquesNotes(
    val copies: Int,
    val moyenne: Double,
    /** Écart-type de population. */
    val ecartType: Double,
    val mediane: Double,
    val min: Double,
    val max: Double,
    /** Copies dont la note finale atteint la moitié de la note maximale. */
    val auDessusMoyenne: Int,
    val histogramme: List<ClasseNotes>,
    val reussites: List<ReussiteCritere>
)

/** Résultat de la règle de nutriment [critere] : celui de son rang, sinon du même nutriment (barème changé depuis). */
internal fun resultatNutriment(critere: CritereBareme, detail: ExamGradeDetail): NutrientResult? {
    val rang = critere.cle.substringAfter(':').toIntOrNull()
    return rang?.let { detail.nutrientResults.getOrNull(it) }?.takeIf { it.nutrientLabel == critere.libelle }
        ?: detail.nutrientResults.firstOrNull { it.nutrientLabel == critere.libelle }
}

/** Résultat du critère personnalisé [critere] : même identifiant, sinon même libellé (critère sans identifiant). */
internal fun resultatPersonnalise(critere: CritereBareme, detail: ExamGradeDetail): FlexibleCriterionResult? {
    val id = critere.cle.substringAfter(':')
    return detail.customCriteriaResults.firstOrNull { it.id == id }
        ?: detail.customCriteriaResults.firstOrNull { it.label == critere.libelle }
}

/** Le critère [critere] est-il validé par la copie ? */
fun critereValide(critere: CritereBareme, detail: ExamGradeDetail): Boolean = when (critere.type) {
    TypeCritereNotation.INGREDIENTS -> detail.ingredientOk
    TypeCritereNotation.QUANTITE -> detail.rationOk
    TypeCritereNotation.DENSITE -> detail.energyOk
    TypeCritereNotation.REFERENCE -> detail.referenceOk
    TypeCritereNotation.CONSEILS -> detail.adviceOk
    TypeCritereNotation.NUTRIMENT -> resultatNutriment(critere, detail)?.ok == true
    TypeCritereNotation.PERSONNALISE -> resultatPersonnalise(critere, detail)?.ok == true
}

/** Moyenne, écart-type de population et médiane de [valeurs] (au moins une). */
internal class TendanceCentrale(valeurs: List<Double>) {
    val triees = valeurs.sorted()
    val moyenne = valeurs.average()
    val ecartType = sqrt(valeurs.map { (it - moyenne).pow(2) }.average())
    val mediane = (triees[(triees.size - 1) / 2] + triees[triees.size / 2]) / 2.0
}

/**
 * Statistiques des notes finales et taux de réussite de chaque critère du barème : un critère
 * que presque toutes les copies valident (ou aucune) mérite d'être revu.
 */
fun statistiquesNotes(
    grades: List<ExamGrade>,
    rule: ExamGradingRuleSet?,
    noteMax: Double = rule?.autoScoreMax ?: NOTE_MAX_PAR_DEFAUT
): StatistiquesNotes? {
    if (grades.isEmpty()) return null
    val notes = grades.map { it.finalScore }.sorted()
    val tendance = TendanceCentrale(notes)
    // Classes de 2 points sur 20, proportionnelles pour un autre maximum
    val largeur = noteMax.coerceAtLeast(notes.last()).coerceAtLeast(1.0) / CLASSES_DE_NOTES
    val histogramme = List(CLASSES_DE_NOTES) { i ->
        val de = i * largeur
        val a = de + largeur
        ClasseNotes(de, a, notes.count { it >= de && (it < a || (i == CLASSES_DE_NOTES - 1 && it <= a)) })
    }
    val reussites = rule?.let { criteresBareme(it) }.orEmpty().map { c ->
        ReussiteCritere(c, grades.count { critereValide(c, it.detail) }, grades.size)
    }
    return StatistiquesNotes(
        copies = notes.size,
        moyenne = tendance.moyenne,
        ecartType = tendance.ecartType,
        mediane = tendance.mediane,
        min = notes.first(),
        max = notes.last(),
        auDessusMoyenne = notes.count { it >= noteMax / 2.0 },
        histogramme = histogramme,
        reussites = reussites
    )
}

/**
 * Identifiant de copie unique par animal. Le numéro d'étudiant sert de clé d'enregistrement des
 * notes : vide, il est remplacé par l'identifiant de l'animal ; partagé par plusieurs animaux, il
 * est complété par cet identifiant (sinon une copie écraserait l'autre).
 */
fun identifiantsCopies(copies: List<Pair<String, String?>>): Map<String, String> {
    val numeros = copies.map { (animalId, etudiant) -> animalId to etudiant?.trim().orEmpty() }
    val copiesParNumero = numeros.groupingBy { it.second }.eachCount()
    return numeros.associate { (animalId, numero) ->
        animalId to when {
            numero.isEmpty() -> PREFIXE_COPIE_SANS_NUMERO + animalId
            copiesParNumero.getValue(numero) > 1 -> "$numero ($animalId)"
            else -> numero
        }
    }
}

/** Un couple examen / exercice présent dans les consultations, avec son nombre de copies. */
data class ExamenDisponible(val examId: String, val exerciseId: String, val copies: Int)

/** Examens et exercices trouvés dans les consultations : (examen, exercice, animal) ; copies = animaux distincts. */
fun examensDisponibles(items: List<Triple<String?, String?, String>>): List<ExamenDisponible> =
    items.map { (examen, exercice, animalId) -> (examen.orEmpty().trim() to exercice.orEmpty().trim()) to animalId }
        .filter { (cle, _) -> cle.first.isNotEmpty() && cle.second.isNotEmpty() }
        .groupBy({ it.first }, { it.second })
        .map { (cle, animaux) -> ExamenDisponible(cle.first, cle.second, animaux.distinct().size) }
        .sortedWith(compareBy({ it.examId }, { it.exerciseId }))

/** Identifiant de format du fichier de notation (refus de tout autre JSON à la reprise). */
const val FORMAT_DOSSIER_NOTATION = "vetnutri-notation-examen"

/**
 * Sauvegarde complète d'une notation, pour la reprendre plus tard ou sur un autre poste : barème
 * (et ses versions enregistrées), notes (manuelles comprises), dernier import de copies et
 * copies elles-mêmes (export API des animaux, consultations, aliments et référentiels liés).
 */
@Serializable
data class DossierNotation(
    val format: String = FORMAT_DOSSIER_NOTATION,
    val version: Int = 1,
    val enregistreLeEpochMs: Long = 0,
    val examId: String,
    val exerciseId: String,
    val bareme: ExamGradingRuleSet? = null,
    val baremesPrecedents: List<RuleSnapshotEntry> = emptyList(),
    val notes: List<ExamGrade> = emptyList(),
    val sessionImport: ExamCopyImportSession? = null,
    /** Export API des copies (ApiEnvelope en JSON), null si les copies ne sont pas incluses. */
    val copiesJson: String? = null,
    /** Questions et réponses, par animal importé. */
    val reponses: Map<String, ReponsesRendues> = emptyMap()
)

/** JSON des fichiers de notation : dossier, sessions d'import et versions du barème. */
internal val jsonNotation = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
}

/** Texte du fichier de notation de [dossier]. */
fun encoderDossierNotation(dossier: DossierNotation): String =
    jsonNotation.encodeToString(DossierNotation.serializer(), dossier)

/** Lit un fichier de notation ; null si ce n'est pas un fichier de notation VetNutri. */
fun decoderDossierNotation(texte: String): DossierNotation? =
    try {
        jsonNotation.decodeFromString(DossierNotation.serializer(), texte).takeIf {
            it.format == FORMAT_DOSSIER_NOTATION && it.examId.isNotBlank() && it.exerciseId.isNotBlank()
        }
    } catch (e: IllegalArgumentException) {
        AppLog.d(ORIGINE, "Fichier de notation illisible : ${e.message}")
        null
    }

/** Un fichier choisi par l'utilisateur : nom (sans chemin) et contenu texte. */
data class FichierJson(val nom: String, val contenu: String)

/**
 * Copie d'un lot de fichiers JSON prête à importer : JSON à passer à l'import, animaux trouvés,
 * animaux rattachés à l'examen, animaux appartenant à un autre examen, ou erreur de lecture.
 */
data class CopiePreparee(
    val fichier: String,
    val json: String? = null,
    val animaux: Int = 0,
    val rattaches: Int = 0,
    val autreExamen: Int = 0,
    val erreur: String? = null
)

/** Contenu d'un enregistrement jsonbin ({"record": …}) ou le JSON tel quel. */
fun extraireEnregistrementJsonBin(texte: String): String {
    val brut = texte.trim().removePrefix("\uFEFF")
    val racine = try {
        Json.parseToJsonElement(brut) as? JsonObject
    } catch (e: SerializationException) {
        AppLog.d(ORIGINE, "JSON illisible : ${e.message}")
        null
    }
    return when (val record = racine?.get("record")) {
        null -> brut
        is JsonPrimitive -> record.content
        else -> Json.encodeToString(JsonElement.serializer(), record)
    }
}

/**
 * Prépare une copie JSON (export VetNutri, éventuellement enveloppé par jsonbin) pour l'examen
 * [examId] / [exerciseId]. Avec [rattacher], un animal sans identifiant d'examen ou d'exercice
 * reçoit ceux de l'examen et, sans numéro d'étudiant, le nom du fichier (sans extension). Un
 * animal déjà rattaché à un autre examen n'est pas modifié : il est compté dans autreExamen.
 */
fun preparerCopieJson(fichier: FichierJson, examId: String, exerciseId: String, rattacher: Boolean): CopiePreparee {
    val envelope = lireEnveloppe(extraireEnregistrementJsonBin(fichier.contenu), ORIGINE)
        ?: return CopiePreparee(fichier.nom, erreur = translate("copie.illisible"))
    if (envelope.animals.isEmpty()) return CopiePreparee(fichier.nom, erreur = translate("copie.aucunAnimal"))
    val numeroParDefaut = fichier.nom.substringAfterLast('/').substringAfterLast('\\').substringBeforeLast('.').trim()
    var rattaches = 0
    var autreExamen = 0
    val animaux = envelope.animals.map { a ->
        val examen = a.examStudentNumber?.trim().orEmpty()
        val exercice = a.examExerciseId?.trim().orEmpty()
        when {
            examen.equals(examId.trim(), true) && exercice.equals(exerciseId.trim(), true) -> a
            rattacher && (examen.isEmpty() || exercice.isEmpty()) -> {
                rattaches++
                a.copy(
                    exam = true,
                    examStudentNumber = examen.ifEmpty { examId.trim() },
                    examExerciseId = exercice.ifEmpty { exerciseId.trim() },
                    examStudentId = a.examStudentId?.takeIf { it.isNotBlank() } ?: numeroParDefaut.ifEmpty { null }
                )
            }
            else -> {
                autreExamen++
                a
            }
        }
    }
    return CopiePreparee(
        fichier = fichier.nom,
        json = jsonEchange.encodeToString(ApiEnvelope.serializer(), envelope.copy(animals = animaux)),
        animaux = animaux.size,
        rattaches = rattaches,
        autreExamen = autreExamen
    )
}
