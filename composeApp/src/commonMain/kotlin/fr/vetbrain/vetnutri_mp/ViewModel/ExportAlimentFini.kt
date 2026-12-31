package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.AlimentEv
import fr.vetbrain.vetnutri_mp.Data.ApiEnvelope
import fr.vetbrain.vetnutri_mp.Data.BiblioRef
import fr.vetbrain.vetnutri_mp.Data.ResultatFabrication
import fr.vetbrain.vetnutri_mp.Data.TeneurProduit
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.nutrimentsPersonnelsCites
import fr.vetbrain.vetnutri_mp.Data.toApi
import fr.vetbrain.vetnutri_mp.Enumer.AAEnum
import fr.vetbrain.vetnutri_mp.Enumer.NutrientLipid
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMacro
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMin
import fr.vetbrain.vetnutri_mp.Enumer.NutrientVitam
import fr.vetbrain.vetnutri_mp.Export.ExportData
import fr.vetbrain.vetnutri_mp.Export.FicheAliment
import fr.vetbrain.vetnutri_mp.Export.SectionFiche
import fr.vetbrain.vetnutri_mp.Localization.pourcent
import fr.vetbrain.vetnutri_mp.Localization.symbole
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Localization.translateEnum
import fr.vetbrain.vetnutri_mp.Service.AlimentExcelService
import fr.vetbrain.vetnutri_mp.Utils.Recherche
import fr.vetbrain.vetnutri_mp.Utils.aujourdhui
import fr.vetbrain.vetnutri_mp.Utils.maintenantMs
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt

/** Formats d'export du produit fini. */
enum class FormatAlimentFini {
    /** Fichier JSON de l'application : s'importe dans une autre base, bibliographie comprise. */
    VETNUTRI,
    /** Tableur, au format de l'import CSV des aliments. */
    TABLEUR,
    /** Fiche à lire ou à remettre. */
    FICHE
}

/** Produit fini prêt à être écrit par la plateforme. */
sealed interface ExportAlimentFini {
    val nomFichier: String

    data class Json(val enveloppe: ApiEnvelope, override val nomFichier: String) : ExportAlimentFini
    data class Csv(val texte: String, override val nomFichier: String) : ExportAlimentFini
    data class Pdf(val donnees: ExportData, override val nomFichier: String) : ExportAlimentFini
}

/** Fiche du produit fini, pertes déduites ; [avecPartielles] y garde les teneurs incomplètes, et le dit. */
internal fun alimentFini(
    r: ResultatFabrication, uuid: String, nom: String, avecPartielles: Boolean, publications: List<BiblioRef>
): AlimentEv {
    val partielles = r.teneurs.filter { it.partielle }.map { it.nutriment }
    val retirees = if (avecPartielles) emptySet() else partielles.toSet()
    val note = if (!avecPartielles || partielles.isEmpty()) ""
    else " — " + translate("fabrication.fichePartielles", partielles.joinToString { nomTraduitNutriment(it) })
    return r.produit.copy(
        uuid = uuid,
        nom = nom,
        ingredients = ingredientsFabrication(r) + note,
        especes = r.configuration.references.map { it.espece.id }.distinct().toMutableList(),
        valMap = r.produit.valMap.filterKeys { it !in retirees }.toMutableMap(),
        biblioRefs = publications,
        lastUpdateDate = aujourdhui().toString()
    )
}

/** Met le produit fini dans ce [format]. */
internal fun exporterAlimentFini(
    r: ResultatFabrication, aliment: AlimentEv, format: FormatAlimentFini
): ExportAlimentFini {
    val nom = aliment.nom.orEmpty()
    val base = nomFichierAliment(nom)
    return when (format) {
        FormatAlimentFini.VETNUTRI -> ExportAlimentFini.Json(
            ApiEnvelope(
                version = "2.0.0",
                generatedAtEpochMs = maintenantMs(),
                animals = emptyList(),
                foods = listOf(aliment.toApi()),
                biblioRefs = aliment.biblioRefs.map { it.toApi() },
                customNutrients = nutrimentsPersonnelsCites(listOf(aliment.toApi()))
            ),
            "$base.json"
        )
        FormatAlimentFini.TABLEUR ->
            ExportAlimentFini.Csv(AlimentExcelService().exportToCsv(listOf(aliment)), "$base.csv")
        FormatAlimentFini.FICHE -> ExportAlimentFini.Pdf(
            ExportData(
                animal = null, ration = null, reference = null, title = nom, fiche = ficheAlimentFini(r, aliment)
            ),
            "$base.pdf"
        )
    }
}

private val TIRETS = Regex("-+")

/** Nom de fichier tiré du nom de l'aliment, sans accent ni caractère réservé. */
internal fun nomFichierAliment(nom: String): String =
    Recherche.normaliser(nom)
        .map { if (it.isLetterOrDigit() && it.code < 128) it else '-' }.joinToString("")
        .replace(TIRETS, "-").trim('-').take(80).ifEmpty { "aliment" }

/** Matières premières par part décroissante du mélange de départ. */
internal fun ingredientsFabrication(r: ResultatFabrication): String =
    r.recette.filter { it.part > 0.0 }.sortedByDescending { it.part }
        .joinToString { "${it.matiere.nom} ${pourcent(nombreCourt(it.part, 2))}" }

private fun fiche(cle: String, vararg arguments: String): String = translate("fabrication.fiche.$cle", *arguments)

private fun entetes(vararg cles: String): List<String> = cles.map { fiche(it) }

/**
 * Fiche du produit fini. Elle dit aussi ce qui n'est pas conforme et ce qui n'est pas renseigné :
 * lue seule, loin de l'écran, elle ne doit pas passer pour un aliment validé.
 */
internal fun ficheAlimentFini(r: ResultatFabrication, aliment: AlimentEv): FicheAliment {
    val gardees = r.teneurs.filter { it.nutriment in aliment.valMap && it.sansPerte > 0.0 }
    val especes =
        r.configuration.references.map { it.espece }.distinct().joinToString { it.translateEnum().lowercase() }
    return FicheAliment(
        fiche(
            "sousTitre", especes, nombreCourt(r.energie, 0), nombreCourt(r.humidite, 1), aliment.lastUpdateDate ?: ""
        ),
        buildList {
            add(SectionFiche(fiche("ingredients"), ingredientsFabrication(r), remarque = fiche("ingredientsAide")))
            addAll(sectionsComposition(r, gardees))
            addAll(sectionsQuantites(r))
            add(sectionFabrication(r))
            add(sectionBacteries(r))
            if (r.configuration.conservation.agit) add(sectionStockage(r, gardees))
            add(sectionAVerifier(r))
            if (aliment.biblioRefs.isNotEmpty()) add(
                SectionFiche(
                    fiche("sources"),
                    texte = aliment.biblioRefs.joinToString("\n") { it.completeRef.ifBlank { it.toString() } }
                )
            )
        }
    )
}

/** Familles de nutriments de la fiche ; les autres nutriments viennent après, ensemble. */
private val FAMILLES = listOf<Pair<String, (TeneurProduit) -> Boolean>>(
    "constituants" to { it.nutriment is NutrientMain },
    "mineraux" to { it.nutriment is NutrientMacro || it.nutriment is NutrientMin },
    "vitamines" to { it.nutriment is NutrientVitam },
    "lipides" to { it.nutriment is NutrientLipid },
    "acidesAmines" to { it.nutriment is AAEnum }
)

/** Teneurs [gardees] dans l'aliment, un tableau par famille. */
private fun sectionsComposition(r: ResultatFabrication, gardees: List<TeneurProduit>): List<SectionFiche> {
    val classees = FAMILLES.map { (cle, critere) -> cle to gardees.filter(critere) }
    val autres = gardees - classees.flatMap { it.second }.toSet()
    return (classees + ("autres" to autres)).filter { it.second.isNotEmpty() }.map { (cle, teneurs) ->
        SectionFiche(
            fiche(cle),
            entetes = entetes("nutriment", "pour100g", "pour1000kcal", "conserve"),
            lignes = teneurs.sortedWith(compareBy({ it.nutriment.coef }, { nomTraduitNutriment(it.nutriment) }))
                .map { t ->
                    listOf(
                        nomTraduitNutriment(t.nutriment) + if (t.partielle) " *" else "",
                        t.avecUnite(t.valeur),
                        if (r.energie > 0.0) t.avecUnite(t.valeur / r.energie * 1000.0) else "",
                        pourcent(nombreCourt(t.retention * 100.0, if (t.retention > 0.99) 1 else 0))
                    )
                },
            remarque = if (teneurs.any { it.partielle }) fiche("partielle") else ""
        )
    }
}

private fun TeneurProduit.avecUnite(valeur: Double): String =
    nombreSignificatif(valeur) + " " + nutriment.ue.symbole

/** Quantité par jour si le produit est donné seul : un tableau poids × K par référentiel. */
private fun sectionsQuantites(r: ResultatFabrication): List<SectionFiche> =
    r.conformites.groupBy { it.reference }.map { (reference, lignes) ->
        val k = lignes.map { it.k }.distinct()
        SectionFiche(
            fiche("quantites", reference.nom),
            entetes = listOf(fiche("poids")) + k.map { "K " + nombreCourt(it, 2) },
            lignes = lignes.groupBy { it.poids }.map { (poids, parK) ->
                listOf(nombreCourt(poids, 1) + " kg") +
                    k.map { x -> parK.firstOrNull { it.k == x }?.let { nombreCourt(it.quantite, 0) } ?: "" }
            },
            remarque = fiche("quantitesAide")
        )
    }

/** Réglage de chaque étape et état du produit à sa sortie. */
private fun sectionFabrication(r: ResultatFabrication) = SectionFiche(
    fiche("fabrication"),
    entetes = entetes("etape", "milieu", "duree", "produitMax", "humidite"),
    lignes = r.bilan.map { b ->
        val e = r.configuration.procede.etapes[b.etape]
        listOf(
            "${b.etape + 1}. ${nomEtape(e)}",
            nombreCourt(e.consigne, 1) + " °C",
            nombreCourt(e.dureeTotale, 1) + " min",
            nombreCourt(r.profil.temperatureMax(b.etape), 1) + " °C",
            pourcent(nombreCourt(b.humidite, 1))
        )
    }
)

/** Réduction des bactéries : une lecture pédagogique, dite comme telle. */
private fun sectionBacteries(r: ResultatFabrication) = SectionFiche(
    translate("fabrication.bacteries.titre"),
    entetes = entetes("bacterie", "reductions", "objectif"),
    lignes = r.bacteries.germes.map { g ->
        listOf(
            translate("fabrication.germe.${g.germe.name}"),
            nombreReductions(g.total),
            g.objectif?.let { nombreCourt(it, 1) } ?: ""
        )
    },
    remarque = translate("fabrication.bacteries.pedagogique")
)

/** Ce que le stockage fait perdre, le plus fragile d'abord. */
private fun sectionStockage(r: ResultatFabrication, gardees: List<TeneurProduit>): SectionFiche {
    val stockage = r.configuration.conservation
    return SectionFiche(
        translate(
            "fabrication.conservation.resultat", nombreCourt(stockage.mois, 1), nombreCourt(stockage.temperature, 0)
        ),
        entetes = entetes("nutriment", "pour100g", "finConservation"),
        lignes = gardees.filter { it.retentionConservation < 1.0 }.sortedBy { it.retentionConservation }.map {
            listOf(nomTraduitNutriment(it.nutriment), it.avecUnite(it.valeur), it.avecUnite(it.enFinDeConservation))
        },
        remarque = translate("fabrication.conservation.resultatAide")
    )
}

/** Ce qui reste à corriger ou à vérifier : seuils manqués, avis, pertes choisies par l'utilisateur. */
private fun sectionAVerifier(r: ResultatFabrication): SectionFiche {
    val manques = r.seuilsManques.map { it.seuil }.map {
        nomTraduitNutriment(it.nutriment) + " · " + translate("multiration.niveau.${it.niveau.name}") +
            " (${it.reference.nom})"
    }.distinct()
    val seuils = r.seuils.size.toString()
    val pertesSaisies = r.configuration.cinetiques.filter { it.agit && it.perteSaisie }
    return SectionFiche(
        fiche("verifier"),
        texte = buildList {
            if (manques.isEmpty()) add(fiche("conforme", seuils))
            else add(fiche("manques", manques.size.toString(), seuils, manques.joinToString()))
            r.avis.filter { it.alerte }.forEach { add(it.texte) }
            if (pertesSaisies.isNotEmpty())
                add(fiche("pertesSaisies", pertesSaisies.joinToString { nomNutriment(it.nutriment) }))
        }.joinToString("\n"),
        remarque = fiche("portee")
    )
}
