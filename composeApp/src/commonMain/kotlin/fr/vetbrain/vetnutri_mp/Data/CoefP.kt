package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.genUUID
import kotlinx.serialization.Serializable

/**
 * Coefficient K proposé par un référentiel (« Stérilisé », 0,8) ; [groupUUID] : rang du groupe K, de 0 (K1) à 4 (K5).
 */
@Serializable
data class CoefP(
    val uuid: String = genUUID(),
    var description: String?,
    var coef: Double?,
    var groupUUID: Int?
)
