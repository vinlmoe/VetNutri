package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.datetime.LocalDate

/** Fiche d'un animal ou d'un troupeau, avec ses consultations et ses pesées. */
data class AnimalEv(
    var uuid: String = genUUID(),
    var nom: String = "",
    var dead: Boolean = false,
    var id: String? = null,
    var sexId: Int = Sex.MALE_ENTIER.id,
    var specieId: String = Espece.CHIEN.label,
    var ownerName: String = "",
    var birthdate: LocalDate? = null,
    var race: String = "",
    var summary: String = "",
    var jsonbinId: String? = null, // ID du bin jsonbin.io pour le partage en ligne
    var exam: Boolean = false, // Fiche créée en mode examen, par l'étudiant et pour l'exercice ci-dessous
    var examStudentId: String? = null,
    var examStudentNumber: String? = null,
    var examExerciseId: String? = null,
    var consultations: MutableList<ConsultationEv> = mutableListOf(),
    var weightHistory: MutableList<WeightDate> = mutableListOf(),
    // Troupeau : types d'animaux (effectif, poids) ; null = individu
    var typesTroupeau: MutableList<TypeAnimalTroupeau>? = null,
    // Version web : version de la ligne ANIMALS sur le serveur quand la fiche a été lue (base
    // du contrôle de version à l'enregistrement) ; null dans les applications installées.
    var versionEnLigne: Long? = null,
    // Version web : versions des lignes rattachées (pesées) lues à l'ouverture
    // (table → clé → version) ; une ligne absente (ajoutée ailleurs depuis) n'est jamais
    // supprimée par l'enregistrement. Null dans les applications installées.
    var versionsLignesEnLigne: Map<String, Map<String, Long?>>? = null,
    // Applications installées : moment de la lecture dans le journal des réceptions
    // (`JournalReceptions.jeton`). À l'enregistrement, ce que la synchronisation a apporté depuis
    // est fusionné au lieu d'être effacé. Null dans la version web et pour un nouvel animal.
    var ouverture: Long? = null
) {
    /** Vrai si l'animal représente un troupeau / groupe d'animaux. */
    val estTroupeau: Boolean
        get() = typesTroupeau != null

    /** Nombre d'animaux du troupeau (définition par défaut des types). */
    val effectifTroupeau: Int
        get() = typesTroupeau.orEmpty().sumOf { it.nombre.coerceAtLeast(0) }

    /** Sexe saisi ; null s'il n'est pas précisé. */
    fun sexe(): Sex? = Sex.entries.firstOrNull { it.id == sexId }

    /** Espèce de la fiche ; [Espece.INCONNUE] si son code ([specieId]) vient d'une version plus récente. */
    fun getEspece(): Espece = Espece.depuisCode(specieId)
}
