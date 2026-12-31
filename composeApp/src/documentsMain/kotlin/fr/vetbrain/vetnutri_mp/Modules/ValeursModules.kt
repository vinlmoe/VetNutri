package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.valeurDeVariable
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrientRegistry
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.traduireRace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.ouNullSiVide
import fr.vetbrain.vetnutri_mp.View.nomVariable
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.todayIn

/**
 * Valeur d'une consultation, sous le nom ([cle]) qui l'appelle dans un document : « poids »,
 * « ration2.couverture », « PROTEINE.1000kcal ». [texte] null : non renseignée.
 */
internal data class ValeurModule(
    val cle: String, val description: String, val texte: String?, val valeur: Double? = null, val unite: String = ""
)

/** Nutriments proposés dans un document : ceux de l'application, puis les personnalisés de la base. */
internal fun tousLesNutriments(): List<Nutrient> {
    val connus = nutrimentsDeLApplication()
    val noms = connus.mapTo(HashSet()) { it.label }
    return connus + CustomNutrientRegistry.all().filter { it.label !in noms }.sortedBy { it.label }
}

/** Description d'une valeur : « poids_ideal » est traduit par la clé « documents.valeur.poidsIdeal ». */
private fun descriptionDe(cle: String): String = translate(
    "documents.valeur." + cle.split('_').reduce { debut, mot -> debut + mot.replaceFirstChar { it.uppercase() } }
)

private fun MutableList<ValeurModule>.texte(cle: String, t: String?) {
    add(ValeurModule(cle, descriptionDe(cle), t.ouNullSiVide()))
}

private fun MutableList<ValeurModule>.chiffre(
    cle: String, x: Double?, unite: String, decimales: Int, suffixe: String = ""
) {
    val connu = x?.takeIf { it.isFinite() }
    // Deux décimales au plus : « 4 kg » plutôt que « 4,00 kg »
    val ecrit = connu?.let { avecUnite(nombre(it, decimales, zeros = decimales != 2) + suffixe, unite) }
    add(ValeurModule(cle, descriptionDe(cle), ecrit, connu, unite))
}

/** Valeurs de la consultation, de sa première ration, puis de chaque ration sous « rationN. ». */
internal fun DossierConsultation.valeurs(): List<ValeurModule> = buildList {
    val troupeau = animal.typesTroupeau != null
    val espece = animal.getEspece().takeUnless { troupeau }
    texte("animal", animal.nom)
    texte("dossier", animal.id)
    texte("espece", espece?.translateEnum())
    texte("race", animal.race.takeIf { it.isNotBlank() }?.let { traduireRace(it, espece) })
    texte("sexe", animal.sexe()?.takeUnless { troupeau }?.translateEnum())
    texte("naissance", animal.birthdate?.let { dateLongue(it) })
    texte("age", age(animal.birthdate, consultation.date))
    texte("proprietaire", animal.ownerName)
    texte("resume", animal.summary)
    texte("date", consultation.date?.let { dateLongue(it) })
    texte("date_courte", consultation.date?.let { dateCourte(it) })
    texte("objet", consultation.objectConsult)
    texte("observation", consultation.observation)
    texte("compte_rendu", consultation.cRendu)
    texte("anamnese", consultation.prescriptionAnamnese)
    texte("examen_clinique", consultation.prescriptionExamenClinique)
    texte("facteur_cle", consultation.prescriptionFacteurNutritionnelClef)
    texte("ordonnance", texteOrdonnance())
    texte("conseils", texteConseils())
    texte("notes", consultation.prescriptionAdditionalText)
    chiffre("poids", consultation.weight.nonNul(), "kg", 2)
    chiffre("poids_ideal", consultation.idealWeight.nonNul(), "kg", 2)
    chiffre("nec", consultation.BCS?.toDouble().nonNul(), "", 0, "/9")
    chiffre("mcs", consultation.MCS?.toDouble().nonNul(), "", 0)
    chiffre("masse_grasse", consultation.bodyFat.nonNul(), "%", 1)
    texte("variables", consultation.suppVarp.mapNotNull { v ->
        val variable = v.variable ?: return@mapNotNull null
        v.varue?.let {
            "${nomVariable(variable)} = ${valeurDeVariable(variable, it) { n -> nombre(n, 4, zeros = false) }}"
        }
    }.sortedBy { Recherche.normaliser(it) }.joinToString(" ; "))
    texte("referentiel", referentiel)
    texte("referentiels_maladie", referentielsMaladie.joinToString(" ; "))
    texte("mots_cles", motsCles.joinToString(" ; "))
    chiffre("nombre_rations", rations.size.toDouble(), "", 0)
    texte("aujourdhui", dateLongue(Clock.System.todayIn(TimeZone.currentSystemDefault())))
    if (rations.isNotEmpty()) addAll(valeursRation(0))
    rations.indices.forEach { i ->
        valeursRation(i).mapTo(this) {
            it.copy(
                cle = "ration${i + 1}.${it.cle}",
                description = translate("documents.valeur.deLaRation", it.description, (i + 1).toString())
            )
        }
    }
}

private fun Double?.nonNul(): Double? = this?.takeIf { it != 0.0 }

/** Toutes les valeurs, même absentes de cette ration : un modèle de document sert à plusieurs animaux. */
private fun DossierConsultation.valeursRation(i: Int): List<ValeurModule> = buildList {
    val a = analyses.getOrNull(i)
    val b = a?.bilan
    texte("ration", rations[i].name)
    chiffre("quantite", rations[i].alimentMutableList.sumOf { it.quantite }, "g", 0)
    chiffre("poids_calcul", b?.poids, "kg", 2)
    chiffre("poids_metabolique", b?.poidsMetabolique, "", 1)
    chiffre("besoin_entretien", b?.besoinEntretien, "kcal", 0)
    chiffre("coefficient", b?.coefficient, "", 2)
    chiffre("besoin_apres_k", b?.besoinApresK, "kcal", 0)
    chiffre("energie_additionnelle", b?.energieAdditionnelle, "kcal", 0)
    chiffre("besoin", b?.besoin, "kcal", 0)
    chiffre("energie", b?.apport, "kcal", 0)
    chiffre("couverture", b?.couverture, "%", 0)
    chiffre("densite", b?.densite, "kcal/kg", 0)
    val nutriments = tousLesNutriments().filter { it != NutrientMain.ENERGIE }
    val lignes = a?.lignes.orEmpty().associateBy { it.etiquette }
    val pourMille = a?.exprimer(Expression.ENTRETIEN).orEmpty().associateBy { it.etiquette }
    fun apport(cle: String, description: String, l: LigneAnalyse?): ValeurModule = when {
        l == null || l.sansDonnee ->
            ValeurModule(cle, description, translate("documents.statut.nonRenseigne"), null, l?.unite.orEmpty())
        !l.valeur.isFinite() -> ValeurModule(cle, description, null, null, l.unite)
        else -> ValeurModule(cle, description, avecUnite(l.apportEcrit(), l.unite), l.valeur, l.unite)
    }
    nutriments.mapTo(this) { apport(it.label, nomTraduitNutriment(it), lignes[it.label]) }
    nutriments.mapTo(this) {
        val description = translate("documents.valeur.pour1000kcal", nomTraduitNutriment(it))
        apport("${it.label}.1000kcal", description, pourMille[it.label])
    }
    nutriments.mapTo(this) {
        ValeurModule(
            "${it.label}.statut", translate("documents.valeur.statut", nomTraduitNutriment(it)),
            lignes[it.label]?.statutEcrit() ?: translate("documents.statut.nonRenseigne")
        )
    }
}

/** Valeur nommée, sans tenir compte de la casse ; null si ce nom n'existe pas. */
internal fun List<ValeurModule>.nommee(cle: String): ValeurModule? =
    firstOrNull { it.cle == cle } ?: firstOrNull { it.cle.equals(cle, ignoreCase = true) }

/** « Vouliez-vous dire : poids, poids_ideal ? », ou rien. */
internal fun suggestion(cle: String, cles: List<String>): String {
    val seuil = maxOf(2, cle.length / 4)
    val proches = cles.map { it to distance(cle.lowercase(), it.lowercase()) }
        .filter { it.second <= seuil }.sortedBy { it.second }.take(3).map { it.first }
    return if (proches.isEmpty()) "" else " " + translate("documents.erreur.suggestion", proches.joinToString(", "))
}

/** Nombre de lettres à changer, ajouter ou retirer pour passer d'un mot à l'autre. */
private fun distance(a: String, b: String): Int {
    var ligne = IntArray(b.length + 1) { it }
    for (i in 1..a.length) {
        val suivante = IntArray(b.length + 1)
        suivante[0] = i
        for (j in 1..b.length) {
            suivante[j] = minOf(ligne[j] + 1, suivante[j - 1] + 1, ligne[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
        }
        ligne = suivante
    }
    return ligne[b.length]
}
