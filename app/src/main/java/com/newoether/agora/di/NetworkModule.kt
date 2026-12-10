package com.newoether.agora.di

import com.newoether.agora.api.HttpClient
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import org.koin.core.module.Module
import org.koin.dsl.module
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

/**
 * Retrofit construction that reuses the process-wide [HttpClient.client] OkHttp instance, so a
 * declarative API layer inherits the same proxy, tracing, and cleartext-credential guard as the
 * custom streaming pipeline instead of opening a second connection pool.
 */
object NetworkFactory {
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

    fun defaultJson(): Json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    fun retrofit(
        baseUrl: String,
        client: OkHttpClient = HttpClient.client,
        jsonFormat: Json = defaultJson(),
    ): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(jsonFormat.asConverterFactory(JSON_MEDIA_TYPE))
        .build()
}

/**
 * Koin definitions for the network stack.
 *
 * [Retrofit] is a parameterized factory because the app talks to many provider base URLs: call
 * `get<Retrofit> { parametersOf("https://api.example.com/") }` to obtain a client for one host.
 */
fun networkModule(): Module = module {
    single<OkHttpClient> { HttpClient.client }
    single { NetworkFactory.defaultJson() }
    factory<Retrofit> { (baseUrl: String) ->
        NetworkFactory.retrofit(baseUrl, get<OkHttpClient>(), get<Json>())
    }
}