package com.boox.day.api

import com.boox.day.BuildConfig
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

/**
 * OpenRouter API client.
 *
 * AI runs only on the user's own OpenRouter key (Oct 2026, both flavors): no build key, no
 * server-delivered key. The key is read at request time, so a newly saved key works at once.
 */
object OpenRouterClient {

    private const val BASE_URL = "https://openrouter.ai/api/v1/"

    /** The key in use (OpenRouter's or the custom endpoint's, Dec 2026), or "" when none is saved. */
    fun getActiveApiKey(): String = AiEndpoint.apiKey()

    /** True when AI requests can go out: an OpenRouter key, or a usable custom endpoint (AiEndpoint). */
    fun hasApiKey(): Boolean = AiEndpoint.ready

    // Dynamic auth interceptor - resolves key and address at request time. Dec 2026: with the user's
    // own endpoint (AiEndpoint), chat/completions goes there instead, without a header when it has no key
    private val authInterceptor = Interceptor { chain ->
        val original = chain.request()
        val custom = if (AiEndpoint.isCustom) AiEndpointSettings.chatUrl(AiEndpoint.settings.baseUrl) else null
        val builder = original.newBuilder()
        if (custom != null && original.url.encodedPath.endsWith("/chat/completions")) builder.url(custom)
        val key = getActiveApiKey()
        if (key.isNotEmpty()) builder.addHeader("Authorization", "Bearer $key")
        chain.proceed(builder.build())
    }

    // SECURITY: Only log in debug builds to prevent sensitive data exposure
    private val loggingInterceptor = HttpLoggingInterceptor().apply {
        level = if (BuildConfig.DEBUG) {
            HttpLoggingInterceptor.Level.BASIC  // Log method, URL, response code only
        } else {
            HttpLoggingInterceptor.Level.NONE   // No logging in release
        }
    }

    private val okHttpClient = OkHttpClient.Builder()
        .addInterceptor(authInterceptor)
        .addInterceptor(loggingInterceptor)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)  // Longer for vision models
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()

    private val retrofit = Retrofit.Builder()
        .baseUrl(BASE_URL)
        .client(okHttpClient)
        .addConverterFactory(GsonConverterFactory.create())
        .build()

    val service: OpenRouterService = retrofit.create(OpenRouterService::class.java)
}
