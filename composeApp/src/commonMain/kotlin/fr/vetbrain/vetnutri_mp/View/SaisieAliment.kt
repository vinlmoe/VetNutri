package fr.vetbrain.vetnutri_mp.View

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.NutrientQuantity
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.AlimIndic
import fr.vetbrain.vetnutri_mp.Enumer.ContEnum
import fr.vetbrain.vetnutri_mp.Enumer.CustomNutrient
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.FoodKind
import fr.vetbrain.vetnutri_mp.Enumer.GroupAlim
import fr.vetbrain.vetnutri_mp.Enumer.Nutrient
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.FoodEdit
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Sync.FicheAliment
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.parsePositiveDecimal
import fr.vetbrain.vetnutri_mp.ViewModel.FoodEditViewModel

/** Base dont l'aminogramme, protégé, n'est ni montré ni enregistré. */
private const val BASE_AMINOGRAMME_PROTEGE = "VF24"

/** Fiche d'un aliment telle qu'elle est écrite à l'écran : les nombres restent du texte jusqu'à [alimentSaisi]. */
internal class SaisieAliment {
    var nom by mutableStateOf("")
    var marque by mutableStateOf("")
    var gamme by mutableStateOf("")
    var ingredients by mutableStateOf("")
    var prix by mutableStateOf("")
    var categoriePrix by mutableStateOf("")
    var quantite by mutableStateOf("")
    var contenant by mutableStateOf(ContEnum.NO)
    var constant by mutableStateOf(false)
    var obsolete by mutableStateOf(false)
    var base by mutableStateOf("")
    var type by mutableStateOf<FoodKind?>(null)
    var groupe by mutableStateOf<GroupAlim?>(null)
    var especes by mutableStateOf(emptyList<Espece>())
    var indications by mutableStateOf(emptyList<AlimIndic>())

    val teneurs = mutableStateMapOf<Nutrient, String>()
    val teneursFausses = mutableStateMapOf<Nutrient, Boolean>()

    /** Énergie mesurée par espèce, selon le nom de [Espece]. */
    val energies = mutableStateMapOf<String, String>()

    /** Reprend [aliment], tous nutriments compris : un nutriment oublié serait perdu à l'enregistrement. */
    fun charger(aliment: AlimentEv) {
        nom = aliment.nom.orEmpty()
        marque = aliment.brand.orEmpty()
        gamme = aliment.gamme.orEmpty()
        ingredients = aliment.ingredients.orEmpty()
        prix = aliment.price?.toString().orEmpty()
        categoriePrix = aliment.categPrice.orEmpty()
        quantite = aliment.quantInt?.toString().orEmpty()
        contenant = aliment.cont ?: ContEnum.NO
        constant = aliment.consistent
        obsolete = aliment.deprecated
        base = aliment.dataB.orEmpty()
        type = aliment.typeAliment
        groupe = aliment.group
        especes = aliment.especes.mapNotNull { Espece.getFromString(it) }
        indications = aliment.indicat.toList()
        teneurs.clear()
        teneursFausses.clear()
        aliment.valMap.forEach { (nutriment, teneur) -> teneurs[nutriment] = teneur.value.toString() }
        energies.clear()
        aliment.energieParEspece.forEach { (espece, energie) ->
            energies[espece] = if (energie > 0.0) energie.toString() else ""
        }
    }

    /** Clé du message de la première erreur de saisie ; null si la fiche peut être enregistrée. */
    fun controler(): String? {
        if (nom.isBlank()) return FoodEdit.ERROR_NAME_REQUIRED
        if (especes.isEmpty()) return FoodEdit.ERROR_SPECIES_REQUIRED
        teneursFausses.clear()
        teneurs.forEach { (nutriment, texte) ->
            if (texte.isNotBlank() && texte.enTeneur() == null) teneursFausses[nutriment] = true
        }
        return FoodEdit.ERROR_NUTRIENTS_INVALID.takeIf { teneursFausses.isNotEmpty() }
    }

    /**
     * Fiche [ouvert] avec les valeurs saisies. [pourRevision] : demande de révision d'une fiche partagée ; ce que
     * l'écran n'enregistre pas y est repris tel quel, pour ne pas ressortir comme un retrait.
     */
    fun alimentSaisi(ouvert: AlimentEv, pourRevision: Boolean = false) = ouvert.copy(
        nom = nom,
        brand = marque.ifBlank { null },
        gamme = gamme.ifBlank { null },
        ingredients = ingredients.ifBlank { null },
        price = prix.enNombre(),
        categPrice = categoriePrix.ifBlank { null },
        quantInt = quantite.enNombre(),
        cont = contenant,
        consistent = constant,
        deprecated = obsolete,
        dataB = base.ifBlank { null },
        typeAliment = type,
        group = groupe,
        especes = (
            if (pourRevision) FicheAliment.especesPourRevision(ouvert.especes, especes)
            else especes.map { it.id } + Espece.codesInconnus(ouvert.especes)
        ).toMutableList(),
        indicat = indications.toMutableList(),
        valMap = teneursSaisies(ouvert, pourRevision),
        energieParEspece = energies.mapNotNull { (espece, texte) ->
            parsePositiveDecimal(texte)?.let { espece to it }
        }.toMap()
    )

    /** Un champ vide supprime la teneur, un zéro écrit est gardé. */
    private fun teneursSaisies(ouvert: AlimentEv, pourRevision: Boolean): MutableMap<Nutrient, NutrientQuantity> {
        val saisies = mutableMapOf<Nutrient, NutrientQuantity>()
        teneurs.forEach { (nutriment, texte) ->
            val teneur = when {
                nutriment !is AAEnum || base != BASE_AMINOGRAMME_PROTEGE ->
                    texte.enTeneur()?.let { NutrientQuantity(it, nutriment.label) }
                pourRevision -> ouvert.valMap[nutriment]
                else -> null
            }
            if (teneur != null) saisies[nutriment] = teneur
        }
        return saisies
    }

    private fun String.enTeneur(): Double? = enNombre()?.takeIf { it >= 0.0 }
}

/** Création et correction des nutriments de l'utilisateur ; la saisie est gardée d'un onglet à l'autre. */
internal class SaisieNutrimentPersonnalise(
    private val viewModel: FoodEditViewModel,
    private val teneurs: MutableMap<Nutrient, String>
) {
    private var nomSaisi by mutableStateOf("")
    var nom: String
        get() = nomSaisi
        set(valeur) {
            nomSaisi = valeur
            erreur = null
        }
    var unite by mutableStateOf(UNITE_INITIALE)

    /** Nutriment existant que les boutons « utiliser », « modifier » et « supprimer » visent. */
    var choisi by mutableStateOf<CustomNutrient?>(null)
        private set
    var erreur by mutableStateOf<String?>(null)
        private set

    fun choisir(nutriment: CustomNutrient) {
        choisi = nutriment
        nomSaisi = nutriment.nameToString()
        unite = nutriment.unite
    }

    fun ajouter() {
        val ajoute = viewModel.addCustomNutrient(nom, unite) as? CustomNutrient
        if (ajoute == null) {
            erreur = translate("food_edit.error.custom_nutrient_name_used")
            return
        }
        choisi = ajoute
        utiliser()
    }

    /** Ouvre une teneur vide au nutriment choisi. */
    fun utiliser() {
        choisi?.let { if (it !in teneurs) teneurs[it] = "" }
    }

    /** Renomme le nutriment choisi ou change son unité : la teneur saisie le suit. */
    fun modifier() {
        val original = choisi ?: return
        val modifie = viewModel.updateCustomNutrient(original, nom, unite)
        if (modifie == null) {
            erreur = translate("food_edit.error.custom_nutrient_update_failed")
            return
        }
        teneurs.keys.firstOrNull { it.label == original.label }
            ?.let(teneurs::remove)
            ?.let { teneurs[modifie] = it }
        choisi = modifie
        erreur = null
    }

    fun supprimer() {
        val nutriment = choisi ?: return
        viewModel.deleteCustomNutrient(nutriment)
        teneurs.remove(nutriment)
        choisi = null
        nom = ""
        unite = UNITE_INITIALE
    }

    private companion object {
        const val UNITE_INITIALE = "g"
    }
}
