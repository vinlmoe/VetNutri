package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.EquationKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.ExpressionEvaluator
import fr.vetbrain.vetnutri_mp.Utils.VariablesEquation

/**
 * Besoin qu'une équation « Besoin nutritionnel » donne pour un animal : [valeur] par jour, dans l'unité
 * du nutriment (rapport : valeur brute) ; null si le calcul n'est pas possible, [manquantes] nommant
 * alors les variables sans valeur. L'énergie n'y figure que lorsqu'elle n'est pas calculée.
 */
data class BesoinCalcule(
    val equation: Equation,
    val nutriment: Nutrient,
    val valeur: Double?,
    val manquantes: List<String> = emptyList()
)

/**
 * Équations d'un référentiel qui donnent un seuil ([EquationKind.donneUnSeuil]). « Besoin nutritionnel »
 * ([EquationKind.NEED]) : l'optimum minimum d'un référentiel général, le minimum d'un référentiel de maladie, dont
 * l'analyse ne lit que les minimums et les maximums. « Besoin nutritionnel (maximum) » ([EquationKind.NEEDMAX]) : le
 * maximum.
 */
object BesoinsCalcules {

    /** Variables que l'application calcule : jamais saisies, jamais demandées. */
    val calculees = listOf(VariableKind.BW, VariableKind.MW, VariableKind.BEE, VariableKind.BE)

    /**
     * Équations calculables. L'énergie n'en est pas : son besoin vient de l'équation du BEE et des K.
     * Une équation « de type ratio » non plus : elle calcule un rapport de la ration, pas un besoin.
     */
    fun equations(reference: ReferenceEv): List<Equation> = reference.equationsNut.filter {
        it.kind.donneUnSeuil && !it.ratio && it.equationScript.isNotBlank() &&
            it.nutrient != null && it.nutrient != NutrientMain.ENERGIE
    }

    /** Pourquoi cette équation de besoin ne donnera aucun seuil ([equations]) ; null si elle en donne un. */
    fun raisonIgnoree(equation: Equation): String? = when {
        !equation.kind.donneUnSeuil -> null
        equation.nutrient == null -> translate("equation.besoin.sansNutriment")
        equation.nutrient == NutrientMain.ENERGIE -> translate("equation.besoin.energie")
        equation.ratio -> translate("equation.besoin.ratio")
        else -> null
    }

    /** Seuil que remplit une équation dans ce référentiel. */
    fun niveau(reference: ReferenceEv, equation: Equation): Reflevel = when {
        equation.kind == EquationKind.NEEDMAX -> Reflevel.MAX
        reference.maladie -> Reflevel.MIN
        else -> Reflevel.OPTIMIN
    }

    /** Équation dont le seuil est gardé quand plusieurs donnent le même : la plus exigeante. */
    internal fun retenu(calcules: List<BesoinCalcule>, niveau: Reflevel): BesoinCalcule? {
        val exigence = compareBy<BesoinCalcule> { it.valeur }
        val connus = calcules.filter { it.valeur != null }
        return if (niveau == Reflevel.MAX) connus.minWithOrNull(exigence) else connus.maxWithOrNull(exigence)
    }

    /**
     * Une variable absente n'est pas comptée pour zéro : la semaine de gestation oubliée donnerait à une
     * jument le besoin d'entretien. Un besoin négatif n'a pas de sens et n'est pas retenu.
     */
    fun evaluer(
        equation: Equation,
        poids: Double?,
        poidsMetabolique: Double?,
        besoinStandard: Double?,
        variablesSupp: List<SupplementalvariableP>
    ): BesoinCalcule? {
        val nutriment = equation.nutrient ?: return null
        val variables = variables(poids, poidsMetabolique, besoinStandard, variablesSupp)
        val manquantes = ExpressionEvaluator.extraireVariables(equation.equationScript).filter { it !in variables }
        val valeur =
            if (manquantes.isNotEmpty()) null
            else ExpressionEvaluator.evaluer(equation.equationScript, variables)?.takeIf { it.isFinite() && it >= 0.0 }
        return BesoinCalcule(equation, nutriment, valeur, manquantes)
    }

    /**
     * Énergie qu'une variable absente empêche de calculer, une entrée par équation : poids métabolique et
     * besoin d'entretien d'un référentiel général, énergie complémentaire d'un référentiel de maladie
     * (dont les équations peuvent aussi citer la ration). [entretien] : ce référentiel donne le besoin
     * d'entretien, ce que fait aussi un référentiel de maladie quand la consultation n'en a pas de général :
     * ses deux sortes d'équations sont alors vérifiées. [poidsMetaboliqueConnu] faux : le référentiel général
     * ne le donne pas, une énergie complémentaire qui le cite n'est donc pas connue.
     */
    fun energieNonCalculee(
        reference: ReferenceEv,
        poids: Double?,
        variablesSupp: List<SupplementalvariableP>,
        entretien: Boolean = !reference.maladie,
        poidsMetaboliqueConnu: Boolean = true
    ): List<BesoinCalcule> {
        if (poids == null || poids <= 0.0) return emptyList()
        // Le poids métabolique vient de son équation : elle est vérifiée à part
        val connues = variables(poids, reference.equationBW?.let { 1.0 }, null, variablesSupp).keys
        val besoin =
            if (!entretien) emptyList()
            else listOfNotNull(reference.equationBW, reference.equationBEE)
                .map { it to CalculMetabolique.variablesManquantes(it.equationScript, connues) }
        val complement =
            if (!reference.maladie) emptyList()
            else reference.equationsNut.filter { it.kind == EquationKind.ENERCOMP }.map { eq ->
                val poidsMetaboliqueCite =
                    if (poidsMetaboliqueConnu) emptyList()
                    else CalculMetabolique.variablesManquantes(eq.equationScript, emptySet())
                        .filter { VariableKind.parNom(it) == VariableKind.MW }
                eq to variablesManquantesComplement(eq.equationScript, connues) + poidsMetaboliqueCite
            }
        // Rien ne manque mais l'équation ne rend rien : valeurs hors de son domaine (poulain au poids adulte) ou
        // formule fausse
        val sansResultat = reference.equationBEE?.takeIf { eq ->
            entretien && eq.equationScript.isNotBlank() && besoin.all { it.second.isEmpty() } &&
                CalculMetabolique.besoinEnergetiqueStandard(poids, reference, variablesSupp) == null
        }
        return (besoin + complement).filter { (_, manquantes) -> manquantes.isNotEmpty() }
            .map { (eq, manquantes) -> BesoinCalcule(eq, NutrientMain.ENERGIE, null, manquantes) } +
            listOfNotNull(sansResultat).map { BesoinCalcule(it, NutrientMain.ENERGIE, null) }
    }

    /** Variables manquantes d'une équation d'énergie complémentaire : le besoin et la ration y sont connus. */
    fun variablesManquantesComplement(equationScript: String, connues: Set<String>): List<String> =
        CalculMetabolique.variablesManquantes(equationScript, connues).filter {
            VariableKind.parNom(it) !in calculees && !VariablesEquation.estNutriment(it)
        }

    /** Ce qu'une équation de besoin peut citer : l'animal, jamais la ration. */
    fun variables(
        poids: Double?,
        poidsMetabolique: Double?,
        besoinStandard: Double?,
        variablesSupp: List<SupplementalvariableP>
    ): Map<String, Double> = buildMap {
        fun ajouter(variable: VariableKind, valeur: Double?) {
            if (valeur == null || !valeur.isFinite()) return
            put(variable.label, valeur)
            put(variable.variable, valeur)
        }
        variablesSupp.forEach { sv -> sv.variable?.let { ajouter(it, sv.varue) } }
        // Après la saisie : une variable calculée par l'application n'est jamais remplacée
        calculees.forEach { remove(it.label); remove(it.variable) }
        ajouter(VariableKind.BW, poids?.takeIf { it > 0.0 })
        ajouter(VariableKind.MW, poidsMetabolique)
        ajouter(VariableKind.BEE, besoinStandard)
    }
}

/**
 * Référentiel vu par un animal : copie dont les besoins calculés remplacent les seuils saisis du même
 * nutriment et du même niveau, pour que l'analyse, les graphiques, l'ajustement et les documents lisent
 * tous le même seuil. Un besoin non calculé laisse le seuil saisi et reste dans
 * [ReferenceEv.besoinsCalcules]. Plusieurs équations pour un nutriment : la plus exigeante. [entretien] :
 * voir [BesoinsCalcules.energieNonCalculee].
 *
 * Toujours partir du référentiel de la base, et ne jamais enregistrer la copie. Sans équation de
 * besoin et avec une énergie calculable, le référentiel lui-même est rendu.
 */
fun ReferenceEv.avecBesoinsCalcules(
    poids: Double?,
    poidsMetabolique: Double?,
    besoinStandard: Double?,
    variablesSupp: List<SupplementalvariableP> = emptyList(),
    entretien: Boolean = !maladie
): ReferenceEv {
    val besoins = BesoinsCalcules.equations(this).mapNotNull {
        BesoinsCalcules.evaluer(it, poids, poidsMetabolique, besoinStandard, variablesSupp)
    } + BesoinsCalcules.energieNonCalculee(this, poids, variablesSupp, entretien, poidsMetabolique != null)
    if (besoins.isEmpty()) return this
    val vue = deepCopy()
    vue.besoinsCalcules = besoins
    besoins.groupBy { it.nutriment to BesoinsCalcules.niveau(this, it.equation) }.forEach { (cle, calcules) ->
        val (nutriment, niveau) = cle
        val retenu = BesoinsCalcules.retenu(calcules, niveau) ?: return@forEach
        vue.definirNutriment(
            valeur = retenu.valeur ?: return@forEach,
            nutrient = nutriment,
            niveauRef = niveau,
            uniteReq = if (estNutrimentAnalysisRatio(nutriment)) UnitReqEnum.RATIO else UnitReqEnum.ABSOLUTE,
            biblio = retenu.equation.bib
        )
    }
    return vue
}

/** Besoins que l'équation n'a pas pu donner, dans l'ordre du référentiel, puis l'énergie. */
fun ReferenceEv.besoinsNonCalcules(): List<BesoinCalcule> = besoinsCalcules.filter { it.valeur == null }

/**
 * Besoins non calculés de plusieurs référentiels et ce qui leur manque, en une phrase par cause, puis les seuils que
 * cette version ne sait pas lire ; null si rien ne manque.
 */
fun List<ReferenceEv>.texteBesoinsNonCalcules(): String? =
    (listOfNotNull(texteBesoins(flatMap { it.besoinsNonCalcules() })) + mapNotNull { it.texteSeuilsNonReconnus() })
        .takeIf { it.isNotEmpty() }?.joinToString(" ")

/** Seuils écrits par une version plus récente, laissés hors de l'analyse ; null si aucun. */
fun ReferenceEv.texteSeuilsNonReconnus(): String? {
    if (seuilsNonReconnus.isEmpty()) return null
    val nutriments = seuilsNonReconnus
        .map { nutrimentDuFichier(it.nutrientCode)?.let(::nomTraduitNutriment) ?: it.nutrientCode }.distinct()
    return translate("reference.seuilsNonReconnus", nom, nutriments.joinToString())
}

/** Même texte pour la seule énergie d'un référentiel ; null si rien ne lui manque. */
fun ReferenceEv.texteEnergieNonCalculee(poids: Double, variablesSupp: List<SupplementalvariableP>): String? =
    listOf(this).texteEnergieNonCalculee(poids, variablesSupp)

fun List<ReferenceEv>.texteEnergieNonCalculee(poids: Double, variablesSupp: List<SupplementalvariableP>): String? =
    texteBesoins(flatMap { BesoinsCalcules.energieNonCalculee(it, poids, variablesSupp) })

/**
 * Même texte pour un outil sans consultation (exploration, fabrication), hors énergie : le poids vient de la
 * grille, [variablesSupp] de la saisie.
 */
fun texteBesoinsSansAnimal(references: List<ReferenceEv>, variablesSupp: List<SupplementalvariableP>): String? =
    texteBesoins(
        references.flatMap(BesoinsCalcules::equations).mapNotNull { eq ->
            // Valeurs quelconques : seule compte la liste des variables qui manquent
            BesoinsCalcules.evaluer(eq, 1.0, 1.0, 1.0, variablesSupp)?.takeIf { it.manquantes.isNotEmpty() }
        }
    )

/** Une phrase pour ce qui se saisit, une pour les équations fausses, une pour l'énergie d'entretien absente. */
private fun texteBesoins(besoins: List<BesoinCalcule>): String? {
    if (besoins.isEmpty()) return null
    // BE ne se calcule qu'avec la ration : une équation de besoin qui le cite est à corriger
    fun variable(nom: String) = VariableKind.parNom(nom)?.takeIf { it != VariableKind.BE }
    fun noms(liste: List<BesoinCalcule>) = liste.map { nomTraduitNutriment(it.nutriment) }.distinct().joinToString()
    val (aSaisir, aCorriger) =
        besoins.partition { b -> b.manquantes.isNotEmpty() && b.manquantes.all { variable(it) != null } }
    return buildList {
        if (aSaisir.isNotEmpty()) {
            val citees = aSaisir.flatMap { it.manquantes }.mapNotNull(::variable).distinct()
            // Un besoin d'entretien absent vient d'une autre variable absente : nommer celle qui se saisit
            val manquantes = citees.filter { it !in BesoinsCalcules.calculees }.ifEmpty { citees }
                .joinToString { translate("variable.nom.${it.name}") }
            add(translate("besoins.nonCalcules.variables", noms(aSaisir), manquantes))
        }
        if (aCorriger.isNotEmpty()) {
            val equations = aCorriger.map { it.equation.name }.distinct().joinToString()
            add(translate("besoins.nonCalcules.equations", noms(aCorriger), equations))
        }
        // Sans besoin d'entretien, plus aucun seuil pour 1000 kcal : le lecteur doit savoir pourquoi
        if (besoins.any { it.nutriment == NutrientMain.ENERGIE && it.equation.kind != EquationKind.ENERCOMP }) {
            add(translate("besoins.nonCalcules.energie"))
        }
    }.joinToString(" ")
}

/** Équation d'où vient ce seuil ; null s'il est saisi. */
fun ReferenceEv.equationDuSeuil(nutriment: Nutrient, niveau: Reflevel): Equation? =
    BesoinsCalcules.retenu(
        besoinsCalcules.filter { it.nutriment == nutriment && BesoinsCalcules.niveau(this, it.equation) == niveau },
        niveau
    )?.equation
