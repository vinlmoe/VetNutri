package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import fr.vetbrain.vetnutri_mp.Components.BandeauAttention
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.besoinsNonCalcules
import fr.vetbrain.vetnutri_mp.Data.texteBesoinsNonCalcules
import fr.vetbrain.vetnutri_mp.Data.texteMatiereSecheInconnue
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.translate

/**
 * Dit quels besoins l'équation du référentiel n'a pas pu donner, quels seuils par kg de matière sèche ne se comparent
 * pas à la [ration], et ce qu'il faut renseigner. Rien si tous sont calculés.
 */
@Composable
internal fun BandeauBesoinsNonCalcules(references: List<ReferenceEv>, ration: Ration) {
    val besoins = remember(references) {
        // Une première référence de maladie sert aussi de référentiel général : une seule fois chacune
        val nonCalcules = references.distinctBy { it.uuid }.texteBesoinsNonCalcules()
        val seuilsFixes = references.any { r -> r.besoinsNonCalcules().any { it.nutriment != NutrientMain.ENERGIE } }
        listOfNotNull(nonCalcules, if (seuilsFixes) translate("besoins.nonCalcules.seuilFixe") else null)
    }
    val matiereSeche = remember(references, ration) { references.texteMatiereSecheInconnue(ration) }
    val messages = besoins + listOfNotNull(matiereSeche)
    if (messages.isEmpty()) return
    BandeauAttention(messages.joinToString(" "))
}
