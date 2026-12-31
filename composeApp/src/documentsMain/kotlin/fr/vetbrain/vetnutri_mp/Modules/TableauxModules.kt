package fr.vetbrain.vetnutri_mp.Modules

import fr.vetbrain.vetnutri_mp.Data.determinerCategorieNutriment
import fr.vetbrain.vetnutri_mp.Data.nomTraduitNutriment
import fr.vetbrain.vetnutri_mp.Data.obtenirTitreCategorie
import fr.vetbrain.vetnutri_mp.Enumer.NutrientMain
import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlinx.datetime.daysUntil

/** Colonne d'un tableau : [entete] vide partout, le tableau n'a pas de ligne d'en-tête. */
internal data class Colonne(val entete: String, val aDroite: Boolean = false)

/**
 * Tableau d'un document, écrit ensuite en LaTeX ou dessiné. [groupe] d'une ligne : intertitre au-dessus de la première.
 */
internal data class TableauModule(
    val titre: String, val colonnes: List<Colonne>, val lignes: List<LigneTableau>,
    val notes: List<String> = emptyList()
) {
    val avecEntetes: Boolean get() = colonnes.any { it.entete.isNotEmpty() }

    /** Intertitre au-dessus de la ligne [i] ; null si elle suit une ligne du même groupe. */
    fun intertitre(i: Int): String? = lignes[i].groupe?.takeIf { it != lignes.getOrNull(i - 1)?.groupe }
}

/** Ligne d'un tableau ; [gras] : un total. */
internal data class LigneTableau(val cellules: List<String>, val groupe: String? = null, val gras: Boolean = false)

/** Tableaux d'une consultation : nom dans un document, et clé de son libellé. */
internal enum class NomTableau(val cle: String, val parRation: Boolean = false) {
    ANIMAL("animal"), ENERGIE("energie"), ALIMENTS("aliments", true), APPORTS("apports", true), ECARTS("ecarts", true),
    COMPARAISON("comparaison"), ORDONNANCE("ordonnance"), PLAN("plan", true), PESEES("pesees"),
    CONSULTATIONS("consultations");

    val libelle: String get() = translate("documents.tableau.$cle")
}

/** « ration2.couverture.CAL+PHOS » : numéro de la ration, nom de l'élément et choix. */
internal data class NomElement(val ration: Int?, val nom: String, val choix: String?) {
    companion object {
        private val FORME = Regex("""^(?:ration(\d+)\.)?([^.]+)(?:\.(.+))?$""", RegexOption.IGNORE_CASE)

        fun lire(texte: String): NomElement? = FORME.matchEntire(texte)?.let { m ->
            NomElement(m.groupValues[1].toIntOrNull(), m.groupValues[2].lowercase(), m.groupValues[3].ifEmpty { null })
        }
    }
}

/** Tableau nommé ; null s'il n'y a rien à montrer. */
internal suspend fun DossierConsultation.tableau(texte: String): TableauModule? {
    val nom = NomElement.lire(texte)?.takeIf { it.choix == null }
    val tableau = NomTableau.entries.firstOrNull { it.cle == nom?.nom }
        ?: throw ErreurModule(
            translate("documents.erreur.tableauInconnu", texte, NomTableau.entries.joinToString(", ") { it.cle })
        )
    val i = rang(nom?.ration) ?: if (tableau.parRation) return null else 0
    return when (tableau) {
        NomTableau.ANIMAL -> tableauAnimal()
        NomTableau.ENERGIE -> tableauEnergie()
        NomTableau.ALIMENTS -> tableauAliments(i)
        NomTableau.APPORTS -> tableauApports(i, ecarts = false)
        NomTableau.ECARTS -> tableauApports(i, ecarts = true)
        NomTableau.COMPARAISON -> tableauComparaison()
        NomTableau.ORDONNANCE -> tableauOrdonnance()
        NomTableau.PLAN -> tableauPlan(nom?.ration)
        NomTableau.PESEES -> tableauPesees()
        NomTableau.CONSULTATIONS -> tableauConsultations()
    }
}

/** Colonne dont l'en-tête est la traduction de « documents.colonne.[cle] ». */
internal fun colonne(cle: String, aDroite: Boolean = false) = Colonne(translate("documents.colonne.$cle"), aDroite)

private fun titre(nutriment: LigneAnalyse): String =
    obtenirTitreCategorie(determinerCategorieNutriment(nutriment.nutriment))

/** [x] écrit, ou un tiret s'il n'est pas connu. */
internal fun ou(x: Double?, decimales: Int? = null): String = if (x == null) ABSENT else nombre(x, decimales)

private fun DossierConsultation.tableauAnimal(): TableauModule {
    val cles = listOf(
        "animal", "dossier", "espece", "race", "sexe", "naissance", "age", "proprietaire", "date", "objet", "poids",
        "poids_ideal", "nec", "referentiel", "referentiels_maladie"
    )
    val valeurs = valeurs()
    return TableauModule(
        translate("documents.tableau.animal.titre", animal.nom, dateCourte(consultation.date)),
        listOf(Colonne(""), Colonne("")),
        cles.mapNotNull { cle ->
            valeurs.nommee(cle)?.let { v -> v.texte?.let { LigneTableau(listOf(v.description, it)) } }
        }
    )
}

private fun DossierConsultation.tableauEnergie(): TableauModule? {
    if (analyses.isEmpty()) return null
    return TableauModule(
        translate("documents.tableau.energie.titre"),
        listOf(
            colonne("ration"), colonne("quantite", true), colonne("besoin", true), colonne("apportEnergie", true),
            colonne("couverture", true)
        ),
        analyses.map { a ->
            val b = a.bilan
            LigneTableau(
                listOf(
                    a.ration.name, nombre(b.quantite, 0), ou(b.besoin, 0), nombre(b.apport, 0),
                    b.couverture?.let { pour100(it) } ?: ABSENT
                )
            )
        }
    )
}

private suspend fun DossierConsultation.tableauAliments(i: Int): TableauModule? {
    val aliments = rations[i].alimentMutableList
    if (aliments.isEmpty()) return null
    val decimales = if (aliments.all { it.quantite % 1.0 == 0.0 }) 0 else 1
    val analyse = analyses.getOrNull(i)?.takeIf { it.bilan.apport > 0 }
    val energies = analyse?.contributions(NutrientMain.ENERGIE).orEmpty().associate { it.rang to it.apport }
    fun ligne(nom: String, quantite: Double, kcal: Double, gras: Boolean = false) = LigneTableau(
        listOf(nom, nombre(quantite, decimales)) +
            analyse?.let { listOf(nombre(kcal, 0), pour100(kcal / it.bilan.apport * 100)) }.orEmpty(),
        gras = gras
    )
    return TableauModule(
        translate("documents.tableau.aliments.titre", rations[i].name),
        listOf(colonne("aliment"), colonne("quantite", true)) +
            analyse?.let { listOf(colonne("energie", true), colonne("partEnergie", true)) }.orEmpty(),
        aliments.mapIndexed { rang, x ->
            ligne(
                x.aliment?.nom?.ifBlank { null } ?: translate("documents.alimentAbsent"), x.quantite,
                energies[rang] ?: 0.0
            )
        } + ligne(
            translate("documents.total"), aliments.sumOf { it.quantite }, analyse?.bilan?.apport ?: 0.0, gras = true
        )
    )
}

/** Seuils : la borne la plus exigeante du référentiel et des référentiels de maladie. */
private fun DossierConsultation.tableauApports(i: Int, ecarts: Boolean): TableauModule? {
    val a = analyses.getOrNull(i) ?: return null
    val avecSeuil = a.lignes.filter { it.aSeuil }.ifEmpty { return null }
    val lignes = avecSeuil.filter { !it.sansDonnee && (!ecarts || it.carence || it.exces) }
    val inconnus = avecSeuil.filter { it.sansDonnee }.map { nomTraduitNutriment(it.nutriment) }
    val maladie = lignes.any { it.maladieMin != null || it.maladieMax != null }
    return TableauModule(
        translate(if (ecarts) "documents.tableau.ecarts.titre" else "documents.tableau.apports.titre", rations[i].name),
        listOf(
            colonne("nutriment"), colonne("apport", true), colonne("minimum", true), colonne("optimin", true),
            colonne("optimax", true), colonne("maximum", true)
        ) + listOfNotNull(colonne("maladie", true).takeIf { maladie }, colonne("statut")),
        lignes.map { l ->
            val bornes = listOfNotNull(
                l.maladieMin?.let { "≥$INSECABLE${nombre(it)}" }, l.maladieMax?.let { "≤$INSECABLE${nombre(it)}" }
            )
            LigneTableau(
                listOf(
                    nomTraduitNutriment(l.nutriment), avecUnite(l.apportEcrit(), l.unite),
                    ou(l.min), ou(l.optimin), ou(l.optimax), ou(l.max)
                ) + listOfNotNull(
                    bornes.joinToString(" ").ifEmpty { ABSENT }.takeIf { maladie }, l.statutEcrit()
                ),
                groupe = titre(l)
            )
        },
        listOfNotNull(
            translate("documents.note.minimum").takeIf { lignes.any { it.minimum } },
            translate("documents.note.sansEcart").takeIf { ecarts && lignes.isEmpty() },
            if (ecarts && lignes.isNotEmpty()) null else noteSansDonnee(inconnus)
        )
    )
}

private fun DossierConsultation.tableauComparaison(): TableauModule? {
    if (analyses.isEmpty()) return null
    val tables = analyses.map { a -> a.lignes.associateBy { it.etiquette } }
    val retenus = tousLesNutriments().mapNotNull { n ->
        val lignes = tables.mapNotNull { it[n.label] }
        lignes.firstOrNull()?.takeIf { lignes.any { l -> l.aSeuil } && lignes.any { l -> !l.sansDonnee } }
    }.ifEmpty { return null }
    return TableauModule(
        translate("documents.tableau.comparaison.titre"),
        listOf(colonne("nutriment")) + analyses.map { Colonne(it.ration.name, true) },
        retenus.map { n ->
            val nom = nomTraduitNutriment(n.nutriment)
            LigneTableau(
                listOf(if (n.unite.isBlank()) nom else "$nom (${n.unite})") + tables.map { t ->
                    val l = t[n.etiquette] ?: return@map ABSENT
                    l.apportEcrit() + when {
                        l.sansDonnee -> ""
                        l.carence -> "$INSECABLE↓"
                        l.exces -> "$INSECABLE↑"
                        else -> ""
                    }
                },
                groupe = titre(n)
            )
        },
        listOf(translate("documents.note.comparaison"))
    )
}

private fun DossierConsultation.tableauPesees(): TableauModule? {
    if (pesees.isEmpty()) return null
    val plusGrand = pesees.maxOf { it.poids }
    fun signe(x: Double): String = (if (x >= 0.05) "+" else "") + avecUnite(nombre(x, 1), "%")
    return TableauModule(
        translate("documents.tableau.pesees.titre"),
        listOf(colonne("date"), colonne("poids", true), colonne("variation", true), colonne("parSemaine", true)),
        pesees.mapIndexed { i, p ->
            val avant = pesees.getOrNull(i - 1)
            val variation = avant?.let { (p.poids / it.poids - 1) * 100 }
            LigneTableau(listOf(
                dateCourte(p.date), poidsLisible(p.poids, plusGrand), variation?.let { signe(it) } ?: ABSENT,
                variation?.let { signe(it / (avant.date.daysUntil(p.date) / 7.0)) } ?: ABSENT
            ))
        }
    )
}

private fun DossierConsultation.tableauConsultations(): TableauModule {
    val plusGrand = consultations.maxOf { it.weight ?: 0.0 }
    return TableauModule(
        translate("documents.tableau.consultations.titre"),
        listOf(colonne("date"), colonne("objet"), colonne("poids", true), colonne("nec", true)),
        consultations.map { c ->
            LigneTableau(listOf(
                dateCourte(c.date), c.objectConsult.trim().ifEmpty { ABSENT },
                c.weight?.takeIf { it > 0 }?.let { poidsLisible(it, plusGrand) } ?: ABSENT,
                c.BCS?.takeIf { it > 0 }?.toString() ?: ABSENT
            ))
        }
    )
}
