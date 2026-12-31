package fr.vetbrain.vetnutri_mp.Data

import fr.vetbrain.vetnutri_mp.Utils.Csv

/**
 * Copies d'un export CSV Moodle (« Réponses » d'un test) : une ligne par étudiant dont la réponse, l'enregistrement
 * jsonbin de sa copie, n'est pas vide. Liste vide si aucune colonne de réponse n'est reconnue.
 */
internal fun lireCsvMoodle(contenu: String): List<ExamCsvRow> {
    val texte = contenu.removePrefix("\uFEFF")
    val lignes = Csv.lignes(texte, separateurCsv(texte)).filter { ligne -> ligne.any { it.isNotBlank() } }
    val entetes = lignes.firstOrNull()?.map { it.trim().lowercase().replace("\"", "").replace('é', 'e') }.orEmpty()
    val colonneReponse = entetes.indexOfFirst {
        it == "bin_id" || it.startsWith("reponse") || (it.contains("reponse") && it.contains("1"))
    }
    if (colonneReponse < 0) return emptyList()
    val colonneNom = entetes.indexOfFirst { it.contains("nom de famille") || it == "nom" }
    val colonnePrenom = entetes.indexOfFirst { it.contains("prenom") }
    val colonneCourriel = entetes.indexOfFirst { it.contains("courriel") || it.contains("email") }

    return lignes.drop(1).mapNotNull { ligne ->
        fun valeur(colonne: Int) = ligne.getOrNull(colonne)?.trim().orEmpty()
        val copie = valeur(colonneReponse).trim('"')
        if (copie.isBlank()) null
        else ExamCsvRow(valeur(colonneNom), valeur(colonnePrenom), valeur(colonneCourriel), copie)
    }
}

/** « ; » ou « , » : le plus fréquent dans la ligne d'en-tête, hors guillemets. */
private fun separateurCsv(texte: String): Char {
    var guillemets = false
    var virgules = 0
    var pointsVirgules = 0
    for (c in texte.trimStart()) {
        when {
            c == '"' -> guillemets = !guillemets
            guillemets -> Unit
            c == '\n' || c == '\r' -> break
            c == ',' -> virgules++
            c == ';' -> pointsVirgules++
        }
    }
    return if (pointsVirgules > virgules) ';' else ','
}
