package fr.vetbrain.vetnutri_mp.View.AnalNut

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Components.BasicAppTextField
import fr.vetbrain.vetnutri_mp.Components.LocalEcranTactile
import fr.vetbrain.vetnutri_mp.Components.couleurDiscrete
import fr.vetbrain.vetnutri_mp.Data.BilanEnergetique
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.EcartCible
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnalNut
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.Evolutive
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.General
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.normalizeDecimalInput
import fr.vetbrain.vetnutri_mp.Utils.parsePositiveDecimal

/** Largeur sous laquelle les coefficients et le bilan passent à la ligne au lieu de tenir sur deux rangées. */
private val LARGEUR_COMPACTE = 400.dp

/** Poids en cours de saisie ; le second est le poids idéal ou, pour une étape de plan évolutif, le sien. */
private data class SaisiePoids(val actuel: String, val second: String)

/**
 * Poids et besoins d'énergie de la consultation. Pour l'[etape] d'un plan évolutif, le second poids affiché et modifié
 * est le sien, à la place du poids idéal. [onModifierPoids] reçoit le poids actuel et ce second poids, null pour une
 * étape laissée au poids réel ; sans lui, rien n'est modifiable.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionValeursMetaboliques(
    consultation: ConsultationEv?,
    besoins: ContexteBesoins,
    bilan: BilanEnergetique,
    etape: Ration?,
    onModifierPoids: ((actuel: Double, second: Double?) -> Unit)?,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val libelleSecond = translate(if (etape != null) Evolutive.STEP_WEIGHT_SHORT else AnalNut.WEIGHT_IDEAL)
    // À l'édition, le champ d'une étape au poids réel est vide
    val secondSaisi = if (etape != null) etape.poids else consultation?.effectiveWeight
    var saisie by remember(consultation?.uuid, etape?.uuid) { mutableStateOf<SaisiePoids?>(null) }

    /** Enregistre et ferme la saisie ; la laisse ouverte si un poids attendu manque. */
    fun valider() {
        val poids = saisie ?: return
        val actuel = parsePositiveDecimal(poids.actuel) ?: return
        val second = parsePositiveDecimal(poids.second)
        if (second == null && etape == null) return
        onModifierPoids?.invoke(actuel, second)
        saisie = null
    }

    BoxWithConstraints(modifier) {
        // Même seuil que RationsView
        val etroit = maxWidth < 600.dp
        val contenu: @Composable () -> Unit = {
            val enCours = saisie
            if (enCours == null) Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                InfoCompacte(translate(AnalNut.WEIGHT_CURRENT), enKg(consultation?.weight, General.NOT_SPECIFIED))
                InfoCompacte(
                    libelleSecond,
                    enKg(secondSaisi ?: consultation?.weight.takeIf { etape != null }, General.NOT_CALCULATED)
                )
                if (onModifierPoids != null) BoutonModifier {
                    saisie = SaisiePoids(consultation?.weight?.toString().orEmpty(), secondSaisi?.toString().orEmpty())
                }
            } else {
                val champs: @Composable () -> Unit = {
                    val largeur = if (etroit) 130.dp else 140.dp
                    ChampCompact(enCours.actuel, translate(AnalNut.WEIGHT_CURRENT), largeur) {
                        saisie = saisie?.copy(actuel = it)
                    }
                    if (!etroit) Spacer(Modifier.width(AppSizes.paddingXSmall))
                    ChampCompact(enCours.second, libelleSecond, largeur, onValider = ::valider) {
                        saisie = saisie?.copy(second = it)
                    }
                    BoutonAnnuler { saisie = null }
                }
                if (etroit) champs() else Row(verticalAlignment = Alignment.CenterVertically) { champs() }
            }
            InfoCompacte(
                translate(if (etroit) AnalNut.P_METABOLIC else AnalNut.WEIGHT_METABOLIC),
                besoins.poidsMetabolique?.let {
                    TextUtils.formatKgAvecPuissanceDynamique(it, besoins.reference?.equationBW?.equationScript)
                } ?: translate(General.NOT_CALCULATED)
            )
            InfoCompacte(translate(AnalNut.BEE_STANDARD), enKcalParJour(bilan.besoinStandard))
            bilan.energieAdditionnelle?.takeIf { it > 0.0 }?.let {
                InfoCompacte(translate(AnalNut.COMPLEMENTARY_REQ), enKcalParJour(it))
            }
            InfoCompacte(translate(AnalNut.BE_SHORT), enKcalParJour(bilan.besoinTotal))
        }
        Column {
            TitreDeSection(AnalNut.METABOLIC_VALUES_TITLE, AnalNut.EXPAND_METABOLIC, onExpand)
            val entreLignes = Arrangement.spacedBy(AppSizes.paddingXSmall)
            if (etroit) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall), verticalArrangement = entreLignes
            ) { contenu() } else Column(verticalArrangement = entreLignes) { contenu() }
        }
    }
}

/** Coefficients K1 à K5 et d'ajustement ; [onAjuster] null : l'ajustement n'est pas modifiable. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionCoefficients(
    consultation: ConsultationEv?,
    onAjuster: ((Double) -> Unit)?,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ajustement = consultation?.coefficientAjustement ?: 1.0
    var saisie by remember(consultation) { mutableStateOf<String?>(null) }
    val coefficients = consultation?.run { listOf(k1Value, k2Value, k3Value, k4Value, k5Value) }

    @Composable
    fun Coefficients(rangs: IntRange) =
        rangs.forEach { InfoCompacte("K$it", TextUtils.formatDecimal(coefficients?.get(it - 1) ?: 1.0, 2)) }

    @Composable
    fun Ajustement(largeur: Dp) {
        val enCours = saisie
        if (enCours == null) Row(verticalAlignment = Alignment.CenterVertically) {
            InfoCompacte(translate(AnalNut.COEFF_ADJUST), TextUtils.formatDecimal(ajustement, 2))
            if (onAjuster != null) BoutonModifier { saisie = ajustement.toString() }
        } else {
            ChampCompact(
                enCours, translate(AnalNut.COEFF_ADJUST), largeur,
                onValider = {
                    saisie?.let(::parsePositiveDecimal)?.let { onAjuster?.invoke(it) }
                    saisie = null
                }
            ) { saisie = it }
            BoutonAnnuler { saisie = null }
        }
    }

    BoxWithConstraints(modifier) {
        val etroit = maxWidth < LARGEUR_COMPACTE
        val espacement = Arrangement.spacedBy(AppSizes.paddingXSmall)
        Column {
            TitreDeSection(AnalNut.COEFFICIENTS_TITLE, AnalNut.EXPAND_COEFFICIENTS, onExpand)
            if (etroit) FlowRow(horizontalArrangement = espacement, verticalArrangement = espacement) {
                Coefficients(1..5)
                Ajustement(largeur = 100.dp)
            } else {
                Row(horizontalArrangement = espacement) { Coefficients(1..3) }
                Row(horizontalArrangement = espacement) {
                    Coefficients(4..5)
                    Row { Ajustement(largeur = 80.dp) }
                }
            }
        }
    }
}

/** Énergie apportée, part du besoin couverte et K observé, colorés selon l'écart à la cible. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionBilanEnergetique(bilan: BilanEnergetique, modifier: Modifier = Modifier) {
    @Composable
    fun Energie() {
        InfoCompacte(translate(AnalNut.ENERGY_PROVIDED), enKcalParJour(bilan.energieApportee))
        InfoCompacte(
            translate(AnalNut.COVERAGE), pourcent(TextUtils.formatDecimal(bilan.couverture, 0)),
            EcartCible.de(bilan.couverture, 100.0).couleur
        )
    }

    @Composable
    fun Coefficients() {
        InfoCompacte(
            translate(AnalNut.K_OBSERVED), TextUtils.formatDecimal(bilan.kObserve, 2),
            EcartCible.de(bilan.kObserve, bilan.kCalcule).couleur
        )
        InfoCompacte(
            translate(AnalNut.K_CALCULATED), TextUtils.formatDecimal(bilan.kCalcule, 2), VetNutriColors.Primary
        )
    }

    BoxWithConstraints(modifier) {
        val etroit = maxWidth < LARGEUR_COMPACTE
        val espacement = Arrangement.spacedBy(AppSizes.paddingXSmall)
        Column {
            TitreDeSection(AnalNut.ENERGY_BALANCE_TITLE)
            if (etroit) FlowRow(
                horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall),
                verticalArrangement = espacement
            ) {
                Energie()
                Coefficients()
            } else {
                Row(horizontalArrangement = espacement) { Energie() }
                Row(horizontalArrangement = espacement) { Coefficients() }
            }
        }
    }
}

private fun enKg(poids: Double?, cleAbsent: String): String =
    poids?.let { "${TextUtils.formatDecimal(it, 1)} kg" } ?: translate(cleAbsent)

private fun enKcalParJour(energie: Double?): String =
    energie?.let { "${TextUtils.formatDecimal(it, 0)} ${translate("unite.kcalParJour")}" }
        ?: translate(General.NOT_CALCULATED)

/** Titre d'une section et, si elle s'ouvre en grand, sa loupe. */
@Composable
private fun TitreDeSection(cleTitre: String, cleLoupe: String? = null, onExpand: () -> Unit = {}) {
    val tactile = LocalEcranTactile.current
    Row(horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = translate(cleTitre),
            style = MaterialTheme.typography.subtitle2,
            fontWeight = FontWeight.Bold,
            color = VetNutriColors.Primary
        )
        if (cleLoupe != null) IconButton(onClick = onExpand, modifier = Modifier.size(if (tactile) 48.dp else 16.dp)) {
            Icon(
                imageVector = Icons.Filled.Search,
                contentDescription = translate(cleLoupe),
                tint = VetNutriColors.Primary,
                modifier = Modifier.size(if (tactile) 20.dp else 12.dp)
            )
        }
    }
}

/** Valeur sous son libellé. */
@Composable
private fun InfoCompacte(libelle: String, valeur: String, couleur: Color = Color.Unspecified) {
    Column {
        Text(
            text = libelle,
            style = MaterialTheme.typography.caption,
            color = couleurDiscrete()
        )
        Text(valeur, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium, color = couleur)
    }
}

/** Champ d'un nombre décimal ; [onValider] ajoute la coche qui enregistre. */
@Composable
private fun ChampCompact(
    valeur: String,
    libelle: String,
    largeur: Dp,
    onValider: (() -> Unit)? = null,
    onValeur: (String) -> Unit
) = BasicAppTextField(
    value = valeur,
    onValueChange = { onValeur(normalizeDecimalInput(it)) },
    placeholder = libelle,
    modifier = Modifier.width(largeur).height(50.dp),
    trailingIcon = Icons.Filled.Check.takeIf { onValider != null },
    onTrailingIconClick = onValider
)

@Composable
private fun BoutonModifier(onClick: () -> Unit) = IconButton(onClick, Modifier.size(20.dp)) {
    Icon(Icons.Filled.Edit, contentDescription = translate(General.EDIT), modifier = Modifier.size(16.dp))
}

@Composable
private fun BoutonAnnuler(onClick: () -> Unit) = IconButton(onClick, Modifier.size(24.dp)) {
    Icon(Icons.Filled.Close, contentDescription = translate(General.CANCEL), tint = VetNutriColors.Error)
}
