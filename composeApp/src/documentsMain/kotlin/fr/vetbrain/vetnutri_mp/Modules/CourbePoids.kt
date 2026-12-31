package fr.vetbrain.vetnutri_mp.Modules

import androidx.compose.ui.graphics.Color
import fr.vetbrain.vetnutri_mp.Components.PoidsAffiche
import fr.vetbrain.vetnutri_mp.Data.finDuCone
import fr.vetbrain.vetnutri_mp.Localization.LocalizationKeys
import fr.vetbrain.vetnutri_mp.Localization.translate
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.CurveP
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.DEFAULT_MAX_VARIATION_PERCENT
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.DEFAULT_MIN_VARIATION_PERCENT
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.DEBUT_COURBE_SEMAINES
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.JOURS_PAR_MOIS
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.agesTraces
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.calculerPoidsCroissanceSemaines
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.cle
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.courbesCroissance
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.indexCourbeCroissanceParDefaut
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.noteDebut
import fr.vetbrain.vetnutri_mp.View.AnalyseGraphique.poidsReferenceCourbeCroissance
import kotlin.math.roundToInt
import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.daysUntil
import kotlinx.datetime.plus

/**
 * Ce qui s'ajoute aux pesées, écrit après « poids. » : « croissance », « croissance,male-15-30 », « cone »,
 * « cone,2025-03-10,0.5-2,30kg », ou les deux séparés par « + ». Ce qui n'est pas écrit suit la consultation.
 */
internal data class ReglagePoids(
    val croissance: Boolean = false,
    /** Clé d'une courbe ; null : celle de l'espèce, du sexe et du poids de l'animal. */
    val courbe: String? = null,
    val cone: Boolean = false,
    /** Null : la pesée de la consultation. */
    val depart: LocalDate? = null,
    /** Variation du poids par semaine, en %. */
    val min: Double = DEFAULT_MIN_VARIATION_PERCENT,
    val max: Double = DEFAULT_MAX_VARIATION_PERCENT,
    /** Null : le poids idéal de la consultation, sauf [sansObjectif]. */
    val objectif: Double? = null,
    val sansObjectif: Boolean = false
) {
    /** Ce qui suit « poids. » ; vide quand rien n'est ajouté. */
    val nom: String
        get() = listOfNotNull(
            if (croissance) listOfNotNull("croissance", courbe).joinToString(",") else null,
            if (cone) listOfNotNull(
                "cone", depart?.toString(),
                "${nombreBrut(min)}-${nombreBrut(max)}"
                    .takeIf { min != DEFAULT_MIN_VARIATION_PERCENT || max != DEFAULT_MAX_VARIATION_PERCENT },
                if (sansObjectif) SANS else objectif?.let { nombreBrut(it) + "kg" }
            ).joinToString(",") else null
        ).joinToString("+")

    companion object {
        private const val SANS = "sansobjectif"
        private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")

        // Toujours deux bornes : « 0,5-2 » ou « 32,5kg », coupés à la virgule, sont refusés plutôt que mal compris
        private val VITESSES = Regex("""(\d+(?:\.\d+)?)-(\d+(?:\.\d+)?)""")

        private val OBJECTIF = Regex("""(\d+(?:\.\d+)?)kg""")

        /** Ce que montre l'onglet Graphiques de la fiche animal. */
        fun de(p: PoidsAffiche) = ReglagePoids(
            p.croissance, p.courbe, cone = p.depart != null, depart = p.depart, min = p.min, max = p.max,
            objectif = p.objectif, sansObjectif = p.depart != null && p.objectif == null
        )

        fun lire(texte: String?): ReglagePoids {
            if (texte == null) return ReglagePoids()
            fun refuser(): Nothing = throw ErreurModule(translate("documents.erreur.reglagePoids", texte))
            val parties = texte.lowercase().split('+').map { it.trim() }.filter { it.isNotEmpty() }
            return parties.fold(ReglagePoids()) { lu, partie ->
                val mots = partie.split(',').map { it.trim() }
                if (listOf(DATE, VITESSES, OBJECTIF).any { forme -> mots.count { forme.matches(it) } > 1 }) refuser()
                when (mots.first()) {
                    "croissance" ->
                        if (mots.size > 2) refuser() else lu.copy(croissance = true, courbe = mots.getOrNull(1))
                    "cone" -> mots.drop(1).fold(lu.copy(cone = true)) { r, mot ->
                        when {
                            mot == SANS -> r.copy(sansObjectif = true)
                            DATE.matches(mot) -> r.copy(depart = dateDe(mot) ?: refuser())
                            OBJECTIF.matches(mot) -> r.copy(objectif = mot.removeSuffix("kg").toDouble())
                            else -> {
                                val (a, b) = VITESSES.matchEntire(mot)?.destructured ?: refuser()
                                r.copy(min = minOf(a.toDouble(), b.toDouble()), max = maxOf(a.toDouble(), b.toDouble()))
                            }
                        }
                    }
                    else -> refuser()
                }
            }
        }
    }
}

/** Courbes de croissance que cet animal peut montrer : chien ou chat dont une pesée au moins date de sa croissance. */
internal val DossierConsultation.courbesPossibles: List<CurveP>
    get() {
        val naissance = animal.birthdate ?: return emptyList()
        val courbes = courbesCroissance(animal.getEspece())
        val enCroissance = pesees.any { p -> courbes.any { naissance.daysUntil(p.date) in 0..it.jours } }
        return if (enCroissance) courbes else emptyList()
    }

/** Fin de la courbe, en jours depuis la naissance. */
private val CurveP.jours: Int get() = (ageMax * JOURS_PAR_MOIS).roundToInt()

/** Celle que l'onglet Graphiques montre d'abord pour cet animal. */
internal val DossierConsultation.courbeAutomatique: CurveP?
    get() {
        val courbes = courbesPossibles
        val poids = poidsReferenceCourbeCroissance(consultations, pesees.lastOrNull()?.poids)
        return courbes.getOrNull(indexCourbeCroissanceParDefaut(courbes, animal.sexe(), poids))
    }

/** Pesée d'où part le cône : celle de la date voulue, à défaut la dernière avant elle. */
internal fun DossierConsultation.departDuCone(voulu: LocalDate?): Pesee? =
    (voulu ?: consultation.date)?.let { date -> pesees.lastOrNull { it.date <= date } } ?: pesees.firstOrNull()

/** Cône calculé : ses deux bords partent de [depart]. */
private class Cone(val depart: Pesee, val min: Double, val max: Double, val objectif: Double?) {
    val prise = objectif != null && objectif > depart.poids

    private fun bord(variation: Double): PointFond {
        val (semaines, poids) = finDuCone(depart.poids, objectif, -variation / 100)
        return PointFond(depart.date.plus((semaines * 7).roundToInt(), DateTimeUnit.DAY), poids)
    }

    val origine = PointFond(depart.date, depart.poids)
    val lent = bord(min)
    val rapide = bord(max)

    /** Le bord rapide atteint l'objectif d'abord : le cône s'arrête ensuite à cette hauteur. */
    val contour: List<PointFond> = listOfNotNull(
        origine, lent, objectif?.takeIf { rapide.valeur == it }?.let { PointFond(lent.date, it) }, rapide
    )

    private val vitesses = if (min == max) vitesse(max)
    else translate("documents.figure.poids.vitesses", nombre(min, zeros = false), vitesse(max))
    val nom = translate(
        if (prise) "documents.figure.poids.prise" else "documents.figure.poids.perte", vitesses, dateCourte(depart.date)
    )

    /** Quand l'objectif sera atteint à ces vitesses. */
    val note: String?
        get() = when {
            objectif == null || rapide.valeur != objectif -> null
            lent.valeur != objectif -> translate("documents.figure.poids.auPlusTot", dateCourte(rapide.date))
            lent.date == rapide.date -> translate("documents.figure.poids.atteintLe", dateCourte(lent.date))
            else -> translate("documents.figure.poids.atteintEntre", dateCourte(rapide.date), dateCourte(lent.date))
        }
}

/** « 0,5 % » : une vitesse garde ses décimales. */
private fun vitesse(x: Double): String = pour100(x, decimales = null)

private fun DossierConsultation.cone(r: ReglagePoids): Cone? {
    val depart = (if (r.cone) departDuCone(r.depart) else null) ?: return null
    val objectif = if (r.sansObjectif) null else r.objectif ?: poidsIdeal
    return Cone(depart, minOf(r.min, r.max), maxOf(r.min, r.max), objectif)
}

private val DossierConsultation.poidsIdeal: Double? get() = consultation.idealWeight?.takeIf { it > 0 }

private fun DossierConsultation.courbe(r: ReglagePoids): CurveP? {
    if (!r.croissance) return null
    val possibles = courbesPossibles.ifEmpty { throw ErreurModule(translate("documents.erreur.sansCroissance")) }
    if (r.courbe == null) return courbeAutomatique
    return possibles.firstOrNull { it.cle == r.courbe } ?: throw ErreurModule(
        translate("documents.erreur.courbeInconnue", r.courbe, possibles.joinToString(", ") { it.cle })
    )
}

/** Un poids attendu par centile et par âge (jours) : même calcul que l'onglet Graphiques. */
private fun CurveP.lignes(naissance: LocalDate, ages: List<Int>): List<LigneFond> = params.map { p ->
    LigneFond(p.name.removeSuffix("%"), ages.map { jours ->
        PointFond(naissance.plus(jours, DateTimeUnit.DAY), calculerPoidsCroissanceSemaines(p, jours / 7.0))
    })
}

/** Courbe des pesées, avec le cône et les courbes de croissance que demande [r] ; null sans pesée. */
internal fun DossierConsultation.figurePoids(r: ReglagePoids): FigureModule? {
    if (pesees.isEmpty()) return null
    val plusGrand = pesees.maxOf { it.poids }
    val cone = cone(r)
    val croissance = courbe(r)
    val naissance = animal.birthdate.takeIf { croissance != null }
    val ideal = poidsIdeal
    val repere = cone?.objectif?.takeIf { it != ideal } ?: ideal
    val couleurCone = PALETTE[1]
    val fond = FondCourbe(
        legende = if (cone == null && croissance == null) emptyList() else listOfNotNull(
            Legende(translate("documents.figure.poids.pesees")) { x, y ->
                ligne(x - 5, y, x + 5, y, PALETTE[0], 1.7)
                rond(x, y, 3.0, PALETTE[0], Color.White)
            },
            cone?.let {
                Legende(it.nom) { x, y ->
                    rectangle(x - 5, y - 3.5, 10.0, 7.0, couleurCone.eclaircie(0.2), couleurCone, 0.8)
                }
            },
            croissance?.let {
                Legende(translate("documents.figure.poids.croissance", translate(it.description))) { x, y ->
                    ligne(x - 5, y, x + 5, y, AUTRES, 1.0)
                }
            }
        ),
        notes = listOfNotNull(cone?.note, croissance?.biblioRef, croissance?.noteDebut()),
        aplat = cone?.contour.orEmpty(),
        couleur = couleurCone,
        bords = cone?.let { listOf(listOf(it.origine, it.lent), listOf(it.origine, it.rapide)) }.orEmpty(),
        lignes = if (croissance == null || naissance == null) emptyList()
        else croissance.lignes(naissance, (DEBUT_COURBE_SEMAINES * 7..croissance.jours step 7) + croissance.jours),
        naissance = naissance
    )
    return courbe(
        pesees.map { PointCourbe(it.date, it.poids, avecUnite(poidsLisible(it.poids, plusGrand), "kg")) },
        translate("documents.figure.poids.titre", animal.nom), translate("documents.figure.poids.axe"),
        repere?.let {
            val cle = if (it == ideal) "documents.figure.poidsIdeal" else "documents.figure.poids.objectif"
            it to translate(cle, avecUnite(nombre(it, 2, false), "kg"))
        },
        fond
    )
}

/** Valeurs de la courbe de poids, une ligne par point : pesées, bords du cône, centiles mois par mois. */
internal fun DossierConsultation.donneesPoids(r: ReglagePoids): TableauModule? {
    if (pesees.isEmpty()) return null
    val naissance = animal.birthdate
    fun ligne(serie: String, date: LocalDate, poids: Double, decimales: Int): LigneTableau {
        val age = ou(naissance?.let { it.daysUntil(date) / JOURS_PAR_MOIS }, 2)
        return LigneTableau(listOf(serie, dateCourte(date), age, nombre(poids, decimales)))
    }
    val cone = cone(r)
    val courbe = courbe(r)
    return TableauModule(
        translate("documents.figure.poids.titre", animal.nom),
        listOf(
            colonne("serie"), colonne("date"), Colonne(translate(LocalizationKeys.Graph.AXIS_AGE_MONTHS), true),
            colonne("poids", true)
        ),
        pesees.map { ligne(translate("documents.figure.poids.pesees"), it.date, it.poids, 2) } +
            cone?.let { c ->
                listOf(c.min to c.lent, c.max to c.rapide).distinctBy { it.first }.flatMap { (variation, fin) ->
                    val sens = if (c.prise) "prise" else "perte"
                    val serie = translate("documents.figure.poids.serie.$sens", vitesse(variation))
                    listOf(ligne(serie, c.origine.date, c.origine.valeur, 2), ligne(serie, fin.date, fin.valeur, 2))
                }
            }.orEmpty() +
            (if (courbe == null || naissance == null) emptyList()
            else courbe.lignes(naissance, courbe.agesTraces.map { (it * JOURS_PAR_MOIS).roundToInt() }).flatMap { l ->
                val serie = translate("documents.figure.poids.centile", centileEcrit(l.centile))
                l.points.map { ligne(serie, it.date, it.valeur, 3) }
            })
    )
}

/** « 0,4 » : centile dans la langue de l'interface. */
internal fun centileEcrit(centile: String): String = nombre(centile.toDouble(), zeros = false)
