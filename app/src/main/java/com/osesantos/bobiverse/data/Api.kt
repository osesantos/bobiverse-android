package com.osesantos.bobiverse.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.atomic.AtomicInteger

/** Cache lifetimes, the same as bobctl's. */
object Ttl {
    const val ME = 60_000L
    const val REPLICANT = 20_000L
    const val DEVICES = 60_000L
    const val INVENTORY = 30_000L
    const val EVENTS = 15_000L
    const val STARS = 10 * 60_000L
    const val SYSTEM = 10 * 60_000L
}

/** One read: the data (possibly stale) and the error that stopped a fresh read, if any. */
data class Fetched(val data: JsonElement?, val error: String? = null)

/**
 * Read-only Replicant Space client: every GET goes through the cache first, then the shared [budget].
 * The token is sent as a bearer header and never logged.
 */
class Api(
    private val baseUrl: String,
    private val http: OkHttpClient,
    private val token: () -> String?,
    private val budget: Budget,
    private val cache: JsonCache,
) {
    val calls = AtomicInteger()
    val hits = AtomicInteger()

    suspend fun get(key: String, path: String, query: Map<String, String> = emptyMap(), ttlMs: Long): Fetched {
        val cached = cache.get(key)
        if (cached?.fresh == true) {
            hits.incrementAndGet()
            return Fetched(cached.data)
        }
        val error = try {
            budget.acquire()
            val body = withContext(Dispatchers.IO) { call(path, query) }
            val data = json.parseToJsonElement(body)
            cache.put(key, data, ttlMs)
            return Fetched(data)
        } catch (e: RateLimited) {
            e.message
        } catch (e: ApiError) {
            e.message
        } catch (e: java.io.IOException) {
            "network: ${e.message}"
        }
        return Fetched(cached?.data, error)
    }

    fun invalidate(vararg keys: String) = keys.forEach(cache::delete)

    private fun call(path: String, query: Map<String, String>): String {
        val url = (baseUrl.trimEnd('/') + path).toHttpUrl().newBuilder()
            .apply { query.forEach { (k, v) -> addQueryParameter(k, v) } }
            .build()
        val request = Request.Builder().url(url)
            .header("Authorization", "Bearer ${token().orEmpty()}")
            .header("Accept", "application/json")
            .build()
        calls.incrementAndGet()
        http.newCall(request).execute().use { r ->
            val body = r.body.string()
            if (r.code == 429) {
                budget.pause(r.header("Retry-After")?.toLongOrNull() ?: 60)
                throw ApiError("rate limited by the API")
            }
            if (!r.isSuccessful) {
                val msg = runCatching { json.parseToJsonElement(body).obj().let { it.str("error").ifEmpty { it.str("message") } } }.getOrNull()
                throw ApiError("${r.code} ${msg.orEmpty().ifEmpty { r.message }}".trim())
            }
            return body
        }
    }
}

class ApiError(message: String) : Exception(message)

const val API_BASE = "https://api.replicant.space"
