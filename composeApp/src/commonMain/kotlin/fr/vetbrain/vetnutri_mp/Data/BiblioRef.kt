package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.serialization.Serializable

/** Publication citée par un aliment, une équation ou un besoin ; [year] vaut 1800 quand l'année est inconnue. */
@Serializable
data class BiblioRef(
    val uuid: String = genUUID(),
    val firstAuthor: String = "",
    val year: Int = 1800,
    val completeRef: String = "",
    val comments: String = "",
    val bibtex: String = "",
    val consistent: Int = 1 // 1 = cohérent, 0 = incohérent
) {
    /** Renvoi vers une publication dont seul l'identifiant est connu : non cohérent. */
    constructor(uuid: String) : this(uuid = uuid, consistent = 0)

    /** Fiche sans aucun contenu : celle que porte un élément lu sans publication. */
    fun estVide(): Boolean = listOf(firstAuthor, completeRef, comments, bibtex).all { it.isBlank() }

    override fun toString(): String = "$firstAuthor, $year"

    companion object {
        /** Publication vide, partagée par toute l'application (même identifiant). */
        val EMPTY = BiblioRef()
    }
}
