package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientEnergy
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain

// Fabrication d'un aliment complet à partir de matières premières : formule (programme linéaire),
// pertes de nutriments dues au procédé, bilan de matière, composition du produit fini et
// conformité pour chaque animal de la grille.

/** Erreur montrée à l'utilisateur : [cle] désigne un texte `fabrication.erreur.…`. */
class FabricationException(val cle: String, val arguments: List<String> = emptyList()) :
    Exception(cle + arguments.joinToString(prefix = " (", postfix = ")"))

/** D'où vient l'énergie du produit fini. */
enum class ModeEnergie {
    /** Équation des aliments complets du référentiel (DEcom), appliquée à la composition finie. */
    EQUATION_COMPLET,
    /** Somme des énergies des matières premières. */
    SOMME_MATIERES
}

/** Tout ce que l'utilisateur choisit avant le calcul : animaux, matières, procédé, stockage. */
data class ConfigurationFabrication(
    val references: List<ReferenceEv>,
    val poids: List<Double>,
    val coefficientsK: List<Double>,
    val matieres: List<MatierePremiere>,
    val procede: ProcedeFabrication,
    val cinetiques: List<CinetiqueNutriment> = CinetiqueNutriment.PAR_DEFAUT,
    val mode: ModeFormule = ModeFormule.PROCHE_RECETTE,
    val energie: ModeEnergie = ModeEnergie.EQUATION_COMPLET,
    /** Marge ajoutée aux minimums (%). */
    val margeSecurite: Double = 0.0,
    /** Masse de produit fini à fabriquer (kg). */
    val tailleLot: Double = 100.0,
    val besoinsIgnores: Set<String> = emptySet(),
    val ignorerOptimax: Boolean = true,
    /** Stockage au bout duquel les minimums doivent encore être couverts. */
    val conservation: ConservationProduit = ConservationProduit(),
    /** Salmonelles supposées dans les matières premières (log10 UFC/g). */
    val contaminationDepart: Double = AnalyseBacteries.CONTAMINATION_PROPOSEE,
    /** Ce que les équations des référentiels demandent en plus du poids. */
    val variables: List<SupplementalvariableP> = emptyList()
)

/** Part (%) d'un mélange qui ne tient qu'aux arrondis. */
private const val PART_NEGLIGEABLE = 1e-6

/** Une matière de la formule. */
data class LigneRecette(
    val matiere: MatierePremiere,
    /** Part du mélange de départ, avant eau et séchage (%). */
    val part: Double,
    /** Masse à peser pour le lot (kg). */
    val masse: Double,
    /** Coût pour le lot ; null si le prix manque. */
    val cout: Double?
)

/** Teneur du produit fini, pour 100 g. */
data class TeneurProduit(
    val nutriment: Nutrient,
    /** Unité du nutriment pour 100 g de produit fini (acides aminés : g, pas % des protéines). */
    val valeur: Double,
    /** Ce que le produit contiendrait sans perte de fabrication. */
    val sansPerte: Double,
    /** Part (%) du mélange dont la teneur n'est pas renseignée : elle compte pour zéro. */
    val partInconnue: Double,
    /** Perte à chaque étape, en % de la quantité apportée par les matières premières. */
    val pertesParEtape: List<Double>,
    /** Fraction de [valeur] encore là à la fin du stockage. */
    val retentionConservation: Double = 1.0
) {
    /** Teneur pour 100 g à la fin du stockage. */
    val enFinDeConservation: Double
        get() = valeur * retentionConservation

    val partielle: Boolean
        get() = partInconnue > PART_NEGLIGEABLE

    /** Fraction conservée (1 : aucune perte). */
    val retention: Double
        get() = if (sansPerte > 0.0) valeur / sansPerte else 1.0
}

/**
 * Un seuil et la valeur du produit fini, dans la même unité (pour 1000 kcal, par kg de matière sèche, ou rapport).
 */
data class SeuilEvalue(
    val seuil: SeuilFormule,
    val valeur: Double,
    val respecte: Boolean,
    /** Une teneur dont dépend [valeur] manque à une matière. */
    val partiel: Boolean
) {
    /** Apport en % du seuil. */
    val pourcentage: Double
        get() = if (seuil.valeur > 0.0) 100.0 * valeur / seuil.valeur else Double.NaN
}

/** Le produit fini donné seul à un animal de la grille. */
data class ConformiteProfil(
    val reference: ReferenceEv,
    val poids: Double,
    val k: Double,
    /** Quantité par jour qui couvre l'énergie (g). */
    val quantite: Double,
    /** Seuils manqués (« Calcium MIN »). */
    val manques: List<String>,
    /** Seuils manqués alors qu'une teneur n'est pas renseignée. */
    val nonRenseignes: List<String>
)

/** Formule d'un lot, produit fini et conformité pour chaque animal de la grille. */
data class ResultatFabrication(
    val configuration: ConfigurationFabrication,
    val profil: ProfilThermique,
    val recette: List<LigneRecette>,
    val bilan: List<BilanMatiere>,
    /**
     * Chaleur utile de chaque étape pour le lot ; vide si la composition du produit est incomplète, null à
     * une étape qui gèle.
     */
    val chaleur: List<ChaleurEtape?>,
    /** Masse de matières premières pour le lot (kg). */
    val masseMatieres: Double,
    val teneurs: List<TeneurProduit>,
    /** Humidité du produit fini (%). */
    val humidite: Double,
    /** Énergie du produit fini (kcal pour 100 g), avec le premier référentiel. */
    val energie: Double,
    /** Coût du kilogramme de produit fini ; null si un prix manque. */
    val coutKg: Double?,
    val seuils: List<SeuilEvalue>,
    val conformites: List<ConformiteProfil>,
    val avis: List<AvisFabrication>,
    /** Produit fini : aliment complet, teneurs pour 100 g, à la sortie de l'usine. */
    val produit: AlimentEv,
    /** Estimée de l'humidité ; null pour un produit humide. */
    val activiteEau: ActiviteEau?,
    val bacteries: AnalyseBacteries
) {
    val seuilsManques: List<SeuilEvalue>
        get() = seuils.filter { !it.respecte }

    /** Une grandeur du lot (kWh, kg) ramenée à une tonne de produit fini. */
    fun parTonne(duLot: Double): Double = duLot / configuration.tailleLot * 1000.0
}

/** Produit fini vu par un référentiel : ses valeurs pour 100 g par l'analyse de ration de l'application. */
private class ProduitAnalyse(
    val referentiel: ReferentielCalcule,
    val aliment: AlimentEv,
    /** En kcal pour 100 g. */
    val energie: Double,
    val frais: Map<String, ValeurNutritionnelle>,
    /** À la fin du stockage. */
    val stocke: Map<String, ValeurNutritionnelle>
)

/** Calcule un aliment complet ; [equations] : bibliothèque où sont les équations que citent les référentiels. */
class FabricantAliment(private val equations: EquationSource) {

    /**
     * Calcule la formule, le bilan de matière et le produit fini. Lance [FabricationException] si
     * la configuration ne permet pas le calcul.
     */
    suspend fun fabriquer(configuration: ConfigurationFabrication): ResultatFabrication {
        verifier(configuration)
        val procede = configuration.procede
        val matieres = configuration.matieres.map { it.copy(etape = it.etape.coerceIn(0, procede.etapes.lastIndex)) }
        val config = configuration.copy(matieres = matieres)
        val profil = simulerProcede(procede)
        val melange = melange(config, profil)
        val recherche = RechercheFormule(config, melange)
        val parts = recherche.parts()

        val essai = melange.Essai(parts)
        // Pour le lot : ce qui entre (kg) quand il en sort la masse voulue
        val masseEntree = config.tailleLot / essai.masse * 100.0
        val bilan = melange.bilan(parts, masseEntree)
        val humidite = bilan.last().humidite
        val recette = matieres.mapIndexed { i, m ->
            LigneRecette(m, parts[i] * 100.0, parts[i] * masseEntree, m.prixKg?.let { it * parts[i] * masseEntree })
        }
        val prixComplet = recette.all { it.part <= 0.0 || it.cout != null }
        val produits = melange.referentiels.map { analyser(it, essai, config) }
        val produit = produits.first()
        val teneurs = essai.teneurs()
        val activite = ActiviteEau.depuisHumidite(humidite)
        val avis = buildList {
            if (!recherche.stable) add(AvisFabrication("convergence"))
            addAll(avisProduit(config, melange, parts, profil, bilan))
            signaler("seuilsHorsPortee", recherche.horsPortee.map { nomTraduitNutriment(it) })
            addAll(avisConservation(config.conservation, activite, melange.humide, teneurs))
        }
        return ResultatFabrication(
            configuration = config,
            profil = profil,
            recette = recette,
            bilan = bilan,
            chaleur = compositionThermique(produit.aliment)
                ?.let { bilanChaleur(profil, bilan, it, procede.temperatureInitiale) }.orEmpty(),
            masseMatieres = recette.sumOf { it.masse },
            teneurs = teneurs,
            humidite = humidite,
            energie = produit.energie,
            coutKg = if (prixComplet) recette.sumOf { it.cout ?: 0.0 } / config.tailleLot else null,
            seuils = produits.flatMap { seuilsEvalues(it, essai, 100.0 - humidite) },
            conformites = produits.flatMap { conformites(it, essai, 100.0 - humidite, config) },
            avis = avis.distinct(),
            produit = produit.aliment.copy(
                energieParEspece = mapOf(produit.referentiel.reference.espece.name to produit.energie)
            ),
            activiteEau = activite,
            bacteries = AnalyseBacteries.analyser(
                profil, AnalyseBacteries.humidites(procede.etapes, bilan),
                matieres.indices.filter { parts[it] > 0.0 }.map { matieres[it].nom to matieres[it].etape },
                config.contaminationDepart
            )
        )
    }

    /** Teneurs et énergies des matières premières selon chaque référentiel, et ce que le procédé en garde. */
    private suspend fun melange(config: ConfigurationFabrication, profil: ProfilThermique): MelangeFabrique {
        val matieres = config.matieres
        val pertes = PertesProcede(config.cinetiques, profil)
        val seuils = config.references.map {
            seuilsPourMilleKcal(
                it, config.poids, config.coefficientsK, config.besoinsIgnores, config.ignorerOptimax, config.variables
            )
        }
        val nutriments = nutrimentsSuivis(config)
        val retentions = nutriments.map { pertes.parMatiere(it, matieres) }
        val referentiels = config.references.mapIndexed { r, reference ->
            val energies = DoubleArray(matieres.size) {
                AlimentRation(aliment = matieres[it].aliment, quantite = 100.0).getEnergie(reference, equations)
            }
            if (energies.none { it > 0.0 }) throw FabricationException("energieAbsente", listOf(reference.nom))
            val teneurs = nutriments.mapIndexed { i, nutriment ->
                val valeurs = DoubleArray(matieres.size) { teneur(matieres[it].aliment, nutriment, reference) }
                nutriment.label to TeneursMatieres(valeurs, retentions[i])
            }
            ReferentielCalcule(reference, nutrimentsAvecSeuil(reference), seuils[r], teneurs.toMap(), energies)
        }
        return MelangeFabrique(config, pertes, nutriments, referentiels, equations)
    }

    /** Teneur pour 100 g de matière première ; NaN : non renseignée. */
    private suspend fun teneur(aliment: AlimentEv, nutriment: Nutrient, reference: ReferenceEv): Double {
        val valeur = AlimentRation(aliment = aliment, quantite = 100.0)
            .getNutrientWithComplementary(nutriment, equations, reference) ?: return Double.NaN
        // Les acides aminés sont enregistrés en % des protéines
        val absolue = if (nutriment !is AAEnum) valeur
        else valeur * (aliment.getNutrient(NutrientMain.PROTEINE) ?: return Double.NaN) / 100.0
        return if (absolue.isFinite()) absolue else Double.NaN
    }

    /**
     * Nutriments à calculer : ceux des matières et ceux qu'un seuil demande, rapports décomposés. L'eau et
     * l'énergie viennent du bilan de matière et des équations.
     */
    private fun nutrimentsSuivis(config: ConfigurationFabrication): List<Nutrient> {
        val stockes = config.matieres.flatMap { it.aliment.valMap.keys }.filter {
            it != NutrientMain.ENERGIE && it !is NutrientEnergy && !estNutrimentAnalysisRatio(it)
        }
        val (rapports, teneurs) = config.references.flatMap { nutrimentsAvecSeuil(it) }.distinctBy { it.label }
            .partition { estNutrimentAnalysisRatio(it) }
        // Le produit fini n'est plus du type « Fourrage » : il garde ce que ses matières en apportent
        val fourrage = config.matieres.any { it.aliment.typeAliment == FoodKind.FOURRAGE }
        return (stockes + teneurs + rapports.flatMap { COMPOSANTS_RATIOS[it]?.toList().orEmpty() } +
            NutrientMain.PROTEINE + listOfNotNull(NutrientAnalysis.MSFourrage.takeIf { fourrage }))
            .filter { it != NutrientMain.HUMIDITE && it != NutrientMain.DM }
            .distinctBy { it.label }
    }

    /** Valeurs pour 100 g de l'[essai] par l'analyse de ration (rapports et équations compris). */
    private suspend fun analyser(
        r: ReferentielCalcule, essai: MelangeFabrique.Essai, config: ConfigurationFabrication
    ): ProduitAnalyse {
        suspend fun valeurs(aliment: AlimentEv): Map<String, ValeurNutritionnelle> {
            val ration = Ration(
                espece = r.reference.espece.label,
                alimentMutableList = mutableListOf(AlimentRation(aliment = aliment, quantite = 100.0))
            )
            return analyserValeursNutritionnellesRationSelective(
                ration, r.suivis.map { it.label }, equations, r.reference
            )
        }
        val aliment = essai.aliment(r)
        val frais = valeurs(aliment)
        val stocke = if (config.conservation.agit) valeurs(essai.aliment(r, stocke = true)) else frais
        return ProduitAnalyse(r, aliment, essai.energie(r, aliment), frais, stocke)
    }

    /**
     * Chaque seuil du référentiel face au produit, dont [matiereSeche] est en g pour 100 g. Un manque se
     * juge à la fin du stockage, un excès sur le produit frais.
     */
    private fun seuilsEvalues(
        p: ProduitAnalyse, essai: MelangeFabrique.Essai, matiereSeche: Double
    ): List<SeuilEvalue> = p.referentiel.seuils.mapNotNull { s ->
        val pour100g = (if (s.minimum) p.stocke else p.frais)[s.nutriment.label]?.valeur ?: return@mapNotNull null
        val valeur = when {
            s.ratio -> pour100g
            s.parMatiereSeche -> pour100g / matiereSeche * 1000.0
            else -> pour100g / p.energie * 1000.0
        }
        SeuilEvalue(
            seuil = s,
            valeur = valeur,
            respecte = if (s.minimum) valeur >= s.valeur else valeur <= s.valeur,
            partiel = essai.partInconnue(p.referentiel, s.nutriment) > PART_NEGLIGEABLE
        )
    }

    /** Conformité du produit, donné seul, pour chaque animal de la grille. */
    private fun conformites(
        p: ProduitAnalyse, essai: MelangeFabrique.Essai, matiereSeche: Double, config: ConfigurationFabrication
    ): List<ConformiteProfil> {
        val animaux = config.poids.map { p.referentiel.reference.animalDe(it, config.variables) }
        val nutriments = p.referentiel.suivis.filter { it.label !in config.besoinsIgnores }
        val partiels = nutriments.filter { essai.partInconnue(p.referentiel, it) > PART_NEGLIGEABLE }.toSet()
        return config.coefficientsK.flatMap { k ->
            animaux.map { conformite(p, it, k, matiereSeche, nutriments, partiels, config.ignorerOptimax) }
        }
    }

    /** Le produit à la quantité qui couvre l'énergie : mêmes règles que l'analyse d'une ration. */
    private fun conformite(
        p: ProduitAnalyse,
        animal: AnimalGrille,
        k: Double,
        matiereSeche: Double,
        nutriments: List<Nutrient>,
        partiels: Set<Nutrient>,
        ignorerOptimax: Boolean
    ): ConformiteProfil {
        val quantite = if (p.energie > 0.0) animal.bee * k / p.energie * 100.0 else 0.0
        val manques = mutableListOf<String>()
        val nonRenseignes = mutableListOf<String>()
        nutriments.forEach { nutriment ->
            fun conformite(analyse: Map<String, ValeurNutritionnelle>): ConformiteResult? {
                val pour100g = analyse[nutriment.label] ?: return null
                val valeur = if (estNutrimentAnalysisRatio(nutriment)) pour100g
                else pour100g.copy(valeur = pour100g.valeur * quantite / 100.0)
                return calculerConformite(
                    valeur, animal.vue, animal.bee, animal.poids, animal.metabolique,
                    matiereSecheKg = quantite * matiereSeche / 100_000.0,
                    besoinEnergetiqueCible = animal.bee * k
                )
            }
            val conformite = conformite(p.stocke)?.takeIf { it.status == ConformiteStatus.CARENCE }
                ?: conformite(p.frais)?.takeIf { it.status != ConformiteStatus.CARENCE } ?: return@forEach
            val carence = conformite.status == ConformiteStatus.CARENCE
            if (ignorerOptimax && !carence && !conformite.isCritical) return@forEach
            val niveau = (if (conformite.isCritical) "" else "OPTI") + if (carence) "MIN" else "MAX"
            val libelle = "${nomTraduitNutriment(nutriment)} $niveau"
            // Un excès reste un excès même si une teneur manque
            if (carence && nutriment in partiels) nonRenseignes += libelle else manques += libelle
        }
        return ConformiteProfil(p.referentiel.reference, animal.poids, k, quantite, manques, nonRenseignes)
    }
}

/** Lance [FabricationException] si la configuration ne permet pas le calcul. */
private fun verifier(config: ConfigurationFabrication) {
    if (config.references.isEmpty()) throw FabricationException("sansReferentiel")
    if (config.poids.isEmpty() || config.coefficientsK.isEmpty()) throw FabricationException("grilleVide")
    if (config.matieres.isEmpty()) throw FabricationException("sansMatiere")
    if (config.procede.etapes.isEmpty()) throw FabricationException("sansEtape")
    if (!config.procede.etapes.sontValables()) throw FabricationException("etapeInvalide")
    if (!config.tailleLot.isFinite() || config.tailleLot <= 0.0) throw FabricationException("lotInvalide")
    if (!config.conservation.valable) throw FabricationException("conservationInvalide")
    if (!config.contaminationDepart.isFinite()) throw FabricationException("contaminationInvalide")
    if (!config.margeSecurite.isFinite() || config.margeSecurite < 0.0) throw FabricationException("margeInvalide")
    config.matieres.forEach { m ->
        if (!m.minPct.isFinite() || !m.maxPct.isFinite() || m.minPct < 0.0 || m.maxPct > 100.0 || m.minPct > m.maxPct)
            throw FabricationException("bornesInvalides", listOf(m.nom))
    }
    if (config.mode == ModeFormule.RECETTE_FIXE) {
        if (config.matieres.sumOf { it.ciblePct ?: 0.0 } <= 0.0) throw FabricationException("recetteVide")
    } else {
        if (config.matieres.sumOf { it.minPct } > 100.0 + 1e-9) throw FabricationException("minimumsTropHauts")
        if (config.matieres.sumOf { it.maxPct } < 100.0 - 1e-9) throw FabricationException("maximumsTropBas")
    }
    if (config.mode == ModeFormule.MOINDRE_COUT) {
        val sansPrix = config.matieres.filter { it.prixKg == null }
        if (sansPrix.isNotEmpty()) throw FabricationException("prixManquant", listOf(sansPrix.joinToString { it.nom }))
    }
}
