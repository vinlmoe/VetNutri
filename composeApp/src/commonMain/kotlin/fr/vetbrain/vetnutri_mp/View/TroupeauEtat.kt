package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.Card
import androidx.compose.material.Divider
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.MaterialTheme
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.ChampActivite
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ParametresTypeTroupeau
import fr.vetbrain.vetnutri_mp.Data.ReferenceEv
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.besoinAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.kCommunTroupeau
import fr.vetbrain.vetnutri_mp.Data.parametresType
import fr.vetbrain.vetnutri_mp.Data.texteComplementNonCompte
import fr.vetbrain.vetnutri_mp.Data.texteEnergieNonCalculee
import fr.vetbrain.vetnutri_mp.Data.valeurDeVariable
import fr.vetbrain.vetnutri_mp.Data.variablesEquationsTroupeau
import fr.vetbrain.vetnutri_mp.Data.variablesSupplementaires
import fr.vetbrain.vetnutri_mp.Enumer.VariableKind
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.enTexte

// État du troupeau dans une consultation : saisie, contrôle et détail à lire

private val ACTIVITE = VariableKind.Activity.label

/**
 * État du troupeau dans le formulaire de consultation : pour chaque groupe d'individus, effectif,
 * poids moyen, note d'état corporel, référentiel (de l'espèce du groupe), K et variables des
 * équations du référentiel. Remplace les champs de l'individu (poids, NEC, référentiel...).
 */
@Composable
fun EditeurEtatTroupeau(
    types: List<TypeAnimalTroupeau>,
    consultation: ConsultationEv,
    referencesDuGroupe: (TypeAnimalTroupeau) -> List<ReferenceEv>,
    onChange: (ParametresTypeTroupeau) -> Unit,
    modifier: Modifier = Modifier,
    /** Référentiels maladies de la consultation : ils s'appliquent à chaque groupe, avec leurs variables. */
    maladies: List<ReferenceEv> = emptyList()
) {
    Card(modifier = modifier, elevation = 2.dp) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = translate("troupeau.etatTroupeau", texteNbAnimaux(types.effectif(consultation))),
                fontWeight = FontWeight.Bold,
                color = VetNutriColors.Primary
            )
            if (types.isEmpty()) AlerteTroupeau(translate("troupeau.aucunGroupe"))
            types.forEach { type ->
                key(consultation.uuid, type.id) {
                    EtatDeGroupe(type, consultation.parametresType(type), referencesDuGroupe(type), maladies, onChange)
                }
            }
        }
    }
}

/** Paramètres [p] du groupe [type] pour la consultation, et ce qui leur manque. */
@Composable
private fun EtatDeGroupe(
    type: TypeAnimalTroupeau,
    p: ParametresTypeTroupeau,
    references: List<ReferenceEv>,
    maladies: List<ReferenceEv>,
    onChange: (ParametresTypeTroupeau) -> Unit
) = CarteDeGroupe {
    val reference = references.firstOrNull { it.uuid == p.referenceId }
    val details = type.details()
    Text(
        text = type.nomAffiche() + if (details.isNotEmpty()) " — $details" else "",
        fontWeight = FontWeight.Bold,
        fontSize = 13.sp
    )
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
        ChampNombreTroupeau(
            label = translate("troupeau.effectif"),
            valeur = p.nombre.toDouble(),
            onValide = { onChange(p.copy(nombre = it.toInt())) },
            modifier = Modifier.width(90.dp),
            entier = true
        )
        ChampNombreTroupeau(
            label = translate("troupeau.poidsMoyen"),
            valeur = p.poids,
            onValide = { onChange(p.copy(poids = it)) },
            modifier = Modifier.width(130.dp)
        )
        ChampNombreTroupeau(
            label = translate("troupeau.necMoyenne"),
            valeur = p.bcs ?: 0.0,
            onValide = { nec -> onChange(p.copy(bcs = nec.takeIf { it > 0.0 })) },
            modifier = Modifier.width(110.dp)
        )
        ChampNombreTroupeau("K", p.k, { onChange(p.copy(k = it)) }, Modifier.width(70.dp))
    }
    DropdownField(
        label = translate("troupeau.referentiel"),
        selectedValue = reference,
        options = references,
        onValueChange = { onChange(p.copy(referenceId = it.uuid)) },
        valueToString = { "${it.nom} — ${it.stadePhysio.translateEnum()}" },
        modifier = Modifier.fillMaxWidth()
    )
    if (reference == null) AlerteTroupeau(
        texte = translate(
            if (p.referenceId == null) "troupeau.referentielAChoisir" else "troupeau.referentielIntrouvable"
        ),
        taille = 11.sp
    )
    if (p.nombre > 0 && p.poids <= 0.0) AlerteTroupeau(translate("troupeau.poidsARenseigner"), 11.sp)

    val variables = remember(reference, maladies) { variablesEquationsTroupeau(reference, maladies) }
    if (variables.isNotEmpty()) VariablesDeGroupe(variables, p.variables) { onChange(p.copy(variables = it)) }
}

/** Variables que demandent les équations des référentiels du groupe, et leurs [valeurs]. */
@Composable
private fun VariablesDeGroupe(
    variables: Collection<String>,
    valeurs: Map<String, Double>,
    onChange: (Map<String, Double>) -> Unit
) {
    if (ACTIVITE in variables) ChampActivite(
        libelle = nomVariable(VariableKind.Activity),
        valeur = valeurs[ACTIVITE],
        onChange = { valeur -> onChange(if (valeur == null) valeurs - ACTIVITE else valeurs + (ACTIVITE to valeur)) },
        modifier = Modifier.fillMaxWidth()
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        (variables - ACTIVITE).forEach { nom ->
            ChampNombreTroupeau(
                label = nom,
                valeur = valeurs[nom],
                onValide = { onChange(valeurs + (nom to it)) },
                modifier = Modifier.width(90.dp),
                onVide = { onChange(valeurs - nom) }
            )
        }
    }
    Text(translate("troupeau.variables"), fontSize = 10.sp, color = Color.Gray)
}

/**
 * Groupes de l'état du troupeau incomplets (référentiel manquant ou introuvable, poids nul, K non
 * positif, variable d'une équation non saisie). [references] : tous les référentiels ; null = pas encore
 * chargés, existence et variables non vérifiées.
 */
fun groupesIncompletsTroupeau(
    types: List<TypeAnimalTroupeau>,
    consultation: ConsultationEv,
    references: List<ReferenceEv>? = null
): List<String> {
    val maladies = references.orEmpty().filter { it.uuid in consultation.referencesMaladies }
    return types.filter { type ->
        val p = consultation.parametresType(type)
        val reference = references?.firstOrNull { it.uuid == p.referenceId }
        p.nombre > 0 && (
            p.referenceId == null || (references != null && reference == null) || p.poids <= 0.0 || p.k <= 0.0 ||
                variablesEquationsTroupeau(reference, maladies).any { it !in p.variables }
            )
    }.map { it.nomAffiche() }
}

/** Ce qu'une consultation dit d'un groupe ; [besoin] énergétique d'un individu, null s'il n'est pas calculable. */
private class EtatLu(
    val type: TypeAnimalTroupeau,
    val parametres: ParametresTypeTroupeau,
    val reference: ReferenceEv?,
    val besoin: Double?
)

/**
 * Détail d'une consultation de troupeau : date, objectif, observations et état du troupeau
 * (effectif, poids moyen, NEC, référentiel, K et besoin énergétique de chaque groupe).
 */
@Composable
fun DetailConsultationTroupeau(
    consultation: ConsultationEv,
    types: List<TypeAnimalTroupeau>,
    references: List<ReferenceEv>,
    onEdit: () -> Unit,
    onDismiss: () -> Unit
) {
    val parId = remember(references) { references.associateBy { it.uuid } }
    val maladies = remember(consultation, parId) {
        consultation.referencesMaladies.distinct().mapNotNull { parId[it] }
    }
    val etats = remember(consultation, types, parId) {
        val kCommun = consultation.kCommunTroupeau()
        types.map { type ->
            val p = consultation.parametresType(type)
            val reference = p.referenceId?.let { parId[it] }
            EtatLu(type, p, reference, besoinAnimalTroupeau(p, reference, kCommun, maladies))
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(16.dp).verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(translate("troupeau.detailTitre"), Modifier.weight(1f), style = MaterialTheme.typography.h6)
            TextButton(onClick = onEdit) { Text(translate("general.edit")) }
            IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, translate("general.close")) }
        }
        Divider()
        LigneInfoTroupeau("troupeau.date", consultation.date?.enTexte() ?: translate("troupeau.nonPrecisee"))
        LigneInfoTroupeau("troupeau.objectif", consultation.objectConsult)
        LigneInfoTroupeau("troupeau.observations", consultation.observation)
        Text(
            text = translate("troupeau.etatTroupeau", texteNbAnimaux(types.effectif(consultation))),
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            color = VetNutriColors.Primary
        )
        etats.forEach { CarteEtatLu(it, maladies) }
        BesoinDuTroupeau(etats)
        texteComplementNonCompte(maladies)?.let { AlerteTroupeau(it) }
    }
}

/** Information de la consultation ; rien si elle n'est pas renseignée. */
@Composable
private fun LigneInfoTroupeau(cle: String, valeur: String) {
    if (valeur.isNotBlank()) Row {
        Text(translate(cle), Modifier.width(120.dp), fontSize = 13.sp, color = Color.Gray)
        Text(valeur, fontSize = 13.sp)
    }
}

/** Paramètres d'un groupe et besoin d'un de ses individus, ou ce qui empêche de le calculer. */
@Composable
private fun CarteEtatLu(etat: EtatLu, maladies: List<ReferenceEv>) = Column(
    modifier = Modifier.fillMaxWidth().cadreTroupeau().padding(12.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp)
) {
    val p = etat.parametres
    val reference = etat.reference
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(etat.type.nomAffiche(), Modifier.weight(1f), fontWeight = FontWeight.Bold)
        Text(
            text = etat.besoin?.let { translate("troupeau.besoinParIndividu", formaterNombreTroupeau(it, 0)) } ?: "—",
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = VetNutriColors.PrimaryVariant
        )
    }
    val details = etat.type.details()
    if (details.isNotEmpty()) Text(details, fontSize = 12.sp, color = Color.Gray)
    val nec = p.bcs?.let { " — " + translate("troupeau.nec", formaterNombreTroupeau(it)) }.orEmpty()
    Text(
        text = translate("troupeau.individusPoids", p.nombre.toString(), formaterNombreTroupeau(p.poids.takeIf { it > 0.0 })) + nec,
        fontSize = 13.sp
    )
    val nomReference = reference?.nom
        ?: translate(if (p.referenceId == null) "troupeau.aChoisir" else "troupeau.introuvable")
    Text(
        text = translate("troupeau.referentielK", nomReference, formaterNombreTroupeau(p.k)),
        fontSize = 13.sp,
        color = if (reference == null) VetNutriColors.HorsLimites else Color.Unspecified
    )
    if (p.variables.isNotEmpty()) Text(
        text = p.variables.entries.joinToString { (nom, valeur) -> "$nom = ${valeurLisible(nom, valeur)}" },
        fontSize = 12.sp,
        color = Color.Gray
    )
    if (etat.besoin == null) (listOfNotNull(reference) + maladies)
        .texteEnergieNonCalculee(p.poids, p.variablesSupplementaires())
        ?.let { AlerteTroupeau(it) }
}

private fun valeurLisible(nom: String, valeur: Double): String =
    if (nom == ACTIVITE) valeurDeVariable(VariableKind.Activity, valeur, ::formaterNombreTroupeau)
    else formaterNombreTroupeau(valeur)

/** Besoin énergétique de tous les individus, s'il est connu pour chaque groupe qui en compte. */
@Composable
private fun BesoinDuTroupeau(etats: List<EtatLu>) = Row(
    modifier = Modifier.fillMaxWidth().background(couleurEnteteTroupeau, formeCadreTroupeau).padding(12.dp),
    verticalAlignment = Alignment.CenterVertically
) {
    val presents = etats.filter { it.parametres.nombre > 0 }
    val complet = etats.isNotEmpty() && presents.all { it.besoin != null }
    val total = presents.sumOf { it.parametres.nombre * (it.besoin ?: 0.0) }
    Text(translate("troupeau.besoinEnergetiqueTroupeau"), Modifier.weight(1f), fontWeight = FontWeight.Bold)
    Text(
        text = if (complet) "${formaterNombreTroupeau(total, 0)} kcal" + translate("troupeau.parJour")
        else translate("troupeau.besoinIncomplet"),
        fontWeight = FontWeight.Bold,
        color = if (complet) VetNutriColors.PrimaryVariant else VetNutriColors.HorsLimites
    )
}
