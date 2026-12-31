package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.MatiereSaisie
import fr.vetbrain.vetnutri_mp.Data.ModeFormule
import fr.vetbrain.vetnutri_mp.Data.ParametresFabrication
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.grilleExploration
import fr.vetbrain.vetnutri_mp.Data.texteVariablesManquantes
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum

/** Ce qui empêche le calcul de [p], rangé par étape où le compléter ; [references] : référentiels de la base. */
internal fun problemesParEtape(
    p: ParametresFabrication, references: List<ReferenceEv>
): Map<EtapeAtelier, List<String>> = linkedMapOf(
    EtapeAtelier.ANIMAUX to problemesAnimaux(p, references),
    EtapeAtelier.MATIERES to problemesMatieres(p),
    EtapeAtelier.PROCEDE to problemesProcede(p),
    EtapeAtelier.RESULTAT to buildList { if (!p.contaminationDepart.isFinite()) erreur("contaminationInvalide") }
)

private fun MutableList<String>.erreur(cle: String, vararg arguments: String) {
    add(translate("fabrication.erreur.$cle", *arguments))
}

private fun problemesAnimaux(p: ParametresFabrication, references: List<ReferenceEv>): List<String> = buildList {
    if (p.animaux.referenceIds.isEmpty())
        add(translate("multiration.probleme.referentiel", p.animaux.espece.translateEnum().lowercase()))
    val (poids, k) = grilleExploration(p.animaux)
    if (poids == null) add(translate("multiration.probleme.poids"))
    if (k == null) add(translate("multiration.probleme.k"))
    p.animaux.texteVariablesManquantes(references)?.let { add(it) }
}

private fun problemesMatieres(p: ParametresFabrication): List<String> = buildList {
    fun matieres(cle: String, citees: List<MatiereSaisie>) {
        if (citees.isNotEmpty()) erreur(cle, citees.joinToString { it.nom })
    }
    if (p.matieres.isEmpty()) erreur("sansMatiere")
    val invalides = p.matieres.filter { !it.valable }
    matieres("bornesInvalides", invalides)
    if (!p.tailleLot.isFinite() || p.tailleLot <= 0.0) erreur("lotInvalide")
    if (!p.margeSecurite.isFinite() || p.margeSecurite < 0.0) erreur("margeInvalide")
    if (p.matieres.isEmpty() || invalides.isNotEmpty()) return@buildList
    when (p.mode) {
        ModeFormule.MOINDRE_COUT -> matieres("prixManquant", p.matieres.filter { it.prix == null })
        ModeFormule.RECETTE_FIXE -> if (p.matieres.sumOf { it.cible ?: 0.0 } <= 0.0) erreur("recetteVide")
        ModeFormule.PROCHE_RECETTE -> Unit
    }
}

private fun problemesProcede(p: ParametresFabrication): List<String> = buildList {
    if (p.procede.etapes.isEmpty()) erreur("sansEtape")
    else if (!p.procede.calculable) erreur("etapeInvalide")
    val cinetiques = p.cinetiques.filter { it.active && !it.valable }
    if (cinetiques.isNotEmpty()) erreur("cinetiqueInvalide", cinetiques.joinToString { nomNutriment(it.nutriment) })
    if (!p.conservation.valable) erreur("conservationInvalide")
}
