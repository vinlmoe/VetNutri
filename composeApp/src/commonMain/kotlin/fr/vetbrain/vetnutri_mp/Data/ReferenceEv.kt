package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Enumer.Reflevel
import fr.vetbrain.vetnutri_mp.Enumer.StadePhysio
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Enumer.UnitReqEnum
import fr.vetbrain.vetnutri_mp.Utils.genUUID

/**
 * Seuil d'un référentiel écrit par une version plus récente : son nutriment ([nutrientCode]), son niveau ou son
 * unité ([uniteReqId]) n'est pas connu de celle-ci. Gardé tel quel, il n'entre dans aucun calcul.
 */
data class SeuilNonReconnu(
    val nutrientCode: String,
    val niveau: String,
    val quantite: Double,
    val uniteId: Int,
    val uniteReqId: Int,
    val biblioRefId: String?
)

/**
 * Référentiel nutritionnel d'une espèce et d'un stade, ou d'une maladie : seuils par nutriment et par niveau, équations
 * d'énergie et de nutriments, coefficients K proposés pour corriger le besoin d'entretien.
 */
data class ReferenceEv(
    val uuid: String = genUUID(),
    var nom: String = "",
    var description: String = "",
    var maladie: Boolean = false,
    var nomMaladie: String = "",
    var nomEnergie: String = "",
    var consistent: Int = 0,
    var espece: Espece = Espece.CHIEN,
    var stadePhysio: StadePhysio = StadePhysio.ADULTE
) {
    private val refMapMin: MutableMap<Nutrient, Nut4Ref> = mutableMapOf()
    private val refMapMax: MutableMap<Nutrient, Nut4Ref> = mutableMapOf()
    private val refMapOMin: MutableMap<Nutrient, Nut4Ref> = mutableMapOf()
    private val refMapOMax: MutableMap<Nutrient, Nut4Ref> = mutableMapOf()

    var equationBW: Equation? = null
    var equationBEE: Equation? = null

    /** Énergie des aliments industriels ; [equationDEraw] : des autres ([equationEnergie]). */
    var equationDEcom: Equation? = null
    var equationDEraw: Equation? = null
    var equationME: Equation? = null
    var equationsNut: MutableList<Equation> = mutableListOf()

    /**
     * Copie faite pour un animal ([avecBesoinsCalcules]) : résultat de chaque équation de besoin.
     * Vide dans le référentiel de la base ; jamais enregistré. Compte dans equals() : sans cela,
     * changer l'activité ou la semaine de gestation laisserait l'ancien seuil à l'écran.
     */
    var besoinsCalcules: List<BesoinCalcule> = emptyList()

    /** Espèce telle qu'elle est écrite dans la base ou le fichier, quand elle n'est pas connue ([Espece.INCONNUE]). */
    var especeCode: String? = null

    /** Seuils que cette version ne sait pas lire : jamais comparés, enregistrés et exportés tels quels. */
    val seuilsNonReconnus: MutableList<SeuilNonReconnu> = mutableListOf()

    var nomk1: String = ""
    var nomk2: String = ""
    var nomk3: String = ""
    var nomk4: String = ""
    var nomk5: String = ""

    var modk1: MutableList<CoefP> = coefficientNeutre(0)
    var modk2: MutableList<CoefP> = coefficientNeutre(1)
    var modk3: MutableList<CoefP> = coefficientNeutre(2)
    var modk4: MutableList<CoefP> = coefficientNeutre(3)
    var modk5: MutableList<CoefP> = coefficientNeutre(4)

    private fun coefficientNeutre(groupe: Int): MutableList<CoefP> =
        mutableListOf(CoefP(description = "Normal", coef = 1.0, groupUUID = groupe))

    /** Espèce à écrire dans la base ou dans un fichier : une espèce inconnue garde son code. */
    fun codeEspece(): String = especeCode?.takeIf { espece == Espece.INCONNUE } ?: espece.name

    /**
     * Ce qui distingue deux référentiels. L'égalité générée d'une data class ignore les équations, déclarées dans le
     * corps : un StateFlow ne préviendrait pas l'écran quand seule l'équation associée change.
     */
    private fun contenu(): List<Any?> = listOf(
        uuid, nom, description, maladie, nomMaladie, nomEnergie, consistent, espece, stadePhysio, equationBW,
        equationBEE, equationDEcom, equationDEraw, equationME, equationsNut, besoinsCalcules, codeEspece()
    )

    override fun equals(other: Any?): Boolean =
        this === other || (other is ReferenceEv && contenu() == other.contenu())

    override fun hashCode(): Int = contenu().hashCode()

    override fun toString(): String = nom

    /**
     * Enregistre le seuil d'un nutriment à un niveau. Il remplace aussi un seuil non reconnu du même nutriment et du
     * même niveau.
     */
    fun definirNutriment(
        valeur: Double,
        nutrient: Nutrient,
        niveauRef: Reflevel,
        uniteReq: UnitReqEnum,
        biblio: BiblioRef,
        unitEnum: UnitEnum = nutrient.ue
    ) {
        obtenirMap(niveauRef)[nutrient] = Nut4Ref(
            nutrient = nutrient,
            niveauRelatif = niveauRef,
            quantite = valeur,
            unite = unitEnum,
            uniteReq = uniteReq,
            biblio = biblio
        )
        seuilsNonReconnus.removeAll { it.nutrientCode == nutrient.label && it.niveau == niveauRef.name }
    }

    /** Valeur du seuil, -1 s'il n'est pas défini. */
    fun obtenirNutriment(nutrient: Nutrient, niveauRef: Reflevel): Double =
        obtenirNutrimentRef(nutrient, niveauRef)?.quantite ?: -1.0

    fun contientNutriment(nutrient: Nutrient, niveauRef: Reflevel): Boolean = nutrient in obtenirMap(niveauRef)

    fun supprimerNutriment(nutrient: Nutrient, niveauRef: Reflevel) {
        obtenirMap(niveauRef).remove(nutrient)
    }

    /** Publication du seuil, vide s'il n'est pas défini. */
    fun obtenirBiblioNutriment(nutrient: Nutrient, niveauRef: Reflevel): BiblioRef =
        obtenirNutrimentRef(nutrient, niveauRef)?.biblio ?: BiblioRef()

    /** Identifiant de l'expression du seuil ([UnitReqEnum]), 0 s'il n'est pas défini. */
    fun obtenirUniteNutriment(nutrient: Nutrient, niveauRef: Reflevel): Int =
        obtenirNutrimentRef(nutrient, niveauRef)?.uniteReq?.getID() ?: 0

    fun obtenirNutrimentRef(nutrient: Nutrient, niveauRef: Reflevel): Nut4Ref? = obtenirMap(niveauRef)[nutrient]

    /** Unité du seuil, celle du nutriment s'il n'est pas défini. */
    fun obtenirUnitEnumNutriment(nutrient: Nutrient, niveauRef: Reflevel): UnitEnum =
        obtenirNutrimentRef(nutrient, niveauRef)?.unite ?: nutrient.ue

    /** Équation de l'énergie d'un aliment de ce [type] ; null si le référentiel n'en prévoit pas. */
    fun equationEnergie(type: FoodKind?): Equation? =
        (if (type?.industriel == true) equationDEcom else equationDEraw)?.takeIf { it.equationScript.isNotBlank() }

    /** Équations d'énergie nommées, puis équations de nutriments. */
    fun obtenirToutesEquations(): List<Equation> =
        listOfNotNull(equationBEE, equationBW, equationDEcom, equationDEraw, equationME)
            .filter { it.name.isNotBlank() } + equationsNut

    /** Publications des seuils et des équations d'énergie, sans doublon. */
    fun getAllBiblioRefs(): List<BiblioRef> {
        val vide = BiblioRef().toString()
        val seuils = listOf(refMapMin, refMapOMin, refMapMax, refMapOMax).flatMap { it.values }.map { it.biblio }
        val equations = listOfNotNull(equationBEE, equationBW, equationDEraw, equationDEcom, equationME).map { it.bib }
        return (seuils + equations).filter { it.toString() != vide }.distinct()
    }

    private fun obtenirMap(niveauRef: Reflevel): MutableMap<Nutrient, Nut4Ref> = when (niveauRef) {
        Reflevel.OPTIMIN -> refMapOMin
        Reflevel.OPTIMAX -> refMapOMax
        Reflevel.MIN -> refMapMin
        Reflevel.MAX -> refMapMax
    }

    /** Retire des listes K les coefficients de même description (sans tenir compte de la casse) et de même valeur. */
    fun deduplicateCoefficients() {
        for (coefficients in listOf(modk1, modk2, modk3, modk4, modk5)) {
            val distincts = coefficients.distinctBy {
                it.description.orEmpty().trim().lowercase() to (it.coef ?: 0.0)
            }
            coefficients.clear()
            coefficients.addAll(distincts)
        }
    }

    fun getRefMapMin(): MutableMap<Nutrient, Nut4Ref> = refMapMin

    fun getRefMapMax(): MutableMap<Nutrient, Nut4Ref> = refMapMax

    fun getRefMapOMin(): MutableMap<Nutrient, Nut4Ref> = refMapOMin

    fun getRefMapOMax(): MutableMap<Nutrient, Nut4Ref> = refMapOMax

    /**
     * Copie complète. `copy()` ne reprend que le constructeur : une propriété ajoutée au corps de la classe se recopie
     * ici, sinon enregistrer la copie l'efface.
     */
    fun deepCopy(uuid: String = this.uuid): ReferenceEv {
        val copy = this.copy(uuid = uuid)
        copy.equationBW = equationBW
        copy.equationBEE = equationBEE
        copy.equationDEcom = equationDEcom
        copy.equationDEraw = equationDEraw
        copy.equationME = equationME
        copy.equationsNut = equationsNut.toMutableList()
        copy.besoinsCalcules = besoinsCalcules
        copy.especeCode = especeCode
        copy.seuilsNonReconnus.addAll(seuilsNonReconnus)
        copy.refMapMin.putAll(refMapMin)
        copy.refMapMax.putAll(refMapMax)
        copy.refMapOMin.putAll(refMapOMin)
        copy.refMapOMax.putAll(refMapOMax)
        copy.nomk1 = nomk1
        copy.nomk2 = nomk2
        copy.nomk3 = nomk3
        copy.nomk4 = nomk4
        copy.nomk5 = nomk5
        copy.modk1 = modk1.mapTo(mutableListOf()) { it.copy() }
        copy.modk2 = modk2.mapTo(mutableListOf()) { it.copy() }
        copy.modk3 = modk3.mapTo(mutableListOf()) { it.copy() }
        copy.modk4 = modk4.mapTo(mutableListOf()) { it.copy() }
        copy.modk5 = modk5.mapTo(mutableListOf()) { it.copy() }
        return copy
    }

    /** Seuil d'un nutriment : [quantite] dans l'unité [unite], exprimée selon [uniteReq] (par kg, pour 1000 kcal…). */
    class Nut4Ref(
        val nutrient: Nutrient,
        val niveauRelatif: Reflevel,
        val quantite: Double,
        val unite: UnitEnum,
        val uniteReq: UnitReqEnum,
        val biblio: BiblioRef
    )
}
