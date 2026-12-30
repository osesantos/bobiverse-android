package com.osesantos.bobiverse.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.atomic.AtomicInteger

/** The action budget: 50 commands a minute (the API allows 60), bursts of 3, as bobctl. */
fun actionBudget(now: () -> Long, sleep: suspend (Long) -> Unit = { kotlinx.coroutines.delay(it) }) =
    Budget(now, sleep, intervalMs = 1_200, burst = 3)

/** Cache lifetimes, the same as bobctl's. */
object Ttl {
    const val ME = 60_000L
    const val REPLICANT = 20_000L
    const val DEVICES = 60_000L
    const val INVENTORY = 30_000L
    const val EVENTS = 15_000L
    const val STARS = 10 * 60_000L
    const val SYSTEM = 10 * 60_000L
    const val LOGS = 15_000L
    const val BLUEPRINTS = 30 * 60_000L
    const val MESSAGES = 30_000L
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

    /** Unread inbox messages, from the X-Replicant-Space-Unread-Count header every response carries; -1 until seen. */
    val unread = AtomicInteger(-1)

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

    /**
     * Marks inbox messages read, like bobctl's MarkRead: housekeeping rather than a game command, so it is not in
     * commands.json. Sent once through the [actions] budget; the cached inbox is dropped.
     */
    suspend fun markRead(ids: List<Long>, actions: Budget): Fetched {
        val body = kotlinx.serialization.json.JsonObject(mapOf("ids" to kotlinx.serialization.json.JsonArray(ids.map { kotlinx.serialization.json.JsonPrimitive(it) })))
        return post(CommandRequest("POST", "/v1/messages/read", body), actions).also { if (it.error == null) cache.delete("messages"); cache.delete("messages-unread") }
    }

    /** Posts never retry, not even OkHttp's silent reconnect: a command reaches the game at most once. */
    private val once by lazy { http.newBuilder().retryOnConnectionFailure(false).build() }

    /**
     * Sends a command once through the [actions] budget. Any failure is returned as text and never retried;
     * a 429 pauses every action until its Retry-After.
     */
    suspend fun post(req: CommandRequest, actions: Budget): Fetched = try {
        actions.acquire()
        withContext(Dispatchers.IO) {
            val r = Request.Builder().url(baseUrl.trimEnd('/') + req.path)
                .header("Authorization", "Bearer ${token().orEmpty()}")
                .method(req.method, req.body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            calls.incrementAndGet()
            once.newCall(r).execute().use { resp ->
                resp.header("X-Replicant-Space-Unread-Count")?.toIntOrNull()?.let(unread::set)
                val body = resp.body.string()
                val parsed = runCatching { json.parseToJsonElement(body) }.getOrNull()
                when {
                    resp.code == 429 -> {
                        actions.pause(resp.header("Retry-After")?.toLongOrNull() ?: 60)
                        Fetched(parsed, "rate limited by the API; actions paused")
                    }
                    !resp.isSuccessful -> Fetched(parsed, "${resp.code} " + parsed.obj().let { it.str("error").ifEmpty { it.str("message") } }.ifEmpty { resp.message })
                    else -> Fetched(parsed ?: EMPTY)
                }
            }
        }
    } catch (e: RateLimited) {
        Fetched(null, e.message)
    } catch (e: java.io.IOException) {
        Fetched(null, "network: ${e.message} (not retried; check the game before sending again)")
    }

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
            r.header("X-Replicant-Space-Unread-Count")?.toIntOrNull()?.let(unread::set)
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
