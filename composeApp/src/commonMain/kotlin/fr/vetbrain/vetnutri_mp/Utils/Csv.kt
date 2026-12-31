package fr.vetbrain.vetnutri_mp.Utils

/**
 * Lecture d'un CSV, et écriture des cellules d'un CSV destiné à un tableur.
 *
 * Un tableur évalue comme une formule toute cellule qui commence par `=`, `+`, `-` ou `@` (ou par
 * une tabulation ou un retour chariot suivis d'un de ces signes) : un nom d'animal, un numéro
 * d'étudiant ou un nom d'aliment écrit par quelqu'un d'autre pourrait ainsi lire d'autres cellules
 * ou appeler une adresse externe à l'ouverture du fichier. Toute cellule de texte passe donc par
 * [neutraliser] (apostrophe en tête, que le tableur affiche comme du texte). Les nombres, signe
 * compris, restent des nombres.
 */
object Csv {
    private const val SIGNES = "=+-@\t\r"

    /** [valeur] précédée d'une apostrophe si un tableur la lirait comme une formule. */
    fun neutraliser(valeur: String): String {
        if (valeur.isEmpty() || valeur[0] !in SIGNES) return valeur
        if (estUnNombre(valeur)) return valeur
        return "'$valeur"
    }

    /** Inverse de [neutraliser], pour relire un fichier écrit par l'application. */
    fun retirerNeutralisation(valeur: String): String =
            if (valeur.length >= 2 && valeur[0] == '\'' && valeur[1] in SIGNES) valeur.substring(1) else valeur

    /**
     * Cellule prête à écrire : neutralisée, et entre guillemets si elle contient le séparateur,
     * un guillemet ou un saut de ligne ([toujoursEntreGuillemets] : dans tous les cas).
     */
    fun champ(valeur: String, separateur: Char = ';', toujoursEntreGuillemets: Boolean = false): String {
        val v = neutraliser(valeur)
        val aProteger = toujoursEntreGuillemets || v.any { it == separateur || it == '"' || it == '\n' || it == '\r' }
        return if (aProteger) "\"" + v.replace("\"", "\"\"") + "\"" else v
    }

    /**
     * Lignes non vides de [contenu], en cellules. Entre guillemets, une cellule garde séparateurs et retours à la
     * ligne, et un guillemet doublé en vaut un ; la neutralisation n'est pas retirée.
     */
    fun lignes(contenu: String, separateur: Char = ';'): List<List<String>> = buildList {
        var cellules = mutableListOf<String>()
        val cellule = StringBuilder()
        var guillemets = false

        fun finirCellule() {
            cellules.add(cellule.toString())
            cellule.clear()
        }

        fun finirLigne() {
            finirCellule()
            if (cellules.size > 1 || cellules[0].isNotBlank()) add(cellules)
            cellules = mutableListOf()
        }

        var i = 0
        while (i < contenu.length) {
            val c = contenu[i]
            when {
                c == '"' && guillemets && contenu.getOrNull(i + 1) == '"' -> {
                    cellule.append(c)
                    i++
                }
                c == '"' -> guillemets = !guillemets
                guillemets -> cellule.append(c)
                c == separateur -> finirCellule()
                c == '\n' || c == '\r' -> finirLigne()
                else -> cellule.append(c)
            }
            i++
        }
        finirLigne()
    }

    private fun estUnNombre(valeur: String): Boolean {
        val v = valeur.trim().replace(',', '.')
        // toDoubleOrNull accepte « NaN », « Infinity » et les suffixes d/f de la JVM : chiffres seulement.
        return v.all { it.isDigit() || it == '.' || it == '-' || it == '+' || it == 'e' || it == 'E' } &&
                v.any { it.isDigit() } && v.toDoubleOrNull() != null
    }
}
