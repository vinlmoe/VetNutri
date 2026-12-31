package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.datetime.LocalDate

/** Outil qui met graphiques, tableaux et valeurs dans Word, PowerPoint ou LaTeX. */
interface OutilDocuments {
    /** Faux : pas d'onglet Documents dans Paramètres. */
    val aDesReglages: Boolean get() = true

    /** Paramètres > Documents : modules à installer, documents LaTeX reliés. */
    @Composable
    fun Reglages()

    /** Fenêtre de choix quand elle s'ouvre dans l'application elle-même ; sur ordinateur, elle est à côté. */
    @Composable
    fun Fenetre() = Unit

    /** Ouvre la fenêtre de choix sur la fiche animal affichée, à ses tableaux ([enTableau]) ou à ses graphiques. */
    fun montrerAnimal(animal: String, consultation: String?, ration: String?, enTableau: Boolean)

    /** Ouvre la fenêtre de choix sur la courbe de poids, avec le cône et les courbes de croissance de l'écran. */
    fun montrerPoids(animal: String, consultation: String?, poids: PoidsAffiche)

    /** Ouvre la fenêtre de choix sur l'analyse graphique d'aliments que montre l'écran. */
    fun montrerAliments(aliments: AlimentsAffiches)
}

/** Ce que l'onglet Graphiques de la fiche animal ajoute aux pesées. */
class PoidsAffiche(
    /** Courbes de croissance montrées ; [courbe] : `CurveP.cle` de celle choisie à la main, null : de l'animal. */
    val croissance: Boolean, val courbe: String?,
    /** Pesée d'où part le cône, null sans cône ; variation du poids en % par semaine, et poids visé. */
    val depart: LocalDate?, val min: Double, val max: Double, val objectif: Double?
)

/** Analyse graphique d'aliments telle que l'écran la montre : des identifiants et des réglages. */
class AlimentsAffiches(
    val aliments: List<String>,
    /** Second groupe, comparé par des boîtes à moustaches ; vide : pas de comparaison. */
    val groupeB: List<String>, val nomA: String, val nomB: String,
    val reference: String?,
    /** Animal et consultation ouverts : ses rations sont placées parmi les aliments, sauf [rationsMasquees]. */
    val animal: String?, val consultation: String?, val rationsMasquees: List<String>,
    /** Carte des besoins : seuils minimums seulement, et multiplicateur. */
    val auMinimum: Boolean, val coefficient: Double,
    /** Vrai : pour 100 g de matière sèche ; faux : pour 1000 kcal. */
    val matiereSeche: Boolean,
    /** Onglet affiché, et nutriments qui y sont choisis (clés de l'écran). */
    val onglet: String, val nutriments: List<String>
)

/**
 * Fourni par `main.kt` sur ordinateur (documents reliés) et par `AppWeb` dans le navigateur (copie sans lien) ;
 * null sur téléphone et tablette.
 */
val LocalOutilDocuments = staticCompositionLocalOf<OutilDocuments?> { null }
