package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Localization.LocalizationManager
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.Utils.AppLog
import fr.vetbrain.vetnutri_mp.Utils.Csv
import fr.vetbrain.vetnutri_mp.Utils.rethrowIfCancellation
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDate

/** Appel d'un document LaTeX : l'animal, et la figure ou le tableau s'il n'est pas de ceux préparés d'office. */
internal data class DemandeLatex(
    val animal: String = "", val consultation: String = "", val figure: String = "", val tableau: String = ""
)

/**
 * Écrit dans [dossier] (le dossier « vetnutri » d'un document) ce que vetnutri.sty y lit : un sous-dossier par
 * consultation, `index.tex` qui l'associe aux mots du document, et ce qui ne parle d'aucun animal. Rien n'est
 * refait tant que la base n'a pas changé, ni pendant la même compilation ([faits]) : LuaLaTeX s'arrête si une
 * figure change après qu'il l'a lue.
 */
internal class EcritureLatex(
    private val source: SourceModules, private val enregistres: Enregistres, private val dossier: File,
    private val faits: MutableSet<String> = mutableSetOf()
) {
    private val index = File(dossier, "index.tex")

    /** Prépare tout ce que le document [tex] appelle ; rend les erreurs, à montrer. */
    suspend fun preparer(tex: File): List<String> = demandes(tex.readText()).mapNotNull {
        try {
            repondre(it)
        } catch (e: Exception) {
            e.rethrowIfCancellation()
            AppLog.w(TAG, "Document LaTeX : ${e.message}", e)
            translate("documents.erreur.interne")
        }
    }.distinct()

    /** Répond à [demande] ; une erreur est rendue, et écrite dans le dossier, où le document la montre. */
    suspend fun repondre(demande: DemandeLatex): String? {
        dossier.mkdirs()
        val erreur = File(dossier, "erreur.tex")
        return try {
            preparer(demande)
            erreur.delete()
            null
        } catch (e: ErreurModule) {
            val message = e.message.orEmpty()
            erreur.writeText("\\vnerreur{${message.replace(RESERVES, " ").trim()}}\n")
            message
        }
    }

    private suspend fun preparer(d: DemandeLatex) {
        val nom = d.figure.ifEmpty { d.tableau }
        if (ContenuLibre.est(nom)) {
            return ecrireLibre(if (d.figure.isNotEmpty()) Genre.FIGURE else Genre.TABLEAU, nom)
        }
        val (consultation, sortie) = consultation(d)
        val pdf = File(sortie, "$FIGURES/${d.figure}.pdf")
        if (d.figure.isNotEmpty() && !pdf.isFile) {
            val x = consultation ?: ouvrir(d)
            (x.figure(d.figure) { source.historique(x) } ?: figureVide()).ecrirePdf(pdf)
        }
    }

    private suspend fun ouvrir(d: DemandeLatex) = source.dossier(source.trouver(d.animal).id, d.consultation)

    /** Sous-dossier de la consultation, et son contenu s'il a fallu la relire. */
    private suspend fun consultation(demande: DemandeLatex): Pair<DossierConsultation?, File> {
        val debut = "\\vnassocier{${demande.animal}}{${demande.consultation}}{"
        val lignes = if (index.isFile) index.readLines() else emptyList()
        val empreinte = empreinte()
        lignes.firstOrNull { it.startsWith(debut) }?.let { ligne ->
            val connu = File(dossier, ligne.removePrefix(debut).removeSuffix("}"))
            if (connu.name in faits || estAJour(File(connu, EMPREINTE), empreinte)) {
                faits += connu.name
                return null to connu
            }
        }
        val d = ouvrir(demande)
        val sortie = sousDossier(d)
        if (faits.add(sortie.name)) {
            ecrireConsultation(d, sortie)
            File(sortie, CONSULTATION).writeText(d.consultation.uuid)
            File(sortie, EMPREINTE).writeText(empreinte.orEmpty())
        }
        val autres = lignes.filterNot { it.startsWith(debut) || it.isBlank() }
        index.writeText((autres + "$debut${sortie.name}}").joinToString("\n", postfix = "\n"))
        return d to sortie
    }

    /** « rex-2025-03-03 » ; deux animaux du même nom vus le même jour sont séparés par l'identifiant. */
    private fun sousDossier(d: DossierConsultation): File {
        val nom = listOfNotNull(nomEnTirets(d.animal.nom), d.consultation.date?.toString())
            .filter { it.isNotEmpty() }.joinToString("-").ifEmpty { "consultation" }
        val id = d.consultation.uuid
        val occupant = lireTexte(File(dossier, "$nom/$CONSULTATION"))
        val libre = occupant == null || occupant == id
        return File(dossier, if (libre) nom else "$nom-${id.filter { it.isLetterOrDigit() }.take(8)}")
    }

    private suspend fun ecrireConsultation(d: DossierConsultation, sortie: File) {
        val figures = File(sortie, FIGURES).apply { mkdirs() }
        val tableaux = File(sortie, TABLEAUX).apply { mkdirs() }
        ecrireValeurs(d.valeurs(), sortie)
        val aTableaux = NomTableau.entries.flatMap { d.parRation(it.cle, it.parRation) }
        val aFigures = NomFigure.entries.filter { it != NomFigure.EVOLUTION }
            .flatMap { d.parRation(it.cle, it.parRation) }
        tableaux.garderSeulement(aTableaux, ".tex") { nom, f -> d.tableau(nom)?.let { f.writeText(it.latex()) } }
        // Une figure avec un choix, demandée une fois par le document, est refaite aussi
        figures.garderSeulement(aFigures, ".pdf") { nom, f ->
            d.figure(nom) { source.historique(d) }?.ecrirePdf(f)
        }
    }

    private fun ecrireValeurs(valeurs: List<ValeurModule>, sortie: File) {
        val avertissement = "% ${translate("documents.latex.neRienModifier")}\n"
        File(sortie, "valeurs.tex").writeText(valeurs.joinToString("\n", avertissement, "\n") { v ->
            // Dix chiffres significatifs, sans exposant : TeX calcule avec
            val brut = v.valeur?.takeIf { it.isFinite() }
                ?.let { BigDecimal(it).round(MathContext(10)).stripTrailingZeros().toPlainString() }.orEmpty()
            "\\vndefinir{${v.cle}}{${v.texte?.let { echapperLatex(it) }.orEmpty()}}{$brut}"
        })
        val entete = listOf(
            translate("documents.latex.cle"), translate("documents.latex.description"),
            translate("documents.latex.texte")
        )
        val lignes = listOf(entete) + valeurs.map { listOf(it.cle, it.description, it.texte.orEmpty()) }
        File(sortie, "valeurs.csv").writeText(
            lignes.joinToString("\n", "\ufeff", "\n") { l -> l.joinToString(";") { Csv.champ(it) } }
        )
    }

    /**
     * Écrit les fichiers [noms] et refait ceux déjà là ; retire ceux pour lesquels [ecrire] rend null (une ration de
     * moins…).
     */
    private suspend fun File.garderSeulement(
        noms: List<String>, fin: String, ecrire: suspend (nom: String, fichier: File) -> Unit?
    ) {
        val presents = listFiles { f -> f.name.endsWith(fin) }.orEmpty().map { it.name.removeSuffix(fin) }
        for (nom in (noms + presents).distinct()) {
            val f = File(this, nom + fin)
            val ecrit = try {
                ecrire(nom, f)
            } catch (e: ErreurModule) {
                AppLog.d(TAG, "$nom : ${e.message}")
                null
            }
            if (ecrit == null) f.delete()
        }
    }

    /** « apports », « ration1.apports », « ration2.apports »… */
    private fun DossierConsultation.parRation(cle: String, parRation: Boolean): List<String> =
        listOf(cle) + if (parRation) rations.indices.map { "ration${it + 1}.$cle" } else emptyList()

    /** Comparaison de rations ou analyse d'aliments. */
    private suspend fun ecrireLibre(genre: Genre, nom: String) {
        val sortie = File(dossier, if (genre == Genre.FIGURE) "$FIGURES/$nom.pdf" else "$TABLEAUX/$nom.tex")
        val temoin = File(sortie.path + ".txt")
        val empreinte = empreinte()?.plus("\n${enregistres.dates()}")
        if (sortie.isFile && (sortie.name in faits || estAJour(temoin, empreinte))) return
        faits += sortie.name
        val contenu = source.contenuLibre(nom, genre, enregistres) ?: return
        sortie.parentFile.mkdirs()
        if (genre == Genre.FIGURE) (contenu.figure() ?: figureVide()).ecrirePdf(sortie)
        else sortie.writeText(contenu.tableau()?.latex() ?: "---\n")
        temoin.writeText(empreinte.orEmpty())
    }

    /**
     * Ce qui, en changeant, oblige à relire : la base, la langue, le jour (valeur « aujourdhui »), le logiciel. Null :
     * base en mémoire, toujours relue.
     */
    private suspend fun empreinte(): String? = source.etat()?.let { base ->
        listOf(base, LocalizationManager.currentLocale, LocalDate.now().toString(), VERSION_LATEX).joinToString("\n")
    }

    private fun estAJour(temoin: File, empreinte: String?): Boolean =
        empreinte != null && lireTexte(temoin) == empreinte

    private fun lireTexte(f: File): String? = if (f.isFile) f.readText() else null

    companion object {
        private const val TAG = "Modules"
        private const val FIGURES = "figures"
        private const val TABLEAUX = "tableaux"
        private const val EMPREINTE = "empreinte.txt"
        private const val CONSULTATION = "consultation.txt"

        /** À augmenter quand ce qui est écrit change : les documents déjà préparés se refont. */
        private const val VERSION_LATEX = "2"

        /** Caractères qui casseraient l'argument d'une commande. */
        private val RESERVES = Regex("""[{}%#\\\s]+""")
        private val COMMENTAIRE = Regex("""(?m)(?<!\\)%.*$""")
        private val APPEL = Regex("""\\vn(dossier|animal|figure|tableau)\s*(?:\[([^\]]*)\])?\s*\{([^}]*)\}""")

        /** Ce que demande le texte d'un document, dans l'ordre, sans doublon. */
        fun demandes(texte: String): List<DemandeLatex> {
            var animal: DemandeLatex? = null
            // « #1 » : appel dans la définition d'une commande
            return APPEL.findAll(texte.replace(COMMENTAIRE, "")).filterNot { '#' in it.value }.mapNotNull { m ->
                val (commande, option, nom) = m.destructured
                val libre = ContenuLibre.est(nom)
                when {
                    commande == "dossier" -> null.also { animal = null }
                    commande == "animal" -> DemandeLatex(nom, option).also { animal = it }
                    commande == "figure" && libre -> DemandeLatex(figure = nom)
                    commande == "tableau" && libre -> DemandeLatex(tableau = nom)
                    commande == "figure" -> animal?.copy(figure = nom)
                    else -> null
                }
            }.toList().distinct()
        }
    }
}
