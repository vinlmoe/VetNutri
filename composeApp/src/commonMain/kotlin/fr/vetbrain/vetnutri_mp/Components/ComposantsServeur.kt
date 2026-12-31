package fr.vetbrain.vetnutri_mp.Components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.ButtonDefaults
import androidx.compose.material.Card
import androidx.compose.material.CircularProgressIndicator
import androidx.compose.material.LinearProgressIndicator
import androidx.compose.material.MaterialTheme
import androidx.compose.material.OutlinedButton
import androidx.compose.material.Text
import androidx.compose.material.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Theme.AppSizes
import fr.vetbrain.vetnutri_mp.Theme.VetNutriColors

/** Bouton à contour d'une action secondaire ; [destructif] : texte rouge. */
@Composable
internal fun BoutonContour(texte: String, actif: Boolean = true, destructif: Boolean = false, onClick: () -> Unit) =
        OutlinedButton(
                onClick = onClick, enabled = actif,
                colors = if (destructif) ButtonDefaults.outlinedButtonColors(contentColor = VetNutriColors.Error)
                else ButtonDefaults.outlinedButtonColors()
        ) { Text(texte) }

/** Bouton sans fond ; [destructif] : texte rouge, même désactivé. */
@Composable
internal fun BoutonTexte(texte: String, actif: Boolean = true, destructif: Boolean = false, onClick: () -> Unit) =
        TextButton(onClick = onClick, enabled = actif) {
            Text(texte, color = if (destructif) VetNutriColors.Error else Color.Unspecified)
        }

/** Barre d'attente sur toute la largeur. */
@Composable
internal fun AttenteLigne(enCours: Boolean) {
    if (enCours) LinearProgressIndicator(Modifier.fillMaxWidth(), color = VetNutriColors.Primary)
}

/** Attente discrète dans la barre de titre. */
@Composable
internal fun AttenteBarre(enCours: Boolean) {
    if (enCours) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = VetNutriColors.Primary)
}

/** Erreur ou avertissement, en rouge. */
@Composable
internal fun TexteErreur(texte: String) =
        Text(texte, color = VetNutriColors.Error, style = MaterialTheme.typography.body2)

/** Résultat de la dernière action, puis son erreur. */
@Composable
internal fun MessagesEcran(message: String?, erreur: String?) {
    message?.let { Text(it, color = VetNutriColors.Primary, style = MaterialTheme.typography.body2) }
    erreur?.let { TexteErreur(it) }
}

/** Carte de l'erreur ou du résultat de la dernière action, jusqu'à ce qu'on la ferme. */
@Composable
internal fun CarteMessage(message: String?, erreur: String?, onFermer: () -> Unit) {
    val texte = erreur ?: message ?: return
    val couleur = if (erreur != null) VetNutriColors.Error else VetNutriColors.Primary
    Card(Modifier.fillMaxWidth(), elevation = 0.dp, border = BorderStroke(1.dp, couleur)) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(texte, color = couleur, style = MaterialTheme.typography.body2, modifier = Modifier.weight(1f))
            BoutonTexte(translate("general.close"), onClick = onFermer)
        }
    }
}

/** Carte d'une partie d'écran : titre, [action] à sa droite, [aide], puis contenu. */
@Composable
internal fun CarteTitree(
        titre: String,
        aide: String? = null,
        action: @Composable RowScope.() -> Unit = {},
        contenu: @Composable ColumnScope.() -> Unit
) = Card(
        Modifier.fillMaxWidth(), elevation = 0.dp,
        border = BorderStroke(1.dp, VetNutriColors.Primary.copy(alpha = 0.25f))
) {
    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                    titre, Modifier.weight(1f), VetNutriColors.PrimaryVariant, fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.subtitle1
            )
            action()
        }
        if (aide != null) TexteDiscret(aide)
        contenu()
    }
}

/** Titre d'une partie de section, par sa clé de traduction. */
@Composable
internal fun TitrePartie(cle: String) =
        Text(translate(cle), style = MaterialTheme.typography.subtitle2, fontWeight = FontWeight.Bold)

/** [libelle] à gauche, [valeur] à droite. */
@Composable
internal fun LigneValeur(libelle: String, valeur: String, couleur: Color = Color.Unspecified) =
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)) {
            Text(libelle, Modifier.weight(1f), style = MaterialTheme.typography.body2)
            Text(valeur, color = couleur, style = MaterialTheme.typography.body2, fontWeight = FontWeight.Medium)
        }

/** Rangée de boutons qui défile quand elle dépasse la largeur. */
@Composable
internal fun RangeeDefilante(contenu: @Composable RowScope.() -> Unit) = Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall), content = contenu
)

/** Champ d'une ligne, étiqueté par la clé [cle], limité à [maximum] caractères. */
@Composable
internal fun ChampLigne(
        cle: String,
        valeur: String,
        maximum: Int = Int.MAX_VALUE,
        modifier: Modifier = Modifier.fillMaxWidth(),
        actif: Boolean = true,
        clavier: KeyboardType = KeyboardType.Unspecified,
        majuscules: KeyboardCapitalization = KeyboardCapitalization.Unspecified,
        transformation: VisualTransformation = VisualTransformation.None,
        onChange: (String) -> Unit
) = ChampTexte(
        value = valeur, onValueChange = { onChange(it.take(maximum)) }, singleLine = true, enabled = actif,
        label = { Text(translate(cle)) }, visualTransformation = transformation,
        keyboardOptions = KeyboardOptions(majuscules, keyboardType = clavier), modifier = modifier
)

/** Mot de passe masqué ; par défaut, celui redemandé avant une action sensible du compte. */
@Composable
internal fun ChampMotDePasse(
        valeur: String, cle: String = "commun.motDePasse", actif: Boolean = true, onChange: (String) -> Unit
) = ChampLigne(
        cle, valeur, actif = actif, clavier = KeyboardType.Password, transformation = PasswordVisualTransformation(),
        onChange = onChange
)

/** Choix unique parmi [valeurs], un par ligne, libellés par `prefixe.valeur`. */
@Composable
internal fun ChoixUnique(valeurs: List<String>, choisi: String, prefixe: String, onChoisir: (String) -> Unit) {
    valeurs.forEach { valeur ->
        LigneRadio(
                translate("$prefixe.$valeur"), choisi == valeur, { onChoisir(valeur) }, Modifier.fillMaxWidth()
        )
    }
}

/**
 * Formulaire en dialogue : [champs] défilants suivis de l'[erreur] du serveur, boutons [confirmer] et
 * [annuler].
 */
@Composable
internal fun DialogueFormulaire(
        titre: String,
        confirmer: String,
        actif: Boolean,
        onFermer: () -> Unit,
        onConfirmer: () -> Unit,
        erreur: String? = null,
        destructif: Boolean = false,
        annuler: String = translate("general.cancel"),
        champs: @Composable ColumnScope.() -> Unit
) = AppAlertDialog(
        onDismissRequest = onFermer,
        title = { Text(titre) },
        text = {
            Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(AppSizes.paddingSmall)
            ) {
                champs()
                erreur?.let { TexteErreur(it) }
            }
        },
        confirmButton = { BoutonPrincipal(confirmer, enabled = actif, destructif = destructif, onClick = onConfirmer) },
        dismissButton = { BoutonTexte(annuler, onClick = onFermer) }
)
