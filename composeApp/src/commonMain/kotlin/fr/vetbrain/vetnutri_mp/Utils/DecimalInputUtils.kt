package fr.vetbrain.vetnutri_mp.Utils

/** Saisie réduite à un nombre décimal : chiffres et première virgule ou premier point, écrit « , ». */
fun normalizeDecimalInput(input: String): String {
    if (input.isEmpty()) return ""

    val output = StringBuilder()
    var hasDecimalSeparator = false

    input.forEach { char ->
        when {
            char.isDigit() -> output.append(char)
            (char == ',' || char == '.') && !hasDecimalSeparator -> {
                if (output.isEmpty()) output.append('0')
                output.append(',')
                hasDecimalSeparator = true
            }
        }
    }

    return output.toString()
}

/** Nombre écrit avec une virgule ou un point ; null si le texte n'en est pas un. */
fun String.enNombre(): Double? = trim().replace(',', '.').toDoubleOrNull()

/** Nombre strictement positif, à virgule ou à point ; null sinon. */
fun parsePositiveDecimal(input: String): Double? = input.enNombre()?.takeIf { it > 0.0 }
