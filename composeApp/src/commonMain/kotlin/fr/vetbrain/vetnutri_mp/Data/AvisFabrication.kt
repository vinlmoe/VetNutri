package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Utils.arrondirA

/** Avis joint au résultat : [cle] désigne un texte `fabrication.avis.…`. */
data class AvisFabrication(val cle: String, val arguments: List<String> = emptyList(), val alerte: Boolean = true)

/** Ajoute un avis qui cite ces [noms], s'il y en a. */
internal fun MutableList<AvisFabrication>.signaler(cle: String, noms: List<String>, alerte: Boolean = true) {
    if (noms.isNotEmpty()) add(AvisFabrication(cle, listOf(noms.joinToString()), alerte))
}

/** Avis qui ne dépendent que du procédé (affichés avant tout calcul de formule). */
fun avisProcede(procede: ProcedeFabrication, profil: ProfilThermique): List<AvisFabrication> = buildList {
    fun mesure(cle: String, valeur: Double) = add(AvisFabrication(cle, listOf(formaterQuantite(valeur))))
    fun mesure(cle: String, etape: Int, valeur: Double) =
        add(AvisFabrication(cle, listOf((etape + 1).toString(), formaterQuantite(valeur))))

    val sterilise = procede.etapes.contient(TypeEtape.STERILISATION)
    val pasteurise = procede.etapes.contient(TypeEtape.PASTEURISATION)
    if (sterilise && profil.f0 < ProfilThermique.F0_MINIMAL) mesure("f0Insuffisant", profil.f0)
    if (pasteurise && profil.p70 < ProfilThermique.P70_REPERE) mesure("p70Insuffisant", profil.p70)
    procede.etapes.forEachIndexed { i, e ->
        if (e.type != TypeEtape.CONGELATION) return@forEachIndexed
        val sortie = profil.temperatureSortie(i)
        if (!e.gele) mesure("congelationTiede", i, MILIEU_CONGELATION_MAX)
        else if (sortie > cibleCongelation(e.consigne) + 0.5) mesure("congelationIncomplete", i, sortie)
    }
    // Sans stérilisation, des spores survivent : elles germent si le cœur reste tiède
    if (pasteurise && !sterilise) {
        val fin = profil.points.last().produit
        val tiede = profil.dureeRefroidissement(ProfilThermique.FROID_HAUT, ProfilThermique.FROID_BAS)
        if (tiede > ProfilThermique.FROID_DUREE_MAX) mesure("refroidissementLent", tiede)
        else if (fin > ProfilThermique.FROID_BAS) mesure("refroidissementIncomplet", fin)
    }
}

/** Avis sur la tenue du produit fini pendant son stockage ; [humide] : ses pertes sont celles d'un produit humide. */
internal fun avisConservation(
    c: ConservationProduit, activite: ActiviteEau?, humide: Boolean, teneurs: List<TeneurProduit>
): List<AvisFabrication> = buildList {
    if (activite != null && activite.moyenne > ActiviteEau.SEUIL_SUR) {
        val humiditeSure = formaterQuantite(ActiviteEau.humiditePour(ActiviteEau.SEUIL_SUR))
        add(AvisFabrication("activiteEau", listOf(arrondirA(activite.moyenne, 2).toString(), humiditeSure)))
    }
    if (!c.agit) return@buildList
    // Sauf pour la thiamine, les vitesses viennent de croquettes : un aliment humide a une autre chimie
    if (humide) add(AvisFabrication("conservationHumide"))
    val sansMesure = teneurs.map { it.nutriment to it.sansPerte }.filter { (nutriment, teneur) ->
        nutriment is NutrientVitam && teneur > 0.0 && VitesseConservation.pour(nutriment.label) == null
    }
    signaler("conservationSansMesure", sansMesure.map { nomTraduitNutriment(it.first) }, alerte = false)
}

/** Avis sur la formule ([parts] du [melange]) et sur ce que le calcul n'a pas pu prendre en compte. */
internal fun avisProduit(
    config: ConfigurationFabrication,
    melange: MelangeFabrique,
    parts: DoubleArray,
    profil: ProfilThermique,
    bilan: List<BilanMatiere>
): List<AvisFabrication> = buildList {
    val etapes = config.procede.etapes
    val sterilise = etapes.contient(TypeEtape.STERILISATION)
    addAll(avisProcede(config.procede, profil))
    val sansHumidite = config.matieres.filterIndexed { i, _ -> parts[i] > 0.0 && melange.humidites[i] == null }
    signaler("humiditeInconnue", sansHumidite.map { it.nom })
    bilan.filter { it.humiditeHorsPortee }.forEach { b ->
        val detente = etapes[b.etape].type == TypeEtape.EXTRUSION && b.eauRetiree > 0.0
        val cle = if (detente) "detenteTropSeche" else "humiditeHorsPortee"
        add(AvisFabrication(cle, listOf((b.etape + 1).toString(), formaterQuantite(b.humidite))))
    }
    signaler("seuilsContradictoires", nutrimentsContradictoires(melange.referentiels.flatMap { it.seuils }))
    val inconnus = melange.referentiels.flatMap { r ->
        r.seuils.filter { !it.ratio && r.teneurs[it.nutriment.label]?.renseignee == false }
    }
    signaler("sansDonnee", inconnus.map { nomTraduitNutriment(it.nutriment) }.distinct())
    texteBesoinsSansAnimal(config.references, config.variables)
        ?.let { add(AvisFabrication("besoinsNonCalcules", listOf(it))) }
    if (config.energie == ModeEnergie.EQUATION_COMPLET)
        signaler("equationAbsente", config.references.filter { it.sansEquationComplet }.map { it.nom })
    if (sterilise && config.references.any { it.espece == Espece.CHAT })
        add(AvisFabrication("taurineChat", alerte = false))
    val naturelles = vitaminesNaturelles(config, parts, profil)
    signaler("vitaminesNaturelles", naturelles.map { nomTraduitNutriment(it) })
    // Publications contradictoires : aucune perte mesurée dans un essai, plus de la moitié perdue dans un autre.
    // Elles portent sur un prémélange : l'avis précédent suffit pour les formes naturelles
    val stables = listOf(NutrientVitam.VITB9, NutrientVitam.VITB12).filter { it !in naturelles }.map { it.label }
    val pertesConnues = config.cinetiques.filter { it.active && (it.dReference != null || it.perteSaisie) }
        .map { it.nutriment }
    if (sterilise && !pertesConnues.containsAll(stables)) add(AvisFabrication("vitaminesB9B12Conserve", alerte = false))
}

/**
 * Nutriments qu'aucune formule ne peut apporter à tous les profils : la densité minimale de l'un dépasse
 * la densité maximale d'un autre.
 */
private fun nutrimentsContradictoires(seuils: List<SeuilFormule>): List<String> =
    seuils.filter { !it.ratio }.groupBy { it.nutriment.label to it.parMatiereSeche }.values.mapNotNull { groupe ->
        val minimum = groupe.filter { it.minimum }.maxOfOrNull { it.valeur } ?: return@mapNotNull null
        val maximum = groupe.filter { it.niveau == Reflevel.MAX }.minOfOrNull { it.valeur } ?: return@mapNotNull null
        if (minimum > maximum) nomTraduitNutriment(groupe.first().nutriment) else null
    }

/**
 * Vitamines dont la forme naturelle se perd plus vite que celle d'un prémélange, et température du cœur (°C) à partir
 * de laquelle le signaler : repères arrondis, d'après les essais des sources `…Naturelle` de [SourcesThermiques].
 */
private val FORMES_NATURELLES_FRAGILES = mapOf(
    NutrientVitam.VITE to 100.0,
    NutrientVitam.VITB6 to 100.0,
    NutrientVitam.VITB9 to 70.0,
    NutrientVitam.VITB12 to 100.0
)

/** Un prémélange se reconnaît à son type (complémentaire) ; un aliment complet en contient déjà un. */
private val TYPES_AVEC_PREMELANGE = setOf(FoodKind.COMPLET, FoodKind.COMPLEMENTAIRE)

/**
 * Vitamines apportées surtout (plus de la moitié) par des ingrédients naturels qui passent par la chaleur, alors
 * que la perte calculée est celle de la forme d'un prémélange. Une perte ou un D choisis par l'utilisateur
 * valent pour sa recette : plus rien à signaler. Une étape qui refroidit un produit encore chaud (enrobage) ne
 * compte pas.
 */
private fun vitaminesNaturelles(
    config: ConfigurationFabrication, parts: DoubleArray, profil: ProfilThermique
): List<NutrientVitam> = FORMES_NATURELLES_FRAGILES.filter { (vitamine, seuil) ->
    val proposee = CinetiqueNutriment.proposee(vitamine.label)
    val choisie = config.cinetiques.any {
        it.nutriment == vitamine.label && it.active && (it.perteSaisie || it.dReference != proposee?.dReference)
    }
    if (choisie) return@filter false
    val derniereChauffe = config.procede.etapes.indices.lastOrNull {
        config.procede.etapes[it].consigne >= seuil && profil.temperatureMax(it) >= seuil
    } ?: return@filter false
    val apports = config.matieres.mapIndexed { i, m -> parts[i] * (m.aliment.getNutrient(vitamine) ?: 0.0) }
    val naturels = config.matieres.indices.filter { i ->
        config.matieres[i].aliment.typeAliment !in TYPES_AVEC_PREMELANGE && derniereChauffe >= config.matieres[i].etape
    }
    naturels.sumOf { apports[it] } > apports.sum() / 2.0
}.keys.toList()
