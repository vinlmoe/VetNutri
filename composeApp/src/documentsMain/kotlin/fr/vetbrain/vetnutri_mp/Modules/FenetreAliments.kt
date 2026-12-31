package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.PuceFiltre
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.View.baseAliments

/**
 * Onglet des aliments : le nom de l'analyse, ce qu'elle montre, et son aperçu. [seul] : la liste des analyses n'est pas
 * à côté.
 */
@Composable
internal fun ChoixAliments(
    etat: EtatChoix, viewModel: ChoixModulesViewModel, etroit: Boolean, seul: Boolean, modifier: Modifier
) {
    val analyse = etat.analyse
    var supprimer by remember { mutableStateOf(false) }
    ReglagesPuisApercu(etat, viewModel, etroit, modifier) {
        if (analyse != null) {
            Reglages {
                if (seul && etat.analyses.orEmpty().size > 1) DropdownField(
                    label = translate("documents.fenetre.aliments.analyse"), selectedValue = analyse.cle,
                    options = etat.analyses.orEmpty().map { it.cle },
                    onValueChange = viewModel::choisirAnalyse,
                    valueToString = { cle -> etat.analyses?.firstOrNull { it.cle == cle }?.nom.orEmpty() },
                    modifier = Modifier.width(260.dp)
                )
                key(analyse.cle) {
                    BasicAppTextField(
                        analyse.nom, viewModel::nommerAnalyse, Modifier.width(280.dp),
                        placeholder = translate("documents.fenetre.aliments.nom")
                    )
                }
                BoutonSupprimer { supprimer = true }
            }
            val element = etat.element
            val choisies = etat.nomAliments?.mesures.orEmpty()
            val proposees = remember { viewModel.mesuresAliments() }
            Reglages {
                DropdownField(
                    label = translate("documents.fenetre.aliments.element"), selectedValue = element,
                    options = ElementAliments.entries,
                    onValueChange = viewModel::choisirElement, valueToString = { it.libelle },
                    modifier = Modifier.width(290.dp)
                )
                if (element == ElementAliments.NUAGE) {
                    ChoixDesValeurs(
                        translate("documents.fenetre.aliments.horizontal"), proposees, choisies.take(1), 1
                    ) { viewModel.choisirMesures(it + choisies.drop(1)) }
                    ChoixDesValeurs(translate("documents.fenetre.aliments.vertical"), proposees, choisies.drop(1), 1) {
                        viewModel.choisirMesures(choisies.take(1) + it)
                    }
                } else if (element.mesures.last > 0) {
                    ChoixDesValeurs(
                        translate("documents.fenetre.groupes.valeurs"), proposees, choisies, element.mesures.last,
                        choisir = viewModel::choisirMesures
                    )
                }
                if (element.mesures.last > 0) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(false, true).forEach { seche ->
                        PuceFiltre(baseAliments(seche), etat.matiereSeche == seche, { viewModel.choisirBase(seche) })
                    }
                }
                if (element.genre == Genre.FIGURE) Largeur(etat, viewModel)
            }
        }
    }
    ConfirmerSuppression(
        supprimer && analyse != null, translate("documents.fenetre.aliments.supprimer"),
        translate("documents.fenetre.aliments.supprimer.aide", analyse?.nom.orEmpty()),
        fermer = { supprimer = false }, supprimer = viewModel::oublierAnalyse
    )
}
