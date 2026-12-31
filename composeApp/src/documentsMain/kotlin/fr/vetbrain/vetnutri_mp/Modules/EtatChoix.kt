package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.ui.graphics.ImageBitmap
import fr.vetbrain.vetnutri_mp.Data.estNutrimentAnalysisRatio
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.CurveP

/** Onglets de la fenêtre de choix. */
internal enum class OngletChoix { FIGURE, VALEUR, TABLEAU, GROUPES, ALIMENTS }

/** Ligne d'une liste où choisir plusieurs valeurs. */
internal data class ValeurProposee(val cle: String, val libelle: String)

/** Ce que la consultation choisie peut donner à un document : rien de vide n'est proposé. */
internal class ContenuDossier(
    val dossier: DossierConsultation,
    val valeurs: List<ValeurModule>,
    val figures: List<NomFigure>,
    val tableaux: List<NomTableau>,
    /** Valeurs qui se suivent d'une consultation à l'autre. */
    val suivies: List<ValeurModule>,
    val nutriments: List<ValeurProposee>,
    /** Courbes de croissance qui conviennent à l'animal ; vide pour un adulte. */
    val courbes: List<CurveP> = dossier.courbesPossibles
)

/** Ce que montre le cadre d'aperçu. */
internal sealed interface Apercu {
    data object Attente : Apercu
    data class Message(val texte: String) : Apercu

    /** [donnees] : les mêmes valeurs en tableau, pour un logiciel de calcul ; null s'il n'y en a pas. */
    data class Image(val image: ImageBitmap, val figure: FigureModule, val donnees: TableauModule? = null) : Apercu
    data class Tableau(val tableau: TableauModule, val donnees: TableauModule? = null) : Apercu
    data class Texte(val texte: String, val valeur: Double? = null) : Apercu
}

/** Tout ce que montre la fenêtre de choix. */
internal data class EtatChoix(
    val mode: ModeChoix,
    val largeur: Double,
    val recherche: String = "",
    /** Animaux qui ont une consultation, les plus récemment vus d'abord ; null tant qu'ils ne sont pas lus. */
    val animaux: List<AnimalResume>? = null,
    val trouves: List<AnimalResume> = emptyList(),
    val animal: String? = null,
    val consultations: List<ConsultationResume> = emptyList(),
    /** Vide : toujours la dernière. */
    val consultation: String = "",
    val contenu: ContenuDossier? = null,
    val remplace: String = "",
    val onglet: OngletChoix = OngletChoix.FIGURE,
    val figure: NomFigure = NomFigure.POIDS,
    val ration: Int = 0,
    /** Cône et courbes de croissance ajoutés à la courbe de poids. */
    val poids: ReglagePoids = ReglagePoids(),
    val suivie: String? = null,
    val nutriments: List<String> = emptyList(),
    val rechercheValeur: String = "",
    val valeur: String? = null,
    val tableau: NomTableau = NomTableau.ALIMENTS,
    val comparaisons: List<Comparaison> = emptyList(),
    /** Clé vide : pas encore enregistrée. */
    val comparaison: Comparaison = COMPARAISON_VIDE,
    /** Groupe que l'on remplit ; au-delà du dernier : un nouveau. */
    val groupe: Int = 0,
    val tousLesTrouves: Boolean = false,
    val rechercheRation: String = "",
    /** Null tant que l'onglet des groupes n'a pas été ouvert. */
    val rations: List<RationResume>? = null,
    val valeursGroupes: List<String> = listOf("PROTEINE", "LIPIDE", "CAL"),
    val expression: Expression = Expression.DENSITE,
    val groupesEnTableau: Boolean = false,
    /** Null tant que l'onglet des aliments n'a pas été ouvert. */
    val analyses: List<AnalyseAliments>? = null,
    val analyse: AnalyseAliments? = null,
    val element: ElementAliments = ElementAliments.BARRES,
    /** Mesures choisies pour chaque élément ; absent : celles par défaut. */
    val mesures: Map<ElementAliments, List<String>> = emptyMap(),
    val matiereSeche: Boolean = false,
    val apercu: Apercu = Apercu.Attente,
    /** Ce que montre [apercu] : le [sujet] pour lequel il a été dessiné. */
    val sujetMontre: List<Any?>? = null,
    val erreur: String? = null
) {
    /** « ration2. » ; la première ration se nomme sans préfixe. */
    private val prefixe: String get() = if (ration == 0) "" else "ration${ration + 1}."

    /** [poids] sans les courbes de croissance que cet animal n'a pas : la case cochée resservira pour un autre. */
    val poidsMontre: ReglagePoids
        get() = poids.copy(croissance = poids.croissance && contenu?.courbes?.isNotEmpty() == true)

    val nomFigure: String
        get() = when {
            figure == NomFigure.POIDS ->
                if (poidsMontre.nom.isEmpty()) figure.cle else "${figure.cle}.${poidsMontre.nom}"
            figure == NomFigure.EVOLUTION -> "evolution.${suivie.orEmpty()}"
            figure.parRation && nutriments.isNotEmpty() -> prefixe + figure.cle + nutriments.joinToString("+", ".")
            figure.parRation -> prefixe + figure.cle
            else -> figure.cle
        }

    /** Valeurs du graphique choisi. */
    suspend fun donneesFigure(d: DossierConsultation): TableauModule? = when (figure) {
        NomFigure.POIDS -> if (poidsMontre.nom.isEmpty()) d.tableau(NomTableau.PESEES.cle)
        else d.donneesPoids(poidsMontre)
        NomFigure.COUVERTURE -> d.tableau(prefixe + NomTableau.APPORTS.cle)
        NomFigure.ENERGIE -> d.tableau(NomTableau.ENERGIE.cle)
        else -> null
    }

    val nomTableau: String get() = (if (tableau.parRation) prefixe else "") + tableau.cle

    /**
     * « PROTEINE » devient « PROTEINE.densite » ; une valeur de la ration ou un rapport ne s'exprime que d'une façon.
     */
    fun valeursComparees(): String = valeursGroupes.joinToString("+") { cle ->
        val simple = expression == Expression.JOUR || ValeurBilan.entries.any { it.cle == cle } ||
            tousLesNutriments().firstOrNull { it.label == cle }?.let { estNutrimentAnalysisRatio(it) } == true
        if (simple) cle else "$cle.${expression.cle}"
    }

    val nomAliments: NomAliments?
        get() = analyse?.let {
            if (element.mesures.last == 0) NomAliments(it.cle, element, emptyList(), false)
            else NomAliments(it.cle, element, mesures[element] ?: element.parDefaut, matiereSeche)
        }

    val valeursProposees: List<ValeurModule>
        get() {
            val mots = Recherche.mots(rechercheValeur)
            return contenu?.valeurs.orEmpty().filter {
                (if (prefixe.isEmpty()) !PAR_RATION.containsMatchIn(it.cle) else it.cle.startsWith(prefixe)) &&
                    Recherche.correspond(mots, Recherche.indexer(it.cle, it.description))
            }
        }

    val rationsProposees: List<RationResume>
        get() {
            val mots = Recherche.mots(rechercheRation)
            val animaux = if (tousLesTrouves) trouves.mapTo(HashSet()) { it.id } else setOfNotNull(animal)
            return rations.orEmpty().filter {
                it.animalId in animaux && Recherche.correspond(mots, Recherche.indexer(it.nom, it.animal, it.aliments))
            }
        }

    /** Tout ce dont dépend le dessin, sans la largeur ni la clé d'une comparaison. */
    val sujet: List<Any?>
        get() = when (onglet) {
            OngletChoix.FIGURE -> listOf(onglet, contenu, nomFigure)
            OngletChoix.VALEUR -> listOf(onglet, contenu, valeur)
            OngletChoix.TABLEAU -> listOf(onglet, contenu, nomTableau)
            OngletChoix.GROUPES -> listOf(onglet, comparaison.copy(cle = ""), valeursComparees(), groupesEnTableau)
            OngletChoix.ALIMENTS -> listOf(onglet, analyse, nomAliments)
        }

    /**
     * Faux entre un clic et le dessin qui suit : l'aperçu est encore celui d'avant, à ne pas copier sous le nouveau
     * nom.
     */
    val aJour: Boolean get() = sujet == sujetMontre

    /** Ce que la fenêtre rendra ; null tant que rien n'est à insérer. */
    val choix: Choix?
        get() {
            if (mode == ModeChoix.ANIMAL) {
                return if (contenu == null) null else animal?.let { Choix.Animal(it, consultation, remplace) }
            }
            if (!aJour) return null
            val dessine = apercu is Apercu.Image || apercu is Apercu.Tableau
            return when (onglet) {
                OngletChoix.FIGURE -> if (apercu is Apercu.Image) elementLu(Genre.FIGURE, nomFigure, largeur) else null
                OngletChoix.VALEUR -> valeur?.let { elementLu(Genre.VALEUR, it) }
                OngletChoix.TABLEAU -> if (apercu is Apercu.Tableau) elementLu(Genre.TABLEAU, nomTableau) else null
                OngletChoix.GROUPES -> if (comparaison.cle.isEmpty() || !dessine) null else Choix.Libre(
                    if (groupesEnTableau) Genre.TABLEAU else Genre.FIGURE,
                    "groupes.${comparaison.cle}.${valeursComparees()}", largeur
                )
                OngletChoix.ALIMENTS -> nomAliments?.takeIf { dessine }
                    ?.let { Choix.Libre(element.genre, it.toString(), largeur) }
            }
        }

    /** Élément de la consultation choisie ; null tant qu'elle n'est pas lue. */
    private fun elementLu(genre: Genre, nom: String, largeur: Double = 0.0): Choix? =
        if (contenu == null) null else animal?.let { Choix.Element(it, consultation, genre, nom, largeur) }

    private companion object {
        val PAR_RATION = Regex("""^ration\d+\.""")
    }
}

/** Comparaison que l'on commence. */
internal val COMPARAISON_VIDE = Comparaison("", "", emptyList())
