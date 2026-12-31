package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Components.AlimentsAffiches
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.CalculMetabolique
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.EquationsMemorisees
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.VariablesEtape
import fr.vetbrain.vetnutri_mp.Data.avecBesoinsCalcules
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.NutrientAnalysis
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.uniteLisible
import fr.vetbrain.vetnutri_mp.View.AlimentAnalyseData
import fr.vetbrain.vetnutri_mp.View.ApportsAuBesoin
import fr.vetbrain.vetnutri_mp.View.NUTRIMENT_OPTIONS
import fr.vetbrain.vetnutri_mp.View.analyserAliments
import fr.vetbrain.vetnutri_mp.View.apportsAuxBesoins
import fr.vetbrain.vetnutri_mp.View.baseAliments
import fr.vetbrain.vetnutri_mp.View.graphLabel
import fr.vetbrain.vetnutri_mp.View.nutrimentDeCle
import fr.vetbrain.vetnutri_mp.View.rationsParmiLesAliments
import fr.vetbrain.vetnutri_mp.View.valeurNutriment
import kotlinx.serialization.Serializable

/**
 * Analyse d'aliments gardée pour les documents : des identifiants et des réglages, les valeurs se relisent dans la
 * base.
 */
@Serializable
internal data class AnalyseAliments(
    override val cle: String, override val nom: String,
    val aliments: List<String>,
    /** Second groupe, que les boîtes à moustaches comparent au premier ; vide : pas de comparaison. */
    val groupeB: List<String> = emptyList(), val nomA: String = "", val nomB: String = "",
    /** Référentiel dont les équations complètent les teneurs, et qui fixe les besoins. */
    val reference: String = "",
    /** Consultation dont les rations se placent parmi les aliments, et dont l'animal a les besoins. */
    val consultation: String = "",
    /** Rations de cette consultation qui ne sont pas montrées. */
    val retirees: List<String> = emptyList(),
    /** Part du besoin couverte : besoins pris au minimum plutôt qu'à l'optimum, et multiplicateur. */
    val auMinimum: Boolean = false, val coefficient: Double = 1.0
) : Enregistre {
    /** Mêmes aliments et mêmes réglages, quel que soit le nom. */
    fun memeContenu(autre: AnalyseAliments): Boolean = copy(cle = autre.cle, nom = autre.nom) == autre
}

/** Ce qu'un document montre d'une analyse d'aliments ; [mesures] : combien il en prend. */
internal enum class ElementAliments(
    val cle: String, val genre: Genre, val mesures: IntRange, val parDefaut: List<String> = emptyList()
) {
    BARRES("barres", Genre.FIGURE, 1..1, listOf("densite")),
    NUAGE("nuage", Genre.FIGURE, 2..2, listOf("energieProteines", "energieLipides")),
    BOITES("boites", Genre.FIGURE, 1..VALEURS_MAX, listOf("densite", "PROTEINE", "LIPIDE", "ENA", "PHOS", "CAL")),
    BESOINS("besoins", Genre.FIGURE, 0..0),
    COMPOSITION(
        "composition", Genre.TABLEAU, 1..COLONNES_COMPOSITION,
        listOf("densite", "PROTEINE", "LIPIDE", "ENA", "CELLULOSE", "CENDRE", "CAL", "PHOS")
    ),
    BOITES_TABLEAU("boites", Genre.TABLEAU, BOITES.mesures, BOITES.parDefaut),
    BESOINS_TABLEAU("besoins", Genre.TABLEAU, 0..0);

    val libelle: String get() = translate("documents.aliments.element.${name.lowercase()}")
}

/**
 * « analyse.croquettes.nuage.PROTEINE+LIPIDE.ms » : analyse, élément, mesures, et « ms » pour 100 g de matière sèche.
 */
internal data class NomAliments(
    val cle: String, val element: ElementAliments, val mesures: List<String> = emptyList(),
    val matiereSeche: Boolean = false
) {
    override fun toString(): String =
        listOfNotNull(
            ANALYSE, cle, element.cle, mesures.joinToString("+").ifEmpty { null }, "ms".takeIf { matiereSeche }
        ).joinToString(".")

    companion object {
        /** Tient lieu de code d'animal, comme « groupes ». */
        const val ANALYSE = "analyse"

        /** Null pour un nom qui ne désigne pas une analyse d'aliments. */
        fun lire(nom: String, genre: Genre): NomAliments? {
            val parties = nom.split('.')
            if (!parties[0].equals(ANALYSE, ignoreCase = true) || parties.size < 2) return null
            val possibles = ElementAliments.entries.filter { it.genre == genre }
            val element = possibles.firstOrNull { it.cle.equals(parties.getOrNull(2), ignoreCase = true) }
                ?: throw ErreurModule(
                    translate("documents.erreur.elementAliments", nom, possibles.joinToString(", ") { it.cle })
                )
            val reste = parties.drop(3)
            val seche = reste.lastOrNull().equals("ms", ignoreCase = true)
            val mesures = reste.dropLast(if (seche) 1 else 0).joinToString(".").split('+').map { it.trim() }
                .filter { it.isNotEmpty() }
            return NomAliments(parties[1], element, mesures, seche)
        }
    }
}

/** Grandeur qui se compare d'un aliment à l'autre. [unite] vide : un rapport. */
internal class MesureAliment(
    val cle: String, val libelle: String, private val unite: String, private val selonLaBase: Boolean,
    val lire: suspend LectureAliments.(AlimentAnalyseData) -> Double?
) {
    fun unite(matiereSeche: Boolean): String = when {
        cle == DENSITE ->
            translate(if (matiereSeche) "graphAliments.unit.kcalPer100gDm" else "graphAliments.unit.kcalPer100g")
        selonLaBase -> unite + baseAliments(matiereSeche)
        else -> unite
    }

    fun intitule(matiereSeche: Boolean): String =
        unite(matiereSeche).let { if (it.isEmpty()) libelle else "$libelle ($it)" }

    companion object {
        private const val DENSITE = "densite"

        private fun rapport(r: NutrientAnalysis, haut: Nutrient, bas: Nutrient) =
            MesureAliment(r.label, nomTraduitNutriment(r), "", false) { a ->
                nutriment(a, bas)?.takeIf { it > 0 }?.let { b -> nutriment(a, haut)?.takeIf { it > 0 }?.div(b) }
            }

        fun toutes(): List<MesureAliment> = listOf(
            MesureAliment(DENSITE, translate("documents.groupes.valeur.densite"), "", true) { a ->
                a.densiteEnergetique.takeIf { it > 0 }
            },
            MesureAliment("energieProteines", translate("documents.aliments.energieProteines"), "%", false) { a ->
                a.pourcentageProteines.takeIf { a.densiteEnergetique > 0 }
            },
            MesureAliment("energieLipides", translate("documents.aliments.energieLipides"), "%", false) { a ->
                a.pourcentageLipides.takeIf { a.densiteEnergetique > 0 }
            }
        ) + NUTRIMENT_OPTIONS.mapNotNull { o ->
            val n = nutrimentDeCle(o.key)?.takeIf { it != NutrientMain.ENERGIE } ?: return@mapNotNull null
            MesureAliment(n.label, nomTraduitNutriment(n), uniteLisible(o.unit), true) { a -> nutriment(a, n) }
        } + listOf(
            rapport(NutrientAnalysis.PCa, NutrientMacro.CAL, NutrientMacro.PHOS),
            rapport(NutrientAnalysis.PhosphProt, NutrientMain.PROTEINE, NutrientMacro.PHOS)
        )

        /** Mesures d'un élément ; celles par défaut s'il n'en nomme pas. */
        fun lire(element: ElementAliments, cles: List<String>): List<MesureAliment> {
            if (element.mesures.last == 0) return emptyList()
            val toutes = toutes()
            val lues = cles.ifEmpty { element.parDefaut }.map { cle ->
                toutes.firstOrNull { it.cle.equals(cle, ignoreCase = true) }
                    ?: throw ErreurModule(
                        translate("documents.erreur.valeurInconnue", cle) + suggestion(cle, toutes.map { it.cle })
                    )
            }.distinctBy { it.cle }
            if (lues.size !in element.mesures) throw ErreurModule(
                if (element.mesures.first == element.mesures.last) translate(
                    "documents.erreur.nombreDeMesures", element.cle, element.mesures.first.toString()
                )
                else translate("documents.erreur.tropDeValeurs", VALEURS_MAX.toString())
            )
            return lues
        }
    }
}

/** Ce qu'il faut pour lire une teneur comme l'analyse graphique des aliments. */
internal class LectureAliments(
    val reference: ReferenceEv?, val equations: EquationsMemorisees, val matiereSeche: Boolean
) {
    suspend fun nutriment(a: AlimentAnalyseData, n: Nutrient): Double? =
        a.valeurNutriment(n, reference, equations, matiereSeche)
}

/**
 * Couleur et marque d'un point. L'humidité à partir de laquelle un aliment est humide est celle de l'analyse graphique.
 */
internal enum class NatureAliment(val cle: String) {
    SEC("sec"), HUMIDE("humide"), ACTUELLE("actuelle"), PROPOSEE("proposee");

    companion object {
        fun de(a: AlimentAnalyseData): NatureAliment = when (a.rationActual) {
            true -> ACTUELLE
            false -> PROPOSEE
            null -> if ((a.aliment.getNutrient(NutrientMain.HUMIDITE) ?: 0.0) < 20.0) SEC else HUMIDE
        }
    }
}

/** Aliment ou ration d'une analyse, sous le [repere] que portent les graphiques et les tableaux. */
internal class AlimentPlace(val donnees: AlimentAnalyseData, val repere: String) {
    val nature = NatureAliment.de(donnees)
    val nom: String = donnees.aliment.nom.orEmpty().let {
        if (donnees.isRationSum) it.removePrefix("Σ").trim() else it
    }.ifBlank { translate("commun.sansNom") }
    val marque: String = donnees.aliment.brand.orEmpty().takeIf { donnees.rationActual == null }.orEmpty()
    val nomComplet: String get() = if (marque.isBlank() || marque in nom) nom else "$nom, $marque"
}

/** Aliments et rations d'une analyse, prêts à être montrés ; [notes] : ce qui manque. */
internal class DonneesAliments(
    val analyse: AnalyseAliments,
    val lecture: LectureAliments,
    val aliments: List<AlimentPlace>,
    val groupeB: List<AlimentPlace>,
    val rations: List<AlimentPlace>,
    private val consultation: ConsultationEv?,
    val notes: List<String>
) {
    val base: String get() =
        translate(if (lecture.matiereSeche) "documents.aliments.pour100gMs" else "documents.aliments.pour1000kcal")
    val nomA: String get() = analyse.nomA.ifBlank {
        translate(if (groupeB.isEmpty()) "documents.aliments.lesAliments" else "documents.aliments.groupeA")
    }
    val nomB: String get() = analyse.nomB.ifBlank { translate("documents.aliments.groupeB") }

    /** Une valeur par élément ; null si elle n'est pas connue. */
    suspend fun lire(m: MesureAliment, places: List<AlimentPlace>): List<Pair<AlimentPlace, Double?>> =
        places.map { p -> p to m.lire(lecture, p.donnees)?.takeIf { it.isFinite() } }

    /**
     * Part du besoin d'entretien que chaque aliment couvre à lui seul ; vide sans référentiel, sans poids ou sans
     * besoin calculable.
     */
    suspend fun besoins(): List<ApportsAuBesoin> {
        val reference = lecture.reference ?: return emptyList()
        val vue = consultation?.let { VariablesEtape.consultationPourEtape(it, null) } ?: return emptyList()
        val poids = vue.effectiveWeight ?: return emptyList()
        val bee = CalculMetabolique.besoinEnergetiqueStandard(poids, reference, vue.suppVarp)
        val mw = CalculMetabolique.poidsMetabolique(poids, reference, vue.suppVarp)
        return apportsAuxBesoins(
            aliments.map { it.donnees }, reference.avecBesoinsCalcules(poids, mw, bee, vue.suppVarp), lecture.equations,
            bee, poids, mw, analyse.auMinimum
        )
    }

    /** Boîtes à moustaches : un groupe, ou les deux que l'analyse compare. */
    suspend fun groupes(mesures: List<MesureAliment>): DonneesGroupes {
        val groupes = listOf(aliments, groupeB).filter { it.isNotEmpty() }
        val panneaux = mesures.map { m ->
            PanneauGroupes(m.libelle, m.unite(lecture.matiereSeche), groupes.flatMapIndexed { g, places ->
                // Comme l'écran : une teneur nulle n'a pas été renseignée, sauf celles que tout aliment déclare
                val declaree = m.cle == NutrientMain.PROTEINE.label || m.cle == NutrientMain.LIPIDE.label
                lire(m, places).mapNotNull { (p, v) ->
                    v?.takeIf { it > 0 || declaree }?.let { DonneeGroupe(g, it, true, listOf(p.nom, p.marque)) }
                }
            })
        }
        return DonneesGroupes(
            analyse.nom, listOf(nomA, nomB).take(groupes.size), panneaux.filter { it.donnees.isNotEmpty() },
            notes + listOfNotNull(noteSansDonnee(panneaux.filter { it.donnees.isEmpty() }.map { it.description })),
            Compares.ALIMENTS
        )
    }
}

/** Analyse à enregistrer pour ce que montre l'écran ; [cle] et [nom] restent à donner. */
internal fun AlimentsAffiches.analyse(): AnalyseAliments =
    AnalyseAliments(
        "", "", aliments, groupeB, nomA.trim(), nomB.trim(), reference.orEmpty(), consultation.orEmpty(),
        rationsMasquees, auMinimum, coefficient
    )

/** Ce que l'onglet de l'écran montre, avec les mêmes mesures sur les mêmes axes. */
internal fun AlimentsAffiches.element(): Pair<ElementAliments, List<String>> {
    val choisis = nutriments.mapNotNull { nutrimentDeCle(it)?.label }
    return when (onglet) {
        "protein_lipid" -> ElementAliments.NUAGE to ElementAliments.NUAGE.parDefaut
        "phosphore_protein" -> ElementAliments.NUAGE to listOf("PHOS", "PROTEINE")
        "calcium_phosphore" -> ElementAliments.NUAGE to listOf("PHOS", "CAL")
        "nutriments_perso" ->
            if (choisis.size > 1) ElementAliments.NUAGE to choisis.take(2)
            else ElementAliments.BARRES to choisis.ifEmpty { ElementAliments.BARRES.parDefaut }
        "comparaison" ->
            ElementAliments.BOITES to (ElementAliments.BOITES.parDefaut + choisis).distinct().take(VALEURS_MAX)
        "heatmap" -> ElementAliments.BESOINS to emptyList()
        "analyse_detaillee" -> ElementAliments.COMPOSITION to ElementAliments.COMPOSITION.parDefaut
        else -> ElementAliments.BARRES to ElementAliments.BARRES.parDefaut
    }
}

/** Aliments de l'analyse, relus dans la base ; du plus au moins énergétique, comme à l'écran. */
internal suspend fun SourceModules.donneesAliments(analyse: AnalyseAliments, matiereSeche: Boolean): DonneesAliments {
    val lus: Map<String, AlimentEv> = depots.aliments.getFoodsByUuids((analyse.aliments + analyse.groupeB).distinct())
    val reference = analyse.reference.takeIf { it.isNotEmpty() }?.let { reference(it) }
    val equations = EquationsMemorisees(depots.equations)
    suspend fun places(ids: List<String>, prefixe: String) =
        analyserAliments(ids.mapNotNull { lus[it] }, reference, equations, matiereSeche)
            .map { AlimentPlace(it, prefixe + it.graphLabel) }
    val aliments = places(analyse.aliments, "")
    if (aliments.isEmpty()) throw ErreurModule(translate("documents.erreur.analyseSansAliment"))
    val consultation =
        analyse.consultation.takeIf { it.isNotEmpty() }?.let { depots.consultations.getConsultationById(it) }
    val rations = consultation?.let { rationsParmiLesAliments(it, reference, equations, matiereSeche) }.orEmpty()
        .filter { it.aliment.uuid !in analyse.retirees }.map { AlimentPlace(it, it.graphLabel) }
    val absents = (analyse.aliments + analyse.groupeB).distinct().count { it !in lus }
    return DonneesAliments(
        analyse, LectureAliments(reference, equations, matiereSeche), aliments, places(analyse.groupeB, "B"), rations,
        consultation,
        listOfNotNull(translate("documents.aliments.noteAbsents", absents.toString()).takeIf { absents > 0 })
    )
}

/** Tableau nommé ; null s'il n'y a rien à montrer. */
internal suspend fun DonneesAliments.tableau(nom: NomAliments): TableauModule? = when (nom.element) {
    ElementAliments.COMPOSITION -> composition(MesureAliment.lire(nom.element, nom.mesures))
    ElementAliments.BOITES_TABLEAU -> groupes(MesureAliment.lire(nom.element, nom.mesures)).tableau()
    ElementAliments.BESOINS_TABLEAU -> tableauDesBesoins()
    else -> null
}

/** Une ligne par aliment : son numéro dans les graphiques, son nom et ses teneurs. */
private suspend fun DonneesAliments.composition(mesures: List<MesureAliment>): TableauModule {
    val parties = listOf(
        nomA to aliments, nomB to groupeB, translate("documents.aliments.rations") to rations
    ).filter { it.second.isNotEmpty() }
    val colonnes = mesures.associateWith { m -> parties.flatMap { it.second }.let { lire(m, it) }.toMap() }
    // La base est dite une fois dans le titre : les en-têtes restent courts
    fun unite(m: MesureAliment) = m.unite(lecture.matiereSeche).removeSuffix(baseAliments(lecture.matiereSeche))
    return TableauModule(
        "${analyse.nom}, $base",
        listOf(colonneAliments("numero"), colonneAliments("aliment")) +
            mesures.map { m -> Colonne(unite(m).let { if (it.isEmpty()) m.libelle else "${m.libelle}\n($it)" }, true) },
        parties.flatMap { (groupe, places) ->
            places.map { p ->
                LigneTableau(
                    listOf(p.repere, p.nomComplet) + mesures.map { m -> ou(colonnes.getValue(m)[p]) },
                    groupe.takeIf { parties.size > 1 }
                )
            }
        },
        notes
    )
}

/** Valeurs d'un élément sans arrondi, sous la forme qu'un logiciel de calcul attend. */
internal suspend fun DonneesAliments.brutes(nom: NomAliments): TableauModule? = when (nom.element) {
    ElementAliments.BOITES,
    ElementAliments.BOITES_TABLEAU -> groupes(MesureAliment.lire(nom.element, nom.mesures)).brutes()
    ElementAliments.BESOINS, ElementAliments.BESOINS_TABLEAU -> besoinsBruts()
    else -> teneursBrutes(MesureAliment.lire(nom.element, nom.mesures))
}

private suspend fun DonneesAliments.teneursBrutes(mesures: List<MesureAliment>): TableauModule {
    val places = aliments + groupeB + rations
    val colonnes = mesures.map { m -> lire(m, places).toMap() }
    return TableauModule(
        "${analyse.nom}, $base",
        listOf("numero", "aliment", "marque", "nature").map { colonneAliments(it) } +
            mesures.map { Colonne(it.intitule(lecture.matiereSeche), true) },
        places.map { p ->
            LigneTableau(
                listOf(p.repere, p.nom, p.marque, translate("documents.aliments.nature.${p.nature.cle}")) +
                    colonnes.map { it[p]?.toString() ?: ABSENT }
            )
        },
        notes
    )
}

/** Une ligne par nutriment et par aliment. */
private suspend fun DonneesAliments.besoinsBruts(): TableauModule? {
    val besoins = besoins().ifEmpty { return null }
    return TableauModule(
        titreDesBesoins,
        listOf(
            colonneAliments("nutriment"), colonneDuBesoin(), Colonne(translate("documents.copie.colonne.unite")),
            colonneAliments("numero"), colonneAliments("aliment"), Colonne("%", true)
        ),
        besoins.flatMap { b ->
            val besoin = listOf(
                nomTraduitNutriment(b.nutriment), b.seuil?.first?.toString() ?: ABSENT, b.seuil?.second.orEmpty()
            )
            aliments.map { p -> LigneTableau(besoin + listOf(p.repere, p.nom, part(b, p)?.toString() ?: ABSENT)) }
        },
        notesDesBesoins() + notes
    )
}

private fun colonneAliments(cle: String) = Colonne(translate("documents.aliments.$cle"))

private fun colonneDuBesoin() = Colonne(translate("documents.aliments.besoin") + "\n/1000 kcal", true)

private val DonneesAliments.titreDesBesoins: String
    get() = "${analyse.nom}${deuxPoints()} $sousTitreDesBesoins"

/** « Couverture des besoins, référentiel ». */
internal val DonneesAliments.sousTitreDesBesoins: String
    get() = listOfNotNull(translate("documents.aliments.element.besoins"), lecture.reference?.nom).joinToString(", ")

/** Ce que veulent dire les pourcentages. */
internal fun DonneesAliments.notesDesBesoins(): List<String> = listOfNotNull(
    translate(if (analyse.auMinimum) "documents.aliments.noteMinimum" else "documents.aliments.noteOptimum"),
    translate("documents.aliments.noteCoefficient", nombre(analyse.coefficient, zeros = false))
        .takeIf { analyse.coefficient != 1.0 }
)

private suspend fun DonneesAliments.tableauDesBesoins(): TableauModule? {
    val montres = aliments.take(ALIMENTS_PAR_TABLEAU)
    val (besoins, sansTeneur) = besoinsConnus(montres) ?: return null
    return TableauModule(
        titreDesBesoins,
        listOf(colonneAliments("nutriment"), colonneDuBesoin()) + montres.map { Colonne(it.repere, true) },
        besoins.map { b ->
            val besoin = b.seuil?.let { (v, unite) -> avecUnite(nombre(v), unite) } ?: ABSENT
            LigneTableau(
                listOf(nomTraduitNutriment(b.nutriment), besoin) +
                    montres.map { p -> part(b, p)?.let { pour100(it) } ?: ABSENT }
            )
        },
        notesDesBesoins() + montres.joinToString(" ; ") { "${it.repere} ${it.nomComplet}" } +
            noteDesPremiers(montres.size) + sansTeneur + notes
    )
}

/**
 * Besoins dont au moins un aliment de [montres] donne la teneur, et la note qui dit combien n'y sont pas ; null sans
 * besoin.
 */
internal suspend fun DonneesAliments.besoinsConnus(
    montres: List<AlimentPlace>
): Pair<List<ApportsAuBesoin>, List<String>>? {
    val tous = besoins()
    val connus = tous.filter { b -> montres.any { part(b, it) != null } }.ifEmpty { return null }
    val absents = tous.size - connus.size
    return connus to listOfNotNull(
        translate("documents.aliments.noteSansTeneur", absents.toString()).takeIf { absents > 0 }
    )
}

/** Besoin pour 1000 kcal et son unité ; l'écran l'écrit « 65.00 g ». */
private val ApportsAuBesoin.seuil: Pair<Double, String>?
    get() = besoin.substringBefore(' ').toDoubleOrNull()?.let { it to besoin.substringAfter(' ') }

/** Part du besoin (%) couverte par un aliment ; null sans donnée. */
internal fun DonneesAliments.part(b: ApportsAuBesoin, p: AlimentPlace): Double? =
    b.rapports[p.donnees.aliment.uuid]?.takeIf { it > 0 && it.isFinite() }?.let { it * 100 * analyse.coefficient }

/** Dit que seuls les [montres] premiers aliments sont montrés ; vide s'ils le sont tous. */
internal fun DonneesAliments.noteDesPremiers(montres: Int): List<String> =
    if (montres >= aliments.size) emptyList()
    else listOf(translate("documents.aliments.notePremiers", montres.toString(), aliments.size.toString()))

/** Colonnes de pourcentages qui tiennent sur une page. */
private const val ALIMENTS_PAR_TABLEAU = 12

/** Au-delà, les noms des aliments n'ont plus de place sur une page en hauteur. */
private const val COLONNES_COMPOSITION = 10
