package fr.vetbrain.vetnutri_mp.Utils

import fr.vetbrain.vetnutri_mp.Localization.translate
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

/** Équation mal écrite ou impossible à calculer (division par zéro, racine d'un nombre négatif…). */
class MathParserException(message: String) : Exception(message)

/**
 * Lecteur des équations : opérations arithmétiques, comparaisons, « ou » (`|`, `||`), « et » (`&`, `&&`), fonctions et
 * variables. Priorités, de la plus faible à la plus forte : ou, et, comparaisons, + et -, * et /, ^ (de gauche à
 * droite ; un signe passe avant : `-2^2` vaut 4).
 *
 * Une instance garde son état de lecture : une par évaluation, jamais partagée entre threads.
 */
internal class MathParser {

    private var variables: Map<String, Double> = emptyMap()
    private var position: Int = 0
    private var expression: String = ""
    private var profondeur: Int = 0

    /**
     * Valeur de [expr]. Une variable absente de [vars], infinie ou NaN vaut 0.
     *
     * @throws MathParserException si l'équation est mal écrite ou impossible à calculer
     */
    fun evaluer(expr: String, vars: Map<String, Double>): Double {
        expression = expr.filterNot(Char::isWhitespace)
        variables = vars
        position = 0
        profondeur = 0

        if (expression.isEmpty()) throw MathParserException(translate("equation.erreur.vide"))
        // Une équation peut venir d'un fichier ou d'un cas reçu : ni longueur ni imbrication sans borne, sinon quelques
        // milliers de parenthèses font déborder la pile (une erreur, pas une Exception : l'application s'arrêtait)
        if (expression.length > LONGUEUR_MAX) {
            throw MathParserException(translate("equation.erreur.tropLongue", "$LONGUEUR_MAX"))
        }

        val valeur = lireOu()
        if (position < expression.length) {
            throw MathParserException(translate("equation.erreur.finInattendue", expression.substring(position)))
        }
        return valeur
    }

    private fun lireOu(): Double {
        var valeur = lireEt()
        while (avancerSi('|')) {
            avancerSi('|')
            val droite = lireEt()
            valeur = enNombre(valeur != 0.0 || droite != 0.0)
        }
        return valeur
    }

    private fun lireEt(): Double {
        var valeur = lireComparaison()
        while (avancerSi('&')) {
            avancerSi('&')
            val droite = lireComparaison()
            valeur = enNombre(valeur != 0.0 && droite != 0.0)
        }
        return valeur
    }

    private fun lireComparaison(): Double {
        var valeur = lireSomme()
        while (true) {
            val operateur = COMPARAISONS.firstOrNull { expression.startsWith(it, position) } ?: return valeur
            position += operateur.length
            val droite = lireSomme()
            valeur = enNombre(
                when (operateur) {
                    ">=" -> valeur >= droite
                    "<=" -> valeur <= droite
                    "==" -> valeur == droite
                    "!=" -> valeur != droite
                    ">" -> valeur > droite
                    else -> valeur < droite
                }
            )
        }
    }

    private fun lireSomme(): Double {
        var valeur = lireProduit()
        while (true) {
            when {
                avancerSi('+') -> valeur += lireProduit()
                avancerSi('-') -> valeur -= lireProduit()
                else -> return valeur
            }
        }
    }

    private fun lireProduit(): Double {
        var valeur = lirePuissance()
        while (true) {
            when {
                avancerSi('*') -> valeur *= lirePuissance()
                avancerSi('/') -> {
                    val diviseur = lirePuissance()
                    if (diviseur == 0.0) throw MathParserException(translate("equation.erreur.divisionZero"))
                    valeur /= diviseur
                }
                else -> return valeur
            }
        }
    }

    private fun lirePuissance(): Double {
        var valeur = lireOperande()
        while (avancerSi('^')) valeur = valeur.pow(lireOperande())
        return valeur
    }

    private fun lireOperande(): Double {
        if (++profondeur > PROFONDEUR_MAX) {
            throw MathParserException(translate("equation.erreur.tropImbriquee", "$PROFONDEUR_MAX"))
        }
        val valeur = when {
            avancerSi('-') -> -lireOperande()
            avancerSi('+') -> lireOperande()
            avancerSi('(') -> lireOu().also {
                if (!avancerSi(')')) throw MathParserException(translate("equation.erreur.parenthese"))
            }
            courant().estChiffreOuPoint() -> lireNombre()
            courant().isLetter() -> lireVariableOuFonction()
            else -> throw MathParserException(translate("equation.erreur.caractere", "${courant()}"))
        }
        profondeur--
        return valeur
    }

    private fun lireNombre(): Double {
        val nombre = lireTantQue { it.estChiffreOuPoint() }
        return nombre.toDoubleOrNull() ?: throw MathParserException(translate("equation.erreur.nombre", nombre))
    }

    private fun lireVariableOuFonction(): Double {
        val nom = lireTantQue { it.estDansUnNom() }
        return if (avancerSi('(')) lireFonction(nom) else variables[nom]?.takeIf { it.isFinite() } ?: 0.0
    }

    /** Suite d'une fonction dont la parenthèse ouvrante est lue. `if` accepte aussi des points-virgules. */
    private fun lireFonction(nom: String): Double {
        val valeurs = mutableListOf<Double>()
        if (courant() != ')') {
            valeurs += lireOu()
            val separateur = if (courant() == ';' && nom.lowercase() == "if") ';' else ','
            while (avancerSi(separateur)) valeurs += lireOu()
        }
        if (!avancerSi(')')) throw MathParserException(translate("equation.erreur.parentheseFonction", nom))
        return calculerFonction(nom, valeurs)
    }

    private fun calculerFonction(nom: String, valeurs: List<Double>): Double {
        fun exiger(nombre: Int) {
            if (valeurs.size != nombre) {
                throw MathParserException(
                    translate("equation.erreur.nombreValeurs", nom, "$nombre", "${valeurs.size}")
                )
            }
        }
        val fonction = nom.lowercase()
        FONCTIONS_A_UNE_VALEUR[fonction]?.let { calcul ->
            exiger(1)
            return calcul(valeurs[0])
        }
        return when (fonction) {
            "if" -> {
                exiger(3)
                if (valeurs[0] != 0.0) valeurs[1] else valeurs[2]
            }
            "pow" -> {
                exiger(2)
                valeurs[0].pow(valeurs[1])
            }
            "min" -> valeurs.minOrNull()
                ?: throw MathParserException(translate("equation.erreur.sansArgument", fonction))
            "max" -> valeurs.maxOrNull()
                ?: throw MathParserException(translate("equation.erreur.sansArgument", fonction))
            else -> throw MathParserException(translate("equation.erreur.fonctionInconnue", nom))
        }
    }

    private fun courant(): Char = expression.getOrElse(position) { '\u0000' }

    /** Passe [signe] s'il est là. */
    private fun avancerSi(signe: Char): Boolean = (courant() == signe).also { if (it) position++ }

    private fun lireTantQue(admis: (Char) -> Boolean): String {
        val debut = position
        while (position < expression.length && admis(expression[position])) position++
        return expression.substring(debut, position)
    }

    companion object {
        /** Longueur maximale d'une expression, espaces retirés. */
        private const val LONGUEUR_MAX = 2000

        /** Niveaux d'imbrication (parenthèses, signes, fonctions) admis. */
        const val PROFONDEUR_MAX = 64

        /** Les signes doubles d'abord : `>=` commence par `>`. */
        private val COMPARAISONS = listOf(">=", "<=", "==", "!=", ">", "<")

        private val FONCTIONS_A_UNE_VALEUR: Map<String, (Double) -> Double> = mapOf(
            "sin" to ::sin, "cos" to ::cos, "tan" to ::tan, "asin" to ::asin, "acos" to ::acos, "atan" to ::atan,
            "abs" to ::abs, "exp" to ::exp, "floor" to ::floor, "ceil" to ::ceil, "round" to ::round,
            "sqrt" to { x ->
                if (x < 0) throw MathParserException(translate("equation.erreur.racineNegative"))
                sqrt(x)
            },
            "ln" to { x -> ln(positif(x)) },
            "log" to { x -> log10(positif(x)) }
        )

        private val FONCTIONS = FONCTIONS_A_UNE_VALEUR.keys + setOf("if", "pow", "min", "max")

        private fun positif(x: Double): Double =
            if (x <= 0) throw MathParserException(translate("equation.erreur.logarithme")) else x

        private fun enNombre(vrai: Boolean): Double = if (vrai) 1.0 else 0.0

        private fun Char.estChiffreOuPoint() = isDigit() || this == '.'

        private fun Char.estDansUnNom() = isLetterOrDigit() || this == '_'

        /** Noms des variables de [expr], chacun une fois, dans l'ordre où ils y apparaissent. */
        fun extraireVariables(expr: String): List<String> {
            val texte = expr.filterNot(Char::isWhitespace)
            val noms = linkedSetOf<String>()
            var i = 0
            while (i < texte.length) {
                if (!texte[i].isLetter()) {
                    i++
                    continue
                }
                val nom = texte.substring(i).takeWhile { it.estDansUnNom() }
                if (nom.lowercase() !in FONCTIONS) noms += nom
                i += nom.length
            }
            return noms.toList()
        }
    }
}
