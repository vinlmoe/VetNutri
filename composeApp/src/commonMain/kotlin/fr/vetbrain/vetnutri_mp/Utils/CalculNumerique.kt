package fr.vetbrain.vetnutri_mp.Utils

/**
 * Point cherché entre [de] et [vers] (dans un ordre ou dans l'autre), après [tours] partages de l'intervalle en deux.
 * [avancer] : le point cherché est plus loin de [de] que celui qui est essayé.
 */
internal inline fun dichotomie(de: Double, vers: Double, tours: Int, avancer: (Double) -> Boolean): Double {
    var a = de
    var b = vers
    repeat(tours) {
        val milieu = (a + b) / 2.0
        if (avancer(milieu)) a = milieu else b = milieu
    }
    return (a + b) / 2.0
}
