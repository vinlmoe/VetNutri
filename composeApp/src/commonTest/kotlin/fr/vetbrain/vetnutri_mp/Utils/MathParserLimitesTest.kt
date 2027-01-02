package fr.vetbrain.vetnutri_mp.Utils

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** Une équation reçue (fichier, cas, copie) ne peut ni faire déborder la pile ni occuper le calcul. */
class MathParserLimitesTest {

    @Test
    fun imbricationProfondeRefuseeSansDebordement() {
        val profonde = "(".repeat(5000) + "1" + ")".repeat(5000)
        assertNull(ExpressionEvaluator.evaluer(profonde))
        assertNull(ExpressionEvaluator.evaluer("-".repeat(1500) + "1"))
    }

    @Test
    fun expressionTropLongueRefusee() {
        val longue = (1..1200).joinToString("+") { "1" }
        assertNull(ExpressionEvaluator.evaluer(longue))
    }

    @Test
    fun ouEtEt_moinsPrioritairesQueLesComparaisons() {
        fun valeur(expression: String) = ExpressionEvaluator.evaluer(expression, mapOf("wL" to 3.0, "BW" to 4.0))
        for ((expression, attendu) in listOf(
            "wL==1|wL==3" to 1.0, "wL == 1 || wL == 2" to 0.0, "wL>2&BW>5" to 0.0, "wL>2 && BW<5" to 1.0,
            "1|0&0" to 1.0, "(1|0)&0" to 0.0, "0|2" to 1.0, "if(wL<3|BW<5,10,20)\n" to 10.0
        )) assertEquals(attendu, valeur(expression), expression)
        for (fausse in listOf("1|", "|1", "1&", "1|||0", "1&|0")) assertNull(valeur(fausse), fausse)
        assertEquals(listOf("wL", "BW"), ExpressionEvaluator.extraireVariables("if(wL==1|BW>2,1,0)"))
    }

    @Test
    fun expressionsOrdinairesInchangees() {
        assertEquals(8.0, ExpressionEvaluator.evaluer("((((2))))*(3+1)"))
        assertEquals(-2.0, ExpressionEvaluator.evaluer("--(-2)"))
        val imbriquee = "(".repeat(MathParser.PROFONDEUR_MAX - 1) + "1" + ")".repeat(MathParser.PROFONDEUR_MAX - 1)
        assertEquals(1.0, ExpressionEvaluator.evaluer(imbriquee))
    }
}
