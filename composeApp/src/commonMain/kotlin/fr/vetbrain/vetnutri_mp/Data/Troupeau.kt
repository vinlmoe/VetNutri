package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.EquationEvaluator
import fr.vetbrain.vetnutri_mp.Utils.ExpressionEvaluator
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

// Troupeau : un animal (AnimalEv) peut représenter un groupe d'animaux décrit par types (effectif,
// poids moyen). Chaque consultation fixe, pour chaque type, l'effectif, le poids, le référentiel et
// K ; ses rations sont saisies en quantités pour l'ensemble du groupe. La ration est répartie entre
// les types au prorata de leur besoin énergétique, puis la ration d'un animal de chaque type est
// analysée avec son référentiel, par l'analyse de ration habituelle de la fiche animal.

/**
 * Groupe d'individus du troupeau. Le troupeau n'a ni espèce, ni race, ni sexe : ce sont ceux de
 * ses individus, décrits par groupe (un troupeau peut mêler plusieurs espèces). Effectif et poids
 * servent de valeurs par défaut aux consultations.
 */
@Serializable
data class TypeAnimalTroupeau(
        val id: String = genUUID(),
        val nom: String = "",
        val nombre: Int = 1,
        /** Poids moyen d'un individu (kg). */
        val poids: Double = 0.0,
        /** Espèce des individus (nom de l'enum Espece) ; null = non précisée (anciens dossiers). */
        val espece: String? = null,
        val race: String = "",
        /** Sexe des individus (Sex.id) ; null = non précisé ou mixte. */
        val sexId: Int? = null
) {
    /** null : non précisée ; [Espece.INCONNUE] : écrite par une version plus récente. */
    fun especeEnum(): Espece? = espece?.takeIf { it.isNotBlank() }?.let(Espece::depuisCode)

    /** Sexe des individus ; null : non précisé ou mixte. */
    fun sexe(): Sex? = sexId?.let { id -> Sex.entries.firstOrNull { it.id == id } }

    /** Nom à afficher : « groupe sans nom » s'il n'en a pas. */
    fun nomAffiche(): String = nom.ifBlank { translate("troupeau.groupeSansNom") }
}

/** Ce qu'il faut renseigner pour qu'un groupe puisse être analysé. */
enum class ManqueDeGroupe { ESPECE, POIDS }

/** Ce qui manque au groupe ; sans [especeExigee] (ancien dossier), l'espèce de la fiche vaut pour lui. */
fun TypeAnimalTroupeau.manques(especeExigee: Boolean = true): Set<ManqueDeGroupe> = buildSet {
    if (especeExigee && especeEnum() == null) add(ManqueDeGroupe.ESPECE)
    if (poids <= 0.0) add(ManqueDeGroupe.POIDS)
}

/** Espèce d'un groupe : la sienne, sinon celle enregistrée sur la fiche (anciens dossiers). */
fun AnimalEv.especeDuGroupe(type: TypeAnimalTroupeau): Espece = type.especeEnum() ?: getEspece()

/** Espèces présentes dans le troupeau, dans l'ordre des groupes. */
fun AnimalEv.especesTroupeau(): List<Espece> = typesTroupeau.orEmpty().map { especeDuGroupe(it) }.distinct()

/**
 * Le troupeau n'a pas d'espèce propre : la fiche garde celle du premier groupe, utilisée par les
 * écrans communs (filtres de la liste, aliments proposés).
 */
fun AnimalEv.avecEspeceDuTroupeau(): AnimalEv {
    val groupe = typesTroupeau?.firstOrNull { it.especeEnum() != null } ?: return this
    val espece = groupe.especeEnum()
    return copy(specieId = (if (espece == Espece.INCONNUE) groupe.espece else espece?.label) ?: return this)
}

/** Paramètres d'un type pour une consultation (les effectifs et poids peuvent évoluer). */
@Serializable
data class ParametresTypeTroupeau(
        val typeId: String,
        val nombre: Int = 1,
        val poids: Double = 0.0,
        val referenceId: String? = null,
        /** K propre au type (coefficient d'ajustement) ; les K1…K5 de la consultation s'appliquent à tous. */
        val k: Double = 1.0,
        /** Variables des équations du référentiel (AW, L, wG...), par label de VariableKind. */
        val variables: Map<String, Double> = emptyMap(),
        /** Note d'état corporel moyenne du groupe (échelle de l'espèce) ; null = non évaluée. */
        val bcs: Double? = null
)

/** Colonnes JSON du troupeau (types, paramètres d'une consultation) ; un texte illisible donne une liste vide. */
object TroupeauJson {
    private val typesSerializer = ListSerializer(TypeAnimalTroupeau.serializer())
    private val parametresSerializer = ListSerializer(ParametresTypeTroupeau.serializer())

    /** Colonne des types ; null = individu. */
    fun typesVersJson(types: List<TypeAnimalTroupeau>?): String? =
        types?.let { jsonStocke.encodeToString(typesSerializer, it) }

    /** Types d'une fiche ; null = individu. */
    fun typesDepuisJson(json: String?): MutableList<TypeAnimalTroupeau>? =
        if (json.isNullOrBlank()) null else lire(typesSerializer, json)

    /** Colonne des paramètres d'une consultation ; null s'il n'y en a pas. */
    fun parametresVersJson(parametres: List<ParametresTypeTroupeau>): String? =
        if (parametres.isEmpty()) null else jsonStocke.encodeToString(parametresSerializer, parametres)

    /** Paramètres d'une consultation. */
    fun parametresDepuisJson(json: String?): MutableList<ParametresTypeTroupeau> =
        if (json.isNullOrBlank()) mutableListOf() else lire(parametresSerializer, json)

    private fun <T> lire(serializer: KSerializer<List<T>>, json: String): MutableList<T> =
        runCatching { jsonStocke.decodeFromString(serializer, json).toMutableList() }
            .onFailure { AppLog.e("TroupeauJson", "Troupeau illisible : ${it.message}", it) }
            .getOrElse { mutableListOf() }
}

/** Paramètres du type pour la consultation : ceux enregistrés, sinon les valeurs du troupeau. */
fun ConsultationEv.parametresType(type: TypeAnimalTroupeau): ParametresTypeTroupeau =
        parametresTroupeau.firstOrNull { it.typeId == type.id }
                ?: ParametresTypeTroupeau(typeId = type.id, nombre = type.nombre, poids = type.poids)

/** Copie de la consultation dont les paramètres de ce type sont remplacés. */
fun ConsultationEv.avecParametresType(parametres: ParametresTypeTroupeau): ConsultationEv =
    copy(
        parametresTroupeau =
            (parametresTroupeau.filterNot { it.typeId == parametres.typeId } + parametres).toMutableList()
    )

/** Produit des K1…K5 de la consultation (communs à tous les types). */
fun ConsultationEv.kCommunTroupeau(): Double =
        listOfNotNull(k1Value, k2Value, k3Value, k4Value, k5Value).fold(1.0) { acc, k -> acc * k }

/** Variables saisies converties en variables supplémentaires (seules les VariableKind connues). */
fun ParametresTypeTroupeau.variablesSupplementaires(): List<SupplementalvariableP> =
    variablesSupplementaires(variables)

/** Variables d'équation par étiquette de [VariableKind] ; une étiquette inconnue est ignorée. */
fun variablesSupplementaires(variables: Map<String, Double>): List<SupplementalvariableP> =
        variables.mapNotNull { (label, valeur) ->
            VariableKind.entries.firstOrNull { it.label == label }?.let { SupplementalvariableP(it, valeur) }
        }

/**
 * Consultation « vue depuis un animal du type » : poids, référentiel, K et variables du type, pour
 * réutiliser tels quels les calculs et l'affichage écrits pour une consultation individuelle. Les
 * K1…K5, références maladies et rations restent ceux de la consultation du troupeau.
 */
fun ConsultationEv.pourTypeTroupeau(parametres: ParametresTypeTroupeau): ConsultationEv {
    val variablesType = parametres.variablesSupplementaires()
    val autres = suppVarp.filter { sv -> variablesType.none { it.variable == sv.variable } }
    return copy(
            weight = parametres.poids.takeIf { it > 0.0 },
            idealWeight = null,
            referenceGeneraleId = parametres.referenceId,
            coefficientAjustement = parametres.k,
            suppVarp = (autres + variablesType).toMutableList()
    )
}

/**
 * Ration d'un animal : quantités du groupe × [facteur] (= Bᵢ / Σ nⱼ·Bⱼ). L'UUID est conservé pour
 * que la ration du groupe reste sélectionnée dans la liste ; la copie n'est jamais enregistrée.
 */
fun rationParAnimalTroupeau(rationGroupe: Ration, facteur: Double, nomType: String): Ration =
        rationGroupe.copy(
                name = translate("troupeau.rationParIndividu", rationGroupe.name, nomType),
                alimentMutableList =
                        rationGroupe.alimentMutableList
                                .map { it.copy(quantite = it.quantite.coerceAtLeast(0.0) * facteur) }
                                .toMutableList(),
                suppVarp = rationGroupe.suppVarp.toMutableList()
        )

/**
 * Paramètres de troupeau d'une nouvelle consultation : effectif et poids de la définition du
 * troupeau, référentiel, K et variables de la consultation la plus récente (vide = individu), sauf
 * les semaines de gestation et de lactation, à ressaisir ([variablesDatees]).
 */
fun AnimalEv.parametresTroupeauNouvelleConsultation(): MutableList<ParametresTypeTroupeau> {
    val types = typesTroupeau ?: return mutableListOf()
    val precedente = consultations.filter { it.date != null }.maxWithOrNull(compareBy { it.date })
        ?: consultations.lastOrNull()
    return types.map { type ->
        val avant = precedente?.parametresTroupeau?.firstOrNull { it.typeId == type.id }
        ParametresTypeTroupeau(
                typeId = type.id,
                nombre = type.nombre,
                poids = type.poids,
                referenceId = avant?.referenceId,
                k = avant?.k ?: 1.0,
                variables = avant?.variables.orEmpty() - variablesDatees.map { it.label }.toSet()
        )
    }.toMutableList()
}

/** Ration du groupe dont toutes les quantités sont multipliées par [facteur] (arrondi à 0,1 g). */
fun rationAjusteeTroupeau(ration: Ration, facteur: Double): Ration =
        ration.copy(
                alimentMutableList =
                        ration.alimentMutableList
                                .map { it.copy(quantite = arrondirA(it.quantite * facteur, 1)) }
                                .toMutableList()
        )

/**
 * Besoin énergétique d'un animal du type : BEE standard × K1…K5 × K du type, plus l'énergie
 * complémentaire des référentiels [maladies] de la consultation ; null si incalculable.
 */
fun besoinAnimalTroupeau(
        parametres: ParametresTypeTroupeau,
        reference: ReferenceEv?,
        kCommun: Double,
        maladies: List<ReferenceEv> = emptyList()
): Double? {
    if (reference == null || parametres.poids <= 0.0 || parametres.k <= 0.0) return null
    val variables = parametres.variablesSupplementaires()
    val bee = CalculMetabolique.besoinEnergetiqueStandard(parametres.poids, reference, variables)
        ?.takeIf { it.isFinite() && it > 0.0 }
        ?: return null
    val poidsMetabolique = CalculMetabolique.poidsMetabolique(parametres.poids, reference, variables)
    return besoinTotalTroupeau(parametres, bee, poidsMetabolique, kCommun, maladies)
}

/** Besoin standard × K communs × K du type, plus l'énergie complémentaire des maladies ; null si incalculable. */
private fun besoinTotalTroupeau(
        parametres: ParametresTypeTroupeau,
        besoinStandard: Double,
        poidsMetabolique: Double?,
        kCommun: Double,
        maladies: List<ReferenceEv>
): Double? {
    val apresK = besoinStandard * kCommun * parametres.k
    return EquationEvaluator.energieAdditionnelleSansRation(
            maladies, parametres.poids, apresK, besoinStandard, poidsMetabolique, parametres.variablesSupplementaires()
    )?.let { apresK + it }
}

/**
 * Facteur de répartition de chaque type : quantité d'un animal / quantité du groupe = Bᵢ / Σ nⱼ·Bⱼ.
 * null si le besoin d'un type nourri (effectif > 0) n'est pas calculable. Sans énergie complémentaire
 * des référentiels [maladies], les K1…K5 communs se simplifient.
 */
fun facteursRepartitionTroupeau(
        types: List<TypeAnimalTroupeau>,
        consultation: ConsultationEv,
        references: Map<String, ReferenceEv>,
        maladies: List<ReferenceEv> = emptyList()
): Map<String, Double>? {
    val kCommun = consultation.kCommunTroupeau()
    var total = 0.0
    val besoins = types.associate { type ->
        val p = consultation.parametresType(type)
        val besoin =
            if (p.nombre <= 0) 0.0
            else besoinAnimalTroupeau(p, p.referenceId?.let(references::get), kCommun, maladies) ?: return null
        total += p.nombre.coerceAtLeast(0) * besoin
        type.id to besoin
    }
    return if (total <= 0.0) null else besoins.mapValues { (_, besoin) -> besoin / total }
}

/**
 * Variables utilisées par les équations BW, BEE et de besoin du référentiel, hors variables calculées, et
 * par les équations de besoin et d'énergie complémentaire des référentiels [maladies] de la consultation.
 */
fun variablesEquationsTroupeau(reference: ReferenceEv?, maladies: List<ReferenceEv> = emptyList()): List<String> {
    if (reference == null) return emptyList()
    val calculees = setOf(VariableKind.BW, VariableKind.MW, VariableKind.BEE, VariableKind.BE)
    val equations = listOfNotNull(reference.equationBW, reference.equationBEE) +
        (listOf(reference) + maladies).flatMap(BesoinsCalcules::equations) +
        EquationEvaluator.equationsComplement(maladies)
    return equations
        .filter { it.equationScript.isNotBlank() }
        .flatMap { ExpressionEvaluator.extraireVariables(it.equationScript) }
        // Nom court ou long dans l'équation ; un nom inconnu ne se saisit pas
        .mapNotNull(VariableKind::parNom)
        .filter { it !in calculees }
        .map { it.label }
        .distinct()
}

/** Seuils du plus bas au plus haut. */
internal val NIVEAUX_CROISSANTS = listOf(Reflevel.MIN, Reflevel.OPTIMIN, Reflevel.OPTIMAX, Reflevel.MAX)

/** Apport d'un nutriment pour un animal d'un type, avec les seuils absolus de son référentiel. */
data class LigneAnalyseTroupeau(
        val nutriment: Nutrient,
        val valeur: ValeurNutritionnelle,
        /** Seuils dans l'unité de l'apport (ratios : valeur brute). */
        val seuils: Map<Reflevel, Double>,
        /** null = conforme (ou pas de seuil). */
        val conformite: ConformiteResult?
)

/** Besoin, part de la ration et apports d'un animal d'un type ; [message] dit pourquoi l'analyse n'est pas possible. */
data class AnalyseTypeTroupeau(
        val type: TypeAnimalTroupeau,
        val parametres: ParametresTypeTroupeau,
        val reference: ReferenceEv?,
        val poidsMetabolique: Double?,
        /** Besoin énergétique standard d'un animal (kcal). */
        val besoinStandard: Double?,
        /** Besoin énergétique d'un animal = standard × K1…K5 × K du type + énergie complémentaire (kcal). */
        val besoinEnergetique: Double?,
        /** Quantité d'un animal / quantité du groupe = Bᵢ / Σ nⱼ·Bⱼ ; null si non répartissable. */
        val facteur: Double?,
        val rationParAnimal: Ration?,
        val energieParAnimal: Double?,
        val lignes: List<LigneAnalyseTroupeau> = emptyList(),
        val message: String? = null
) {
    /** Part de la ration du groupe attribuée à ce type (0..1). */
    val part: Double?
        get() = if (parametres.nombre <= 0) 0.0 else facteur?.let { it * parametres.nombre }

    /** Couverture du besoin énergétique d'un animal (%). */
    val couvertureEnergie: Double?
        get() =
                if (energieParAnimal != null && besoinEnergetique != null && besoinEnergetique > 0.0)
                        energieParAnimal / besoinEnergetique * 100.0
                else null

    /** Nutriments hors normes, sans l'énergie, jugée à part. */
    val nonConformes: List<LigneAnalyseTroupeau>
        get() = lignes.filter { it.conformite != null && it.nutriment != NutrientMain.ENERGIE }
}

/** Analyse d'une ration de troupeau, type par type et pour l'ensemble. */
data class AnalyseTroupeau(
        val types: List<AnalyseTypeTroupeau>,
        val effectif: Int,
        /** Somme des besoins énergétiques de tous les animaux (kcal/j), null si incomplet. */
        val besoinGroupe: Double?,
        /** Énergie apportée au groupe (somme effectif × énergie par animal), null si incomplet. */
        val energieGroupe: Double?,
        /** Quantité totale de la ration du groupe (g). */
        val quantiteTotale: Double,
        /** Ce qui empêche la répartition (référentiel manquant, BEE incalculable...). */
        val problemes: List<String>,
        /** UUID de la ration du groupe analysée (pour ne pas appliquer un résultat à une autre ration). */
        val rationId: String? = null
) {
    /** Facteur à appliquer aux quantités pour couvrir exactement le besoin énergétique du groupe. */
    val facteurAjustementEnergie: Double?
        get() =
                if (besoinGroupe != null && energieGroupe != null && energieGroupe > 0.0) besoinGroupe / energieGroupe
                else null

    /** Analyse du type [id], null s'il n'est pas dans le troupeau. */
    fun type(id: String?): AnalyseTypeTroupeau? = types.firstOrNull { it.type.id == id }
}

/**
 * Apport d'un nutriment à l'ensemble du troupeau, comparé à la somme des besoins de ses individus.
 * [seuils] = Σ nᵢ × seuil d'un individu du groupe i, pour les niveaux présents dans les
 * référentiels de tous les groupes nourris (sinon absents). Les ratios (Ca/P...) sont identiques
 * pour tous les groupes : pas de somme, seuls les groupes hors normes sont signalés.
 */
data class LigneApportTroupeau(
        val nutriment: Nutrient,
        val unite: UnitEnum,
        /** Apport total au troupeau (valeur commune pour un ratio). */
        val apport: Double,
        val complet: Boolean,
        val seuils: Map<Reflevel, Double>,
        /** Groupes dont les individus sont hors normes pour ce nutriment, avec le niveau manqué. */
        val groupesHorsNormes: List<Pair<String, ConformiteResult>>,
        val ratio: Boolean
) {
    private fun sous(niveau: Reflevel): Boolean = !ratio && seuils[niveau]?.let { apport < it } == true
    private fun auDessus(niveau: Reflevel): Boolean = !ratio && seuils[niveau]?.let { apport > it } == true

    /** Position de l'apport total par rapport aux seuils sommés, null si dans les normes ; MIN et MAX d'abord. */
    val statutTroupeau: ConformiteStatus?
        get() = when {
            sous(Reflevel.MIN) -> ConformiteStatus.CARENCE
            auDessus(Reflevel.MAX) -> ConformiteStatus.EXCES
            sous(Reflevel.OPTIMIN) -> ConformiteStatus.CARENCE
            auDessus(Reflevel.OPTIMAX) -> ConformiteStatus.EXCES
            else -> null
        }

    /** Vrai si un seuil critique (MIN/MAX) du troupeau n'est pas respecté. */
    val critique: Boolean
        get() = sous(Reflevel.MIN) || auDessus(Reflevel.MAX)
}

/**
 * Apports de l'ensemble du troupeau : pour chaque nutriment ayant un seuil dans le référentiel
 * d'au moins un groupe, apport total (Σ effectif × apport d'un individu) et besoins sommés. Les
 * groupes hors normes sont listés : un total conforme peut masquer la carence d'un groupe.
 * Vide tant que la répartition n'est pas calculable.
 */
fun AnalyseTroupeau.apportsTroupeauEntier(): List<LigneApportTroupeau> {
    val nourris = types.filter { it.parametres.nombre > 0 }
    if (nourris.isEmpty() || nourris.any { it.rationParAnimal == null }) return emptyList()
    val nutriments = nourris.flatMap { t -> t.lignes.map { it.nutriment } }.distinctBy { it.label }
    return nutriments.mapNotNull { nutriment ->
        val parGroupe = nourris.map { t -> t to t.lignes.firstOrNull { it.nutriment.label == nutriment.label } }
        val connues = parGroupe.mapNotNull { (t, l) -> l?.let { t to it } }
        val premiere = connues.firstOrNull()?.second ?: return@mapNotNull null
        val ratio = estNutrimentAnalysisRatio(nutriment)
        val apport =
                if (ratio) premiere.valeur.valeur
                else connues.sumOf { (t, l) -> t.parametres.nombre * l.valeur.valeur }
        val seuils = if (ratio) emptyMap() else NIVEAUX_CROISSANTS.mapNotNull { niveau ->
            // Somme seulement si chaque groupe nourri a ce seuil
            val parts = parGroupe.mapNotNull { (t, l) -> l?.seuils?.get(niveau)?.let { t.parametres.nombre * it } }
            if (parts.size < parGroupe.size) null else niveau to parts.sum()
        }.toMap()
        LigneApportTroupeau(
                nutriment = nutriment,
                unite = premiere.valeur.unite,
                apport = apport,
                complet = connues.all { (_, l) -> l.valeur.complete },
                seuils = seuils,
                groupesHorsNormes = connues.mapNotNull { (t, l) -> l.conformite?.let { t.type.nomAffiche() to it } },
                ratio = ratio
        )
    }
}

/** Seuils absolus d'un nutriment dans le référentiel (même unité que l'apport). */
fun seuilsTroupeau(
        reference: ReferenceEv,
        nutriment: Nutrient,
        besoinStandard: Double?,
        poids: Double,
        poidsMetabolique: Double?,
        /** Matière sèche de la ration d'un animal du groupe. */
        matiereSecheKg: Double?
): Map<Reflevel, Double> = NIVEAUX_CROISSANTS.mapNotNull { niveau ->
    reference.seuilAbsolu(nutriment, niveau, besoinStandard, poids, poidsMetabolique, matiereSecheKg)
        ?.let { niveau to it }
}.toMap()

/** Nutriments ayant au moins un seuil dans le référentiel, saisi ou calculé par une équation (hors énergie). */
internal fun nutrimentsAvecSeuil(reference: ReferenceEv): List<Nutrient> =
        (reference.getRefMapMin().keys + reference.getRefMapOMin().keys +
                        reference.getRefMapMax().keys + reference.getRefMapOMax().keys +
                        BesoinsCalcules.equations(reference).mapNotNull { it.nutrient })
                .filter { it != NutrientMain.ENERGIE }
                .distinctBy { it.label }

/** Énergie d'une maladie laissée hors du besoin d'un troupeau parce qu'elle dépend de la ration ; null si aucune. */
fun texteComplementNonCompte(referencesMaladies: List<ReferenceEv>): String? =
    EquationEvaluator.equationsComplement(referencesMaladies)
        .filter(EquationEvaluator::citeLaRation)
        .takeIf { it.isNotEmpty() }
        ?.let { eqs -> translate("troupeau.pb.complementRation", eqs.map { it.name }.distinct().joinToString()) }

/**
 * Répartition d'une ration de troupeau et analyse de synthèse par type.
 *
 * Bᵢ = BEE standard du référentiel du type × K1…K5 de la consultation × K du type, plus l'énergie
 * complémentaire des référentiels de maladie de la consultation. Un animal du
 * type i reçoit la quantité du groupe × Bᵢ / Σ nⱼ·Bⱼ de chaque aliment ; ses apports sont comparés
 * aux seuils de son référentiel (mêmes fonctions que l'analyse de ration).
 */
class AnalyseurTroupeau(private val equations: EquationSource?) {

    /**
     * Besoin d'un animal d'un type : [message] dit pourquoi il n'est pas calculable. [referenceVue] et [maladiesVues]
     * sont les référentiels du groupe et de la consultation, besoins calculés pour un animal du groupe.
     */
    private class Besoin(
        val type: TypeAnimalTroupeau,
        val parametres: ParametresTypeTroupeau,
        reference: ReferenceEv?,
        maladies: List<ReferenceEv>,
        kCommun: Double,
        val poidsMetabolique: Double? = null,
        val besoinStandard: Double? = null,
        val message: String? = null
    ) {
        val besoin: Double? =
            besoinStandard?.let { besoinTotalTroupeau(parametres, it, poidsMetabolique, kCommun, maladies) }
        val referenceVue: ReferenceEv? = reference?.let(::vue)
        val maladiesVues: List<ReferenceEv> = maladies.map(::vue)

        private fun vue(r: ReferenceEv) = r.avecBesoinsCalcules(
            parametres.poids, poidsMetabolique, besoinStandard, parametres.variablesSupplementaires()
        )
    }

    private fun besoin(
        type: TypeAnimalTroupeau,
        p: ParametresTypeTroupeau,
        reference: ReferenceEv?,
        maladies: List<ReferenceEv>,
        kCommun: Double
    ): Besoin {
        val nom = type.nomAffiche()
        val obstacle = when {
            p.nombre <= 0 -> translate("troupeau.pb.effectifNul")
            p.referenceId == null -> translate("troupeau.pb.referentielAChoisir", nom)
            reference == null -> translate("troupeau.pb.referentielIntrouvable", nom)
            p.poids <= 0.0 -> translate("troupeau.pb.poids", nom)
            p.k <= 0.0 -> translate("troupeau.pb.k", nom)
            else -> null
        }
        if (obstacle != null || reference == null) {
            return Besoin(type, p, reference, maladies, kCommun, message = obstacle)
        }
        val variables = p.variablesSupplementaires()
        val poidsMetabolique = CalculMetabolique.poidsMetabolique(p.poids, reference, variables)
        val bee = CalculMetabolique.besoinEnergetiqueStandard(p.poids, reference, variables)
            ?.takeIf { it.isFinite() && it > 0.0 }
        val message = if (bee != null) null else {
            reference.texteEnergieNonCalculee(p.poids, variables)?.let { "$nom${deuxPoints()} $it" }
                ?: translate("troupeau.pb.equationBee", reference.nom)
        }
        return Besoin(type, p, reference, maladies, kCommun, poidsMetabolique, bee, message)
    }

    /**
     * Analyse la ration du groupe. [referencesMaladies] : référentiels maladies de la consultation, prioritaires comme
     * dans l'analyse de ration.
     */
    suspend fun analyser(
            types: List<TypeAnimalTroupeau>,
            consultation: ConsultationEv,
            rationGroupe: Ration?,
            references: Map<String, ReferenceEv>,
            referencesMaladies: List<ReferenceEv> = emptyList()
    ): AnalyseTroupeau {
        val problemes = mutableListOf<String>()
        val lignesRation = rationGroupe?.alimentMutableList.orEmpty()
        val quantiteTotale = lignesRation.sumOf { it.quantite.coerceAtLeast(0.0) }
        val kCommun = consultation.kCommunTroupeau()

        val besoins = types.map { type ->
            val p = consultation.parametresType(type)
            besoin(type, p, p.referenceId?.let(references::get), referencesMaladies, kCommun)
        }
        val actifs = besoins.filter { it.parametres.nombre > 0 }
        problemes += actifs.mapNotNull { it.message }
        actifs.filter { it.message == null }.forEach { b ->
            (listOfNotNull(b.referenceVue) + b.maladiesVues).texteBesoinsNonCalcules()?.let { texte ->
                problemes += "${b.type.nomAffiche()}${deuxPoints()} $texte"
            }
        }
        texteComplementNonCompte(referencesMaladies)?.let { problemes += it }
        rationGroupe
            ?.let { r -> (actifs.mapNotNull { it.referenceVue } + referencesMaladies).texteMatiereSecheInconnue(r) }
            ?.let { problemes += it }
        val besoinGroupe = sommeOuNull(actifs) { b -> b.besoin?.let { b.parametres.nombre * it } }
        if (types.isEmpty()) problemes += translate("troupeau.pb.aucunGroupe")
        else if (actifs.isEmpty()) problemes += translate("troupeau.pb.aucunAnimal")
        if (rationGroupe == null) problemes += translate("troupeau.pb.aucuneRation")

        // Nutriments évalués : ceux des référentiels de tous les groupes (et des maladies), pour que
        // l'apport au troupeau entier compte chaque groupe même si son référentiel n'a pas ce seuil
        val nutrimentsTroupeau =
            (actifs.flatMap { listOfNotNull(it.referenceVue) + it.maladiesVues } + referencesMaladies)
                .flatMap { nutrimentsAvecSeuil(it) }
                .distinctBy { it.label }
        val analyses =
                besoins.map { b ->
                    val besoin = b.besoin
                    val reference = b.referenceVue
                    val nourri = b.parametres.nombre > 0
                    if (!nourri || besoinGroupe == null || besoinGroupe <= 0.0 || besoin == null || reference == null) {
                        AnalyseTypeTroupeau(
                                b.type, b.parametres, reference, b.poidsMetabolique, b.besoinStandard, besoin,
                                facteur = if (nourri) null else 0.0,
                                rationParAnimal = null,
                                energieParAnimal = null,
                                message = b.message ?: translate("troupeau.pb.repartition")
                        )
                    } else {
                        val facteur = besoin / besoinGroupe
                        val ration = rationGroupe?.let { rationParAnimalTroupeau(it, facteur, b.type.nom) }
                        analyserType(
                                b.type, b.parametres, reference, b.poidsMetabolique, b.besoinStandard, besoin, facteur,
                                ration, nutrimentsTroupeau, b.maladiesVues
                        )
                    }
                }

        val energieGroupe = sommeOuNull(analyses.filter { it.parametres.nombre > 0 }) { a ->
            a.energieParAnimal?.let { a.parametres.nombre * it }
        }

        return AnalyseTroupeau(
                types = analyses,
                effectif = besoins.sumOf { it.parametres.nombre.coerceAtLeast(0) },
                besoinGroupe = besoinGroupe,
                energieGroupe = energieGroupe,
                quantiteTotale = quantiteTotale,
                problemes = problemes.distinct(),
                rationId = rationGroupe?.uuid
        )
    }

    /** Somme de [valeur] ; null s'il n'y a rien à sommer ou si une valeur manque. */
    private inline fun <T> sommeOuNull(elements: List<T>, valeur: (T) -> Double?): Double? =
        if (elements.isEmpty()) null else elements.sumOf { valeur(it) ?: return null }

    /** Ration d'un animal du type analysée avec son référentiel, seuils compris. */
    private suspend fun analyserType(
            type: TypeAnimalTroupeau,
            parametres: ParametresTypeTroupeau,
            reference: ReferenceEv,
            poidsMetabolique: Double?,
            besoinStandard: Double?,
            besoin: Double,
            facteur: Double,
            ration: Ration?,
            nutrimentsTroupeau: List<Nutrient>,
            referencesMaladies: List<ReferenceEv>
    ): AnalyseTypeTroupeau {
        val distribues = ration?.alimentMutableList.orEmpty().filter { it.quantite > 0.0 && it.aliment != null }
        if (ration == null || distribues.isEmpty()) {
            return AnalyseTypeTroupeau(
                    type, parametres, reference, poidsMetabolique, besoinStandard, besoin, facteur, ration,
                    energieParAnimal = 0.0, message = translate("troupeau.pb.rationVide")
            )
        }
        val nutriments = (nutrimentsAvecSeuil(reference) + nutrimentsTroupeau).distinctBy { it.label }
        val labels = nutriments.map { it.label } + NutrientMain.ENERGIE.label
        // Seuls les aliments distribués entrent dans l'analyse (un aliment à 0 g ne rend pas un
        // nutriment « incomplet »)
        val analysee = ration.copy(uuid = genUUID(), alimentMutableList = distribues.toMutableList())
        val valeurs = analyserValeursNutritionnellesRationSelective(analysee, labels, equations, reference)
        val energie = valeurs[NutrientMain.ENERGIE.label]?.valeur ?: 0.0
        val matiereSeche = analysee.matiereSecheKg()
        val lignes = (listOf<Nutrient>(NutrientMain.ENERGIE) + nutriments).mapNotNull { nutriment ->
            val valeur = valeurs[nutriment.label] ?: return@mapNotNull null
            val seuils =
                // Énergie : bande ±10 % autour du besoin, comme l'analyse de ration
                if (nutriment == NutrientMain.ENERGIE) mapOf(Reflevel.MIN to 0.9 * besoin, Reflevel.MAX to 1.1 * besoin)
                else seuilsTroupeau(
                    reference, nutriment, besoinStandard, parametres.poids, poidsMetabolique, matiereSeche
                )
            val conformite = calculerConformite(
                valeur, reference, besoinStandard, parametres.poids, poidsMetabolique, matiereSeche,
                referencesMaladies = referencesMaladies,
                besoinEnergetiqueCible = besoin
            )
            LigneAnalyseTroupeau(nutriment, valeur, seuils, conformite)
        }
        return AnalyseTypeTroupeau(
                type, parametres, reference, poidsMetabolique, besoinStandard, besoin, facteur, ration, energie, lignes
        )
    }
}
