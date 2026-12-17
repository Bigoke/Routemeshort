package za.co.houtenhuiz.routemeshort.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class HttpError(val code: Int, message: String) : IOException(message)

/** Keeps requests to a free service at least [gapMs] apart, as the services ask. */
class Pace(private val gapMs: Long) {
    private val lock = Mutex()
    private var last = 0L
    suspend fun await() = lock.withLock {
        val wait = last + gapMs - System.currentTimeMillis()
        if (wait in 1..gapMs) delay(wait)
        last = System.currentTimeMillis()
    }
}

object Http {
    const val AGENT = "RouteMeShort/1.0 (Houtenhuiz Development Studio; info@houtenhuiz.co.za)"
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()

    suspend fun get(url: String): String = send(Request.Builder().url(url))

    suspend fun post(url: String, json: String, key: String): String =
        send(Request.Builder().url(url).header("Authorization", key).post(json.toRequestBody("application/json".toMediaType())))

    suspend fun form(url: String, name: String, value: String): String =
        send(Request.Builder().url(url).post(okhttp3.FormBody.Builder().add(name, value).build()))

    private suspend fun send(b: Request.Builder): String = withContext(Dispatchers.IO) {
        val req = b.header("User-Agent", AGENT).build()
        repeat(2) { attempt ->
            client.newCall(req).execute().use { r ->
                val body = r.body?.string().orEmpty()
                if (r.isSuccessful) return@withContext body
                if ((r.code == 429 || r.code >= 500) && attempt == 0) return@use
                throw HttpError(r.code, "HTTP ${r.code}: ${body.take(200)}")
            }
            delay(2500)
        }
        throw IOException("No answer")
    }

    /** Follows a short link and returns the address it ends up at. */
    suspend fun resolve(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android 16)").build())
            .execute().use { it.request.url.toString() }
    }
}
