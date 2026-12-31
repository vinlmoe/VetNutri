package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Localization.translate

/**
 * Fichiers échangés avec les macros de Word et de PowerPoint : une demande et sa réponse portent le même numéro. Les
 * macros déjà installées lisent ces noms et ces lignes : voir `commun.bas`.
 */
internal object ProtocoleOffice {
    const val DEMANDE = ".demande"

    /** Demande prise par le logiciel, qui l'a renommée. */
    const val RECU = ".recu"
    const val REPONSE = ".reponse"
    const val ABANDON = ".abandon"

    /** Fichier en cours d'écriture. */
    const val NOUVEAU = ".nouveau"

    /** Présent tant que le logiciel est ouvert. */
    const val OUVERT = "ouvert.txt"

    /** Adresse du logiciel, qu'une macro lance s'il est fermé. */
    const val PROGRAMME = "programme.txt"

    /** Première ligne d'une réponse. */
    const val OK = "OK"
    const val ANNULE = "ANNULE"
    const val ERREUR = "ERREUR"

    private const val RANGEE = '\u001e'
    private const val CELLULE = '\u001f'

    /** Saut de ligne à l'intérieur d'un paragraphe d'Office. */
    private const val SAUT = '\u000b'
    private val FICHIER = Regex("""\d+(-figure\d+\.png|\.demande|\.recu|\.reponse|\.abandon|\.nouveau)""")
    private val CARACTERE_CODE = Regex("""\\u([0-9A-Fa-f]{4})""")

    /** Vrai pour le fichier d'une demande, et non pour un réglage gardé dans le même dossier. */
    fun estUnEchange(nom: String): Boolean = FICHIER.matches(nom)

    /**
     * Une ligne de la réponse : ni tabulation, ni saut de ligne, ni caractère de commande dans un texte (Word prend
     * le 7 pour une fin de cellule), sauf ceux qui séparent les rangées et les cellules d'un tableau.
     */
    fun ligne(vararg colonnes: String): String = colonnes.joinToString("\t") { c ->
        c.replace('\t', ' ').replace("\r\n", "\n").replace('\n', SAUT).replace('\r', SAUT)
            .filterNot { it < ' ' && it != SAUT && it != RANGEE && it != CELLULE }
    }

    /**
     * Tableau en une ligne : alignements (« g » ou « d » par colonne), puis rangées séparées par le caractère 30,
     * cellules par le caractère 31. Première lettre d'une rangée : E en-tête, G intertitre, L ligne, T total, N note.
     */
    fun ligneTableau(code: String, nom: String, description: String, tableau: TableauModule?): String {
        val t = tableau ?: TableauModule(
            description, listOf(Colonne("")), listOf(LigneTableau(listOf(translate("documents.tableau.vide"))))
        )
        fun rangee(sorte: Char, cellules: List<String>) =
            sorte + cellules.joinToString("$CELLULE") { c -> c.filterNot { it == RANGEE || it == CELLULE } }

        val rangees = buildList {
            if (t.avecEntetes) add(rangee('E', t.colonnes.map { it.entete }))
            t.lignes.forEachIndexed { i, l ->
                t.intertitre(i)?.let { add(rangee('G', listOf(it))) }
                add(rangee(if (l.gras) 'T' else 'L', l.cellules))
            }
            t.notes.forEach { add(rangee('N', listOf(it))) }
        }
        val alignements = t.colonnes.joinToString("") { if (it.aDroite) "d" else "g" }
        return ligne("tableau", code, nom, description, alignements, rangees.joinToString("$RANGEE"))
    }

    /**
     * Texte réduit aux caractères imprimables de l'ASCII, sur une seule ligne : aucun intermédiaire ne peut
     * l'abîmer.
     */
    fun coder(texte: String): String = buildString(texte.length) {
        texte.forEach { if (it.code in 32..126 && it != '\\') append(it) else append("\\u%04X".format(it.code)) }
    }

    fun decoder(texte: String): String =
        CARACTERE_CODE.replace(texte) { Char(it.groupValues[1].toInt(16)).toString() }
}

/** Demande d'une macro : lignes « nom=colonnes », colonnes séparées par une tabulation. */
internal class DemandeOffice(texte: String) {
    private val lignes = texte.lines().filter { '=' in it }
        .map { it.substringBefore('=') to it.substringAfter('=').split('\t') }

    val module: String = premiere("module")
    val action: String = premiere("action")

    /** Code de l'animal près duquel insérer. */
    val courant: String = premiere("courant")
    val documents: List<DossierDocument> = colonnes("dossier", 4)
        .map { (code, animal, consultation, libelle) -> DossierDocument(code, animal, consultation, libelle) }
    val elements: List<ElementDocument> = colonnes("element", 3)
        .mapNotNull { (code, genre, nom) -> Genre.lire(genre)?.let { ElementDocument(code, it, nom) } }.distinct()

    /** Les [n] premières colonnes de chaque ligne de ce nom ; vides si elles manquent. */
    private fun colonnes(nom: String, n: Int): List<List<String>> =
        lignes.filter { it.first == nom }.map { (_, c) -> List(n) { c.getOrElse(it) { "" } } }

    private fun premiere(nom: String): String = lignes.firstOrNull { it.first == nom }?.second?.first().orEmpty()
}
