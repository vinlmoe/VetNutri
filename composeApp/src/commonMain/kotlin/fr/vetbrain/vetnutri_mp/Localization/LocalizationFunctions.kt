package fr.vetbrain.vetnutri_mp.Localization

import fr.vetbrain.vetnutri_mp.Data.CatalogueRaces
import fr.vetbrain.vetnutri_mp.Enumer.Espece
import fr.vetbrain.vetnutri_mp.Enumer.UnitEnum
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt

/** Texte de [key] dans la langue de l'interface ; [args] remplacent `%1$s`, `%2$s`… (`%1$d` pour un nombre). */
fun translate(key: String, vararg args: String): String =
    args.foldIndexed(LocalizationManager.translate(key)) { index, texte, arg ->
        texte.replace("%${index + 1}\$s", arg).replace("%${index + 1}\$d", arg)
    }

/**
 * Race telle qu'elle s'affiche dans la langue de l'interface : traduite si elle figure au catalogue
 * ([CatalogueRaces.traduire]), sinon telle qu'elle a été saisie. Lue dans une composition, elle suit
 * un changement de langue.
 */
fun traduireRace(race: String, espece: Espece?): String =
    CatalogueRaces.traduire(race, espece, LocalizationManager.currentLocale)

/** Le français a ses règles : virgule décimale, espace avant « : » et « % ». */
internal fun enFrancais(): Boolean = LocalizationManager.currentLocale == "fr"

/** Deux-points après une étiquette : espace avant en français (« Espèce : Chien »), pas en anglais. */
fun deuxPoints(): String = if (enFrancais()) " :" else ":"

/**
 * Poids ou autre nombre à lire, au centième, sans zéro inutile : « 30,5 » en français, « 30.5 » ailleurs.
 * Pas pour un champ de saisie.
 */
fun nombreLisible(valeur: Double): String = virguleDecimale(nombreCourt(valeur, 2))

/** Nombre déjà écrit, avec la virgule en français. */
internal fun virguleDecimale(nombre: String): String = if (enFrancais()) nombre.replace('.', ',') else nombre

/** « 40 % » en français, « 40% » ailleurs. */
fun pourcent(nombre: String): String = if (enFrancais()) "$nombre %" else "$nombre%"

fun pourcent(nombre: Int): String = pourcent(nombre.toString())

/**
 * Unité d'un nutriment dans la langue de l'interface : « UI » (vitamines A, D et E) s'écrit « IU » hors du français.
 * Pour l'affichage seulement : les fichiers et les codes gardent « UI ».
 */
fun uniteLisible(unite: String): String = if (unite == "UI") translate("unite.ui") else unite

/** Unité à afficher, par [uniteLisible]. */
val UnitEnum.symbole: String
    get() = uniteLisible(displayName)
