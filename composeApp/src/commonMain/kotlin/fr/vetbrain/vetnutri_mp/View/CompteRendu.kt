package fr.vetbrain.vetnutri_mp.View

import fr.vetbrain.vetnutri_mp.Data.AnimalEv
import fr.vetbrain.vetnutri_mp.Data.ConsultationEv
import fr.vetbrain.vetnutri_mp.Data.Ration
import fr.vetbrain.vetnutri_mp.Export.BlocsHtml
import fr.vetbrain.vetnutri_mp.Export.HtmlDocumentBuilder.formatAlimentDisplayName
import fr.vetbrain.vetnutri_mp.Export.HtmlSection
import fr.vetbrain.vetnutri_mp.Export.HtmlSectionParser
import fr.vetbrain.vetnutri_mp.Export.PractitionerInfo
import fr.vetbrain.vetnutri_mp.Export.TextBlock
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys.AnimalDetail
import fr.vetbrain.vetnutri_mp.Localization.deuxPoints
import fr.vetbrain.vetnutri_mp.Localization.nombreLisible
import fr.vetbrain.vetnutri_mp.Localization.traduireRace
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Utils.arrondirA
import fr.vetbrain.vetnutri_mp.Utils.echapperHtml
import fr.vetbrain.vetnutri_mp.Utils.enHtml
import fr.vetbrain.vetnutri_mp.Utils.enTexte

/** Clé de l'étiquette d'une information, et sa valeur. */
private typealias Champ = Pair<String, String?>

/** Compte rendu d'une consultation, à copier ([enTexte]) ou à imprimer ([enHtml]) ; un tiret dit ce qui manque. */
internal class CompteRendu(
    private val animal: AnimalEv,
    private val consultation: ConsultationEv?,
    private val praticien: PractitionerInfo?,
    private val saisie: SaisieOrdonnance
) {
    private val dossier: Champ = AnimalDetail.CR_LABEL_ANIMAL_ID to animal.id
    private val nom: Champ = AnimalDetail.CR_LABEL_NAME to animal.nom
    private val date: Champ = AnimalDetail.CR_LABEL_CONSULT_DATE to consultation?.date?.enTexte()

    private val identification: List<Champ> = listOf(
        nom,
        "animal.owner" to animal.ownerName,
        "animal.sex" to animal.sexe()?.translateEnum(),
        "animal.species" to animal.getEspece().translateEnum(),
        "animal.breed" to traduireRace(animal.race, animal.getEspece()),
        AnimalDetail.CR_LABEL_BIRTHDATE to animal.birthdate?.enTexte(),
        AnimalDetail.CR_LABEL_CONSULT_WEIGHT to
            consultation?.effectiveWeight?.let { translate(AnimalDetail.WEIGHT_KG_FORMAT, nombreLisible(it)) },
        AnimalDetail.CR_LABEL_UUID to animal.uuid
    )

    private val contact: List<Champ> = listOf(
        AnimalDetail.CR_LABEL_NAME to praticien?.nom,
        AnimalDetail.CR_LABEL_ORDER_NUMBER to praticien?.numeroOrdre,
        AnimalDetail.CR_LABEL_ADDRESS to praticien?.adressePostale,
        AnimalDetail.CR_LABEL_POSTAL_CODE to praticien?.codePostal,
        AnimalDetail.CR_LABEL_CITY to praticien?.ville,
        AnimalDetail.CR_LABEL_PHONE to praticien?.telephone,
        AnimalDetail.CR_LABEL_EMAIL to praticien?.email
    )

    private val rationsActuelles = consultation?.rations.orEmpty().filter { it.actual }
    private val rationsProposees = consultation?.rations.orEmpty().filter { !it.actual }

    /** Texte brut, pour le presse-papiers. */
    fun enTexte(): String = buildString {
        fun ligne(champ: Champ) = "${translate(champ.first)}${deuxPoints()} ${champ.second.ouTiret()}"
        fun partie(cle: String, contenu: String) {
            appendLine()
            appendLine(translate(cle))
            appendLine(contenu.ouTiret())
        }

        appendLine(translate(AnimalDetail.CR_TITLE))
        appendLine(ligne(dossier))
        appendLine(ligne(date))
        appendLine(ligne(AnimalDetail.CR_LABEL_CONSULT_OBJECT to consultation?.objectConsult))
        partie(AnimalDetail.CR_SECTION_IDENTIFICATION, identification.joinToString("\n", transform = ::ligne))
        partie(AnimalDetail.CR_SECTION_VET_CONTACT, contact.joinToString("\n", transform = ::ligne))
        partie(AnimalDetail.CR_SECTION_ANAMNESE, saisie.anamnese)
        partie(AnimalDetail.CR_EXAM_CLINIQUE, saisie.examenClinique)
        partie(AnimalDetail.CR_CURRENT_RATIONS, rationsActuelles.joinToString("\n\n", transform = ::rationEnTexte))
        partie(AnimalDetail.CR_KEY_NUTRITIONAL_FACTOR, saisie.facteurClef)
        partie(AnimalDetail.CR_PROPOSED_RATIONS, rationsProposees.joinToString("\n\n", transform = ::rationEnTexte))
        partie(AnimalDetail.CR_ADVICE_SECTION, saisie.conseils.joinToString("\n\n", transform = ::conseilEnTexte))
        partie(AnimalDetail.CR_ADDITIONAL_TEXT_SECTION, saisie.complement)
    }

    /** Page HTML, pour l'aperçu et le PDF. */
    fun enHtml(): String {
        fun champ(champ: Champ) =
            "<b>${BlocsHtml.etiquette(champ.first)}</b> ${champ.second.ouTiret().echapperHtml()}"
        fun rappel(gauche: Champ, droite: Champ) = "<div class='meta'>${champ(gauche)} | ${champ(droite)}</div>"
        fun section(cle: String, contenu: String) =
            "<div class='section'>\n<h2>${BlocsHtml.texte(cle)}</h2>\n$contenu\n</div>"
        fun champs(liste: List<Champ>) = liste.joinToString("\n") { "<div>${champ(it)}</div>" }
        fun texte(saisi: String) = "<p>${saisi.ouTiret().enHtml()}</p>"

        return listOf(
            "<html>\n<head>\n<style>\n$STYLE\n</style>\n</head>\n<body>",
            "<h1>${BlocsHtml.texte(AnimalDetail.CR_TITLE)}</h1>",
            rappel(dossier, nom),
            rappel(date, AnimalDetail.CR_LABEL_OBJECT_SHORT to consultation?.objectConsult),
            section(AnimalDetail.CR_SECTION_IDENTIFICATION, champs(identification)),
            section(AnimalDetail.CR_SECTION_VET_CONTACT, champs(contact)),
            section(AnimalDetail.CR_SECTION_ANAMNESE, texte(saisie.anamnese)),
            section(AnimalDetail.CR_EXAM_CLINIQUE, texte(saisie.examenClinique)),
            section(AnimalDetail.CR_CURRENT_RATIONS, cartes(rationsActuelles, ::rationEnHtml)),
            section(AnimalDetail.CR_KEY_NUTRITIONAL_FACTOR, texte(saisie.facteurClef)),
            section(AnimalDetail.CR_PROPOSED_RATIONS, cartes(rationsProposees, ::rationEnHtml)),
            section(AnimalDetail.CR_ADVICE_SECTION, cartes(saisie.conseils, ::conseilEnHtml)),
            section(AnimalDetail.CR_ADDITIONAL_TEXT_SECTION, texte(saisie.complement)),
            "</body>\n</html>"
        ).joinToString("\n")
    }

    private companion object {
        val STYLE = """
            body { font-family: Arial, sans-serif; color:#1f2937; margin:24px; }
            h1 { margin:0 0 8px 0; color:#0f172a; border-bottom:2px solid #0ea5e9; padding-bottom:8px; }
            h2 { margin:0 0 10px 0; color:#0f172a; }
            h3 { margin:0 0 8px 0; color:#1e3a8a; }
            .meta { color:#475569; margin-bottom:16px; }
            .section { margin:16px 0; padding:14px; border:1px solid #e2e8f0; border-radius:10px; background:#f8fafc; }
            .card { margin:10px 0; padding:10px; border:1px solid #cbd5e1; border-radius:8px; background:white; }
            .muted { color:#64748b; }
            table { width:100%; border-collapse:collapse; margin-top:6px; }
            th, td { border:1px solid #e2e8f0; padding:6px 8px; }
            th { background:#f1f5f9; text-align:left; }
        """.trimIndent()
    }
}

private fun String?.ouTiret(): String = this?.takeIf { it.isNotBlank() } ?: "-"

private fun nomDe(ration: Ration): String = ration.name.ifBlank { translate("commun.sansNom") }

/** Aliments d'une ration et leur masse, au dixième de gramme. */
private fun ingredients(ration: Ration): List<Pair<String, String>> = ration.alimentMutableList.map {
    formatAlimentDisplayName(it.aliment) to "${nombreLisible(arrondirA(it.quantite, 1))} g"
}

private fun rationEnTexte(ration: Ration): String {
    val lignes = ingredients(ration).map { (nom, masse) -> "- $nom${deuxPoints()} $masse" }
        .ifEmpty { listOf("- ${translate(AnimalDetail.CR_NO_INGREDIENT)}") }
    return "- ${nomDe(ration)}\n${lignes.joinToString("\n")}"
}

private fun conseilEnTexte(conseil: HtmlSection): String {
    val corps = conseil.content.blocks.joinToString("\n") { bloc ->
        when (bloc) {
            is TextBlock.Paragraph -> bloc.text
            is TextBlock.Heading -> bloc.text
            is TextBlock.ListBlock -> bloc.items.joinToString("\n") { "- $it" }
            is TextBlock.TableBlock ->
                (listOf(bloc.headers) + bloc.rows).map { it.joinToString(" | ") }
                    .filter { it.isNotBlank() }.joinToString("\n")
            is TextBlock.RawHtml -> bloc.html
        }
    }
    return "- ${conseil.title}\n${corps.ouTiret()}"
}

/** [elements] l'un sous l'autre, chacun dans sa carte écrite par [contenu] ; un tiret s'il n'y en a pas. */
private fun <T> cartes(elements: List<T>, contenu: (T) -> String): String =
    if (elements.isEmpty()) "<div class='muted'>-</div>"
    else elements.joinToString("\n") { "<div class='card'>\n${contenu(it)}\n</div>" }

private fun rationEnHtml(ration: Ration): String {
    val lignes = ingredients(ration).joinToString("\n") { (nom, masse) ->
        "<tr><td>${nom.echapperHtml()}</td><td style='text-align:right'>$masse</td></tr>"
    }.ifEmpty { "<tr><td colspan='2' class='muted'>${BlocsHtml.texte(AnimalDetail.CR_NO_INGREDIENT)}</td></tr>" }
    val titres = listOf(AnimalDetail.CR_INGREDIENT_LABEL, AnimalDetail.CR_QUANTITY_LABEL)
        .joinToString("") { "<th>${BlocsHtml.texte(it)}</th>" }
    return "<h3>${nomDe(ration).echapperHtml()}</h3>\n" +
        "<table>\n<thead><tr>$titres</tr></thead>\n<tbody>$lignes</tbody>\n</table>"
}

private fun conseilEnHtml(conseil: HtmlSection): String {
    val corps = HtmlSectionParser.parseContentToHtml(conseil.content).ifBlank { "<p class='muted'>-</p>" }
    return "<h3>${conseil.title.echapperHtml()}</h3>\n$corps"
}
