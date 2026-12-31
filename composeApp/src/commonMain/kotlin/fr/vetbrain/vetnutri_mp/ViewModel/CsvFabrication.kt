package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Data.ParametreCinetique
import fr.vetbrain.vetnutri_mp.Data.ResultatFabrication
import fr.vetbrain.vetnutri_mp.Data.TraceConstante
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.Csv
import fr.vetbrain.vetnutri_mp.Utils.nombreCourt

/**
 * Fabrication calculée, pour un tableur : formule, étapes, bactéries, composition puis provenance des constantes
 * ([traces]), en tableaux séparés par une ligne vide.
 */
internal fun csvFabrication(r: ResultatFabrication, traces: List<TraceConstante>): String =
    listOf(tableFormule(r), tableEtapes(r), tableBacteries(r), tableTeneurs(r), tableConstantes(traces))
        .joinToString("\n\n") { table -> table.joinToString("\n") { l -> l.joinToString(";") { Csv.champ(it) } } }

private fun tableFormule(r: ResultatFabrication): List<List<String>> =
    listOf(listOf("matiere_premiere", "etape", "part_pct", "masse_kg", "cout")) + r.recette.map { l ->
        listOf(
            l.matiere.nom,
            nomEtape(r.configuration.procede.etapes[l.matiere.etape]),
            nombreCourt(l.part, 4),
            nombreCourt(l.masse, 4),
            nombreOuVide(l.cout, 2)
        )
    }

private fun tableEtapes(r: ResultatFabrication): List<List<String>> = listOf(
    listOf(
        "etape", "milieu_C", "montee_min", "palier_min", "produit_max_C", "produit_sortie_C", "eau_ajoutee_kg",
        "eau_evaporee_kg", "masse_sortie_kg", "humidite_pct", "chaleur_utile_kWh"
    )
) + r.bilan.map { b ->
    val e = r.configuration.procede.etapes[b.etape]
    listOf(
        nomEtape(e),
        nombreCourt(e.consigne, 1),
        nombreCourt(e.montee, 2),
        nombreCourt(e.duree, 2),
        nombreCourt(r.profil.temperatureMax(b.etape), 1),
        nombreCourt(r.profil.temperatureSortie(b.etape), 1),
        nombreCourt(b.eauAjoutee, 3),
        nombreCourt(b.eauRetiree, 3),
        nombreCourt(b.masse, 3),
        nombreCourt(b.humidite, 2),
        nombreOuVide(r.chaleur.getOrNull(b.etape)?.total, 2)
    )
}

private fun tableBacteries(r: ResultatFabrication): List<List<String>> =
    listOf(listOf("bacterie", "reductions_decimales", "objectif", "avertissement")) + r.bacteries.germes.map { g ->
        listOf(
            translate("fabrication.germe.${g.germe.name}"),
            nombreReductions(g.total),
            nombreOuVide(g.objectif, 1),
            translate("fabrication.bacteries.pedagogique")
        )
    }

private fun tableTeneurs(r: ResultatFabrication): List<List<String>> = listOf(
    listOf(
        "nutriment", "unite", "teneur_100g", "sans_perte_100g", "conserve_pct", "teneur_1000kcal",
        "part_non_renseignee_pct", "fin_de_conservation_100g"
    )
) + r.teneurs.sortedBy { nomTraduitNutriment(it.nutriment) }.map { t ->
    listOf(
        nomTraduitNutriment(t.nutriment),
        t.nutriment.ue.displayName,
        nombreCourt(t.valeur, 5),
        nombreCourt(t.sansPerte, 5),
        nombreCourt(t.retention * 100.0, 2),
        if (r.energie > 0.0) nombreCourt(t.valeur / r.energie * 1000.0, 5) else "",
        nombreCourt(t.partInconnue, 2),
        nombreCourt(t.enFinDeConservation, 5)
    )
}

private fun tableConstantes(traces: List<TraceConstante>): List<List<String>> = listOf(
    listOf("constante", "nutriment", "valeur", "valeur_proposee", "source", "lecture", "adresse", "note")
) + traces.flatMap { t ->
    fun ligne(source: String, lecture: String = "", adresse: String = "") = listOf(
        translate("fabrication.parametre.${t.parametre.name}"),
        nomNutriment(t.nutriment),
        if (t.valeur == null && t.parametre == ParametreCinetique.PERTE) translate("fabrication.parametre.PERTE.etapes")
        else nombreOuVide(t.valeur, 3),
        nombreOuVide(t.proposee, 3),
        source, lecture, adresse, t.note
    )
    buildList {
        t.appuis.forEach { a ->
            val publication = a.publication
            add(
                ligne(
                    publication.citationCourte + " - " + publication.titre,
                    translate("fabrication.lecture.${a.lecture.name}"),
                    publication.adresse
                )
            )
        }
        t.citation?.let { add(ligne(it.completeRef.ifBlank { it.toString() })) }
        if (t.sansSource) add(ligne(translate("fabrication.publications.sansSource")))
    }
}

private fun nombreOuVide(v: Double?, decimales: Int): String = v?.let { nombreCourt(it, decimales) }.orEmpty()
