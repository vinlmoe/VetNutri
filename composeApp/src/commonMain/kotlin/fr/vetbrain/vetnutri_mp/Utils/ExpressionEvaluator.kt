package fr.vetbrain.vetnutri_mp.Utils

/** Point d'entrée des équations : une lecture neuve par appel ([MathParser]), utilisable depuis plusieurs threads. */
object ExpressionEvaluator {

    /** Valeur de [expression], une variable sans valeur comptant 0 ; null si elle est mal écrite ou incalculable. */
    fun evaluer(expression: String, variables: Map<String, Double> = emptyMap()): Double? =
        try {
            MathParser().evaluer(expression, variables)
        } catch (_: MathParserException) {
            null
        }

    /** Noms des variables de [expression], chacun une fois, dans l'ordre où ils y apparaissent. */
    fun extraireVariables(expression: String): List<String> = MathParser.extraireVariables(expression)
}
