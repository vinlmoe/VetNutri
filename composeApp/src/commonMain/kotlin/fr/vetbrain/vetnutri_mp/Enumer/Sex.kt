package fr.vetbrain.vetnutri_mp.Enumer

import fr.vetbrain.vetnutri_mp.Data.Labelable

/** Sexe d'un animal. [id] : code enregistré. */
enum class Sex(val id: Int, override val label: String) : Labelable {
    MALE_ENTIER(0, "MaleEnt"),
    MALE_CASTRE(1, "MaleSpray"),
    FEMELLE_ENTIERE(2, "FemEnt"),
    FEMELLE_STERILISEE(3, "FemSpray");

    companion object {
        /** Sexe non saisi : la fiche ne doit pas en affirmer un (voir [fr.vetbrain.vetnutri_mp.Data.AnimalEv.sexe]). */
        const val ID_NON_PRECISE = -1
    }
}
