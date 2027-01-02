package fr.vetbrain.vetnutri_mp.View

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.Card
import androidx.compose.material.Icon
import androidx.compose.material.IconButton
import androidx.compose.material.Surface
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.vetbrain.vetnutri_mp.Components.BandeauxStatutEspeces
import fr.vetbrain.vetnutri_mp.Components.ChampRace
import fr.vetbrain.vetnutri_mp.Components.ChampTexte
import fr.vetbrain.vetnutri_mp.Components.DropdownField
import fr.vetbrain.vetnutri_mp.Components.LigneRadio
import fr.vetbrain.vetnutri_mp.Components.LocalEcranTactile
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.ManqueDeGroupe
import fr.vetbrain.vetnutri_mp.Data.TypeAnimalTroupeau
import fr.vetbrain.vetnutri_mp.Data.parametresType
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.Sex
import fr.vetbrain.vetnutri_mp.Localization.nomAvecStatut
import fr.vetbrain.vetnutri_mp.Localization.traduireRace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors
import fr.vetbrain.vetnutri_mp.Utils.TextUtils
import fr.vetbrain.vetnutri_mp.Utils.enNombre
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt
import kotlin.math.abs
import kotlin.math.round

// Troupeau : formats, éléments communs et saisie des groupes d'individus.
// État dans une consultation : TroupeauEtat.kt ; analyse de la ration : TroupeauAnalyse.kt.

internal val couleurBordureTroupeau = Color(0xFFD5E4E4)
internal val couleurEnteteTroupeau = Color(0xFFE6F2F2)
private val couleurFondGroupe = Color(0xFFFAFAFA)
internal val formeCadreTroupeau = RoundedCornerShape(8.dp)

/** En dessous (téléphone), le nom du groupe a sa propre ligne. */
private val LARGEUR_GROUPE_SUR_UNE_LIGNE = 480.dp

/** Nombre à point décimal, comme le reste de l'interface ; décimales selon l'ordre de grandeur, ou imposées. */
internal fun formaterNombreTroupeau(v: Double?, decimalesImposees: Int? = null): String {
    if (v == null || !v.isFinite()) return "—"
    if (v == 0.0 && decimalesImposees == null) return "0"
    val decimales = decimalesImposees ?: when {
        abs(v) >= 100.0 -> 0
        abs(v) >= 10.0 -> 1
        abs(v) >= 1.0 -> 2
        else -> 3
    }
    return TextUtils.formatDecimal(v, decimales)
}

/** Quantité en g, ou en kg à partir d'un kilo. */
internal fun formaterGrammesTroupeau(g: Double): String =
    if (g >= 1000.0) "${formaterNombreTroupeau(g / 1000.0, 2)} kg" else "${formaterNombreTroupeau(g, 1)} g"

/** Nombre d'individus du troupeau pour cette [consultation]. */
internal fun List<TypeAnimalTroupeau>.effectif(consultation: ConsultationEv): Int =
    sumOf { consultation.parametresType(it).nombre.coerceAtLeast(0) }

/** « 1 animal », « 12 animaux ». */
internal fun texteNbAnimaux(nombre: Int): String =
    if (nombre == 1) translate("troupeau.unAnimal") else translate("troupeau.nbAnimaux", nombre.toString())

/** « Espèce, race, sexe » des individus du groupe, pour ce qui en est connu. */
internal fun TypeAnimalTroupeau.details(espece: Espece? = especeEnum()): String = listOfNotNull(
    espece?.translateEnum(),
    race.takeIf { it.isNotBlank() }?.let { traduireRace(it, espece) },
    sexe()?.translateEnum()
).joinToString(", ")

/** Ce qui empêche un calcul ou manque à un groupe, en rouge. */
@Composable
internal fun AlerteTroupeau(texte: String, taille: TextUnit = 12.sp) =
    Text(texte, fontSize = taille, color = VetNutriColors.HorsLimites)

/** Petite étiquette colorée (statut, couverture, nombre d'écarts). */
@Composable
internal fun PastilleTroupeau(texte: String, couleur: Color) {
    Surface(shape = RoundedCornerShape(10.dp), color = couleur.copy(alpha = 0.12f)) {
        Text(
            text = texte,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = couleur,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

/** Cadre blanc à bordure claire. */
internal fun Modifier.cadreTroupeau(): Modifier =
    border(1.dp, couleurBordureTroupeau, formeCadreTroupeau).background(Color.White, formeCadreTroupeau)

/** Carte d'un groupe d'individus dans un formulaire. */
@Composable
internal fun CarteDeGroupe(contenu: @Composable ColumnScope.() -> Unit) =
    Card(Modifier.fillMaxWidth(), elevation = 1.dp, backgroundColor = couleurFondGroupe) {
        Column(Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp), content = contenu)
    }

/**
 * Champ numérique positif, à trois décimales au plus. Il garde la saisie en cours et ne suit [valeur] (null : pas
 * encore renseignée) que si elle change ailleurs. Vidé, il appelle [onVide] ; sans elle, la valeur précédente reste et
 * le champ est signalé. [zeroVide] : zéro n'est pas une valeur, le champ est alors vide ; [erreur] le signale.
 */
@Composable
internal fun ChampNombreTroupeau(
    label: String,
    valeur: Double?,
    onValide: (Double) -> Unit,
    modifier: Modifier = Modifier,
    entier: Boolean = false,
    onVide: (() -> Unit)? = null,
    zeroVide: Boolean = false,
    erreur: Boolean = false
) {
    fun formater(v: Double?): String = when {
        v == null || (zeroVide && v == 0.0) -> ""
        entier -> v.toLong().toString()
        else -> nombreCourt(v)
    }

    fun valide(v: Double): Boolean = v >= 0.0 && (!entier || v == round(v))

    var texte by remember { mutableStateOf(formater(valeur)) }
    LaunchedEffect(valeur) {
        val saisi = texte.enNombre() ?: if (zeroVide) 0.0 else null
        if (saisi != valeur) texte = formater(valeur)
    }
    val nombre = texte.enNombre()
    ChampTexte(
        value = texte,
        onValueChange = { saisie ->
            texte = saisie
            val v = saisie.enNombre()
            if (v != null && valide(v)) onValide(v) else if (saisie.isBlank()) onVide?.invoke()
        },
        label = { Text(label, fontSize = 11.sp) },
        singleLine = true,
        isError = erreur || when {
            nombre != null -> !valide(nombre)
            zeroVide -> texte.isNotBlank()
            else -> valeur != null
        },
        modifier = modifier
    )
}

/** Choix « Individu / Troupeau » à la création ou à la modification d'un animal. */
@Composable
fun SelecteurIndividuTroupeau(estTroupeau: Boolean, onChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(translate("troupeau.dossier"), fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 8.dp))
        listOf(false to "troupeau.individu", true to "troupeau.troupeauGroupe").forEach { (valeur, cle) ->
            LigneRadio(choisi = estTroupeau == valeur, onChoisir = { onChange(valeur) }) {
                Text(translate(cle), Modifier.padding(end = 16.dp))
            }
        }
    }
}

/** Groupe par défaut d'un nouveau troupeau, de l'espèce choisie jusque-là pour la fiche. */
fun typesTroupeauParDefaut(espece: Espece? = null): MutableList<TypeAnimalTroupeau> = mutableListOf(
    TypeAnimalTroupeau(
        nom = translate("troupeau.adultes"),
        nombre = 1,
        poids = 0.0,
        espece = espece?.takeIf { it != Espece.INCONNUE }?.name
    )
)

/**
 * Groupes d'individus du troupeau : nom, nombre, poids moyen, espèce, race et sexe. Le troupeau
 * lui-même n'a ni espèce ni race : ce sont celles de ses individus. Nombre et poids sont les
 * valeurs par défaut des consultations ; référentiel et K se choisissent dans chaque consultation.
 * [manques] : ce qui est à renseigner dans un groupe avant d'enregistrer, signalé sous ses champs.
 */
@Composable
fun EditeurTypesTroupeau(
    types: List<TypeAnimalTroupeau>,
    onChange: (List<TypeAnimalTroupeau>) -> Unit,
    modifier: Modifier = Modifier,
    manques: (TypeAnimalTroupeau) -> Set<ManqueDeGroupe> = { emptySet() }
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = translate("troupeau.individusDuTroupeau", types.sumOf { it.nombre.coerceAtLeast(0) }.toString()),
            fontWeight = FontWeight.Bold
        )
        types.forEach { type ->
            key(type.id) {
                EditeurDeGroupe(
                    type = type,
                    manques = manques(type),
                    onChange = { nouveau -> onChange(types.map { if (it.id == type.id) nouveau else it }) },
                    onRetirer = if (types.size > 1) ({ onChange(types.filterNot { it.id == type.id }) }) else null
                )
            }
        }
        TextButton(
            onClick = {
                // Nouveau groupe : même espèce que le dernier
                val nom = translate("troupeau.groupeNumero", (types.size + 1).toString())
                onChange(types + TypeAnimalTroupeau(nom = nom, espece = types.lastOrNull()?.espece))
            }
        ) {
            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
            Text(" " + translate("troupeau.ajouterGroupe"))
        }
    }
}

/** Description d'un groupe d'individus ; [onRetirer] null : le seul groupe du troupeau ne se retire pas. */
@Composable
private fun EditeurDeGroupe(
    type: TypeAnimalTroupeau,
    manques: Set<ManqueDeGroupe>,
    onChange: (TypeAnimalTroupeau) -> Unit,
    onRetirer: (() -> Unit)?
) = CarteDeGroupe {
    val espacement = Arrangement.spacedBy(4.dp)
    var nom by remember { mutableStateOf(type.nom) }

    @Composable
    fun Nom(modifier: Modifier) = ChampTexte(
        value = nom,
        onValueChange = {
            nom = it
            onChange(type.copy(nom = it))
        },
        label = { Text(translate("troupeau.nomGroupe"), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        singleLine = true,
        modifier = modifier
    )

    @Composable
    fun Retirer() = IconButton(
        onClick = { onRetirer?.invoke() },
        enabled = onRetirer != null,
        modifier = Modifier.size(if (LocalEcranTactile.current) 48.dp else 32.dp)
    ) { Icon(Icons.Default.Close, translate("troupeau.retirerGroupe"), Modifier.size(16.dp)) }

    @Composable
    fun Nombre(modifier: Modifier) = ChampNombreTroupeau(
        label = translate("troupeau.nombre"),
        valeur = type.nombre.toDouble(),
        onValide = { onChange(type.copy(nombre = it.toInt())) },
        modifier = modifier,
        entier = true
    )

    @Composable
    fun Poids(modifier: Modifier) = ChampNombreTroupeau(
        label = translate("troupeau.poidsMoyen"),
        valeur = type.poids,
        onValide = { onChange(type.copy(poids = it)) },
        modifier = modifier,
        onVide = { onChange(type.copy(poids = 0.0)) },
        zeroVide = true,
        erreur = ManqueDeGroupe.POIDS in manques
    )

    BoxWithConstraints(Modifier.fillMaxWidth()) {
        if (maxWidth >= LARGEUR_GROUPE_SUR_UNE_LIGNE) {
            Row(horizontalArrangement = espacement, verticalAlignment = Alignment.CenterVertically) {
                Nom(Modifier.weight(1f))
                Nombre(Modifier.width(90.dp))
                Poids(Modifier.width(130.dp))
                Retirer()
            }
        } else Column(verticalArrangement = espacement) {
            Row(horizontalArrangement = espacement, verticalAlignment = Alignment.CenterVertically) {
                Nom(Modifier.weight(1f))
                if (onRetirer != null) Retirer()
            }
            Row(horizontalArrangement = espacement) {
                Nombre(Modifier.weight(1f))
                Poids(Modifier.weight(1f))
            }
        }
    }
    if (ManqueDeGroupe.POIDS in manques) AlerteTroupeau(translate("troupeau.poidsARenseigner"))
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.Bottom) {
        DropdownField(
            label = translate("animal.species"),
            selectedValue = type.especeEnum(),
            options = Espece.parStatut,
            onValueChange = { onChange(type.copy(espece = it.name)) },
            valueToString = { it.nomAvecStatut() },
            modifier = Modifier.weight(1f)
        )
        DropdownField(
            label = translate("animal.sex"),
            selectedValue = type.sexe(),
            options = Sex.entries.toList(),
            onValueChange = { onChange(type.copy(sexId = it.id)) },
            valueToString = { it.translateEnum() },
            modifier = Modifier.weight(1f)
        )
    }
    if (ManqueDeGroupe.ESPECE in manques) AlerteTroupeau(translate("troupeau.especeARenseigner"))
    BandeauxStatutEspeces(listOfNotNull(type.especeEnum()))
    // Sur sa propre ligne : ses suggestions s'ouvrent dessous. Affichée dans la langue de l'interface,
    // enregistrée seulement si elle est modifiée.
    var race by remember { mutableStateOf(traduireRace(type.race, type.especeEnum())) }
    ChampRace(
        value = race,
        onValueChange = {
            race = it
            onChange(type.copy(race = it))
        },
        espece = type.especeEnum(),
        label = translate("animal.breed"),
        modifier = Modifier.fillMaxWidth()
    )
}
