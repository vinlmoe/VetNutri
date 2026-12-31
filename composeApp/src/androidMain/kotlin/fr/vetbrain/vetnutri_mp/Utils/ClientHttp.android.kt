package fr.vetbrain.vetnutri_mp.Utils

import io.ktor.client.HttpClient
import io.ktor.client.HttpClientConfig
import io.ktor.client.engine.android.Android

internal actual fun clientHttp(configuration: HttpClientConfig<*>.() -> Unit): HttpClient =
        HttpClient(Android, configuration)
