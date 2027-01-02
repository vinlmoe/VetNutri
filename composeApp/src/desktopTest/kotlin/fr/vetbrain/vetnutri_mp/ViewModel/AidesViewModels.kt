package fr.vetbrain.vetnutri_mp.ViewModel

import fr.vetbrain.vetnutri_mp.Utils.AppDispatchers
import java.lang.reflect.Method
import java.lang.reflect.ParameterizedType
import java.lang.reflect.Proxy
import java.lang.reflect.Type
import java.lang.reflect.WildcardType
import java.util.concurrent.Executors
import kotlin.coroutines.Continuation
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield

/** Essais où l'interface, les calculs et les lectures partagent un seul fil : tout s'y suit dans l'ordre. */
abstract class SocleUnSeulFil {
    protected val fil = Executors.newSingleThreadExecutor().asCoroutineDispatcher()

    @BeforeTest
    fun toutSurUnFil() = AppDispatchers.setDispatchers(io = fil, default = fil, main = fil)

    @AfterTest
    fun rendreLesFils() {
        AppDispatchers.resetDispatchers()
        fil.close()
    }

    protected fun surUnFil(essai: suspend CoroutineScope.() -> Unit) = runBlocking(fil) { essai() }

    /** Rend le fil assez de fois pour que tout ce qui y est déjà lancé finisse. */
    protected suspend fun laisserFinir() = repeat(200) { yield() }
}

/**
 * [T] factice : [reponse] reçoit le nom de la méthode et ses arguments ; à défaut de réponse (null), la méthode rend
 * une valeur neutre (liste vide, faux, zéro… ou null).
 */
inline fun <reified T : Any> faux(noinline reponse: (String, List<Any?>) -> Any? = { _, _ -> null }): T =
    faux(T::class.java, reponse)

fun <T : Any> faux(type: Class<T>, reponse: (String, List<Any?>) -> Any?): T = type.cast(
    Proxy.newProxyInstance(type.classLoader, arrayOf(type)) { objet, methode, arguments ->
        when (methode.name) {
            "toString" -> "Faux ${type.simpleName}"
            "hashCode" -> System.identityHashCode(objet)
            "equals" -> objet === arguments[0]
            else -> reponse(methode.name, arguments.orEmpty().toList()) ?: valeurNeutre(typeRendu(methode))
        }
    }
)

/** Type rendu par [methode] ; pour une fonction suspend, celui de la `Continuation` reçue en dernier. */
private fun typeRendu(methode: Method): Class<*>? {
    val continuation = methode.genericParameterTypes.lastOrNull() as? ParameterizedType
    if (continuation?.rawType != Continuation::class.java) return methode.returnType
    var type: Type = continuation.actualTypeArguments.single()
    if (type is WildcardType) type = type.lowerBounds.firstOrNull() ?: type.upperBounds.first()
    if (type is ParameterizedType) type = type.rawType
    return type as? Class<*>
}

private fun valeurNeutre(type: Class<*>?): Any? = when (type) {
    List::class.java -> emptyList<Any>()
    Map::class.java -> emptyMap<Any, Any>()
    Flow::class.java -> flowOf(emptyList<Any>())
    Boolean::class.javaPrimitiveType, Boolean::class.javaObjectType -> false
    Int::class.javaPrimitiveType, Int::class.javaObjectType -> 0
    Unit::class.java -> Unit
    else -> null
}
