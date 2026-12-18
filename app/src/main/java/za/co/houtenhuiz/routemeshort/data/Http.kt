package za.co.houtenhuiz.routemeshort.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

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
    const val AGENT = "RouteMeShort/1.5 (Houtenhuiz Development Studio; info@houtenhuiz.co.za)"
    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS).readTimeout(40, TimeUnit.SECONDS).build()

    /** For things someone is waiting for: gives up on a stalled line quickly, so the retry gets a fresh one. */
    private val quick = client.newBuilder().connectTimeout(5, TimeUnit.SECONDS).readTimeout(6, TimeUnit.SECONDS).callTimeout(8, TimeUnit.SECONDS).build()

    suspend fun get(url: String, fast: Boolean = false): String = send(Request.Builder().url(url), if (fast) quick else client)

    suspend fun post(url: String, json: String, key: String): String =
        send(Request.Builder().url(url).header("Authorization", key).post(json.toRequestBody("application/json".toMediaType())), client)

    suspend fun post(url: String, json: String): String = send(Request.Builder().url(url).post(json.toRequestBody("application/json".toMediaType())), client)

    suspend fun form(url: String, name: String, value: String): String =
        send(Request.Builder().url(url).post(okhttp3.FormBody.Builder().add(name, value).build()), client)

    /** Runs the call and drops the connection as soon as nobody needs the answer any more. */
    private suspend fun answer(c: OkHttpClient, req: Request): Pair<Int, String> = suspendCancellableCoroutine { k ->
        val call = c.newCall(req)
        k.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (k.isActive) k.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                val r = runCatching { response.use { it.code to it.body?.string().orEmpty() } }
                if (k.isActive) r.fold({ k.resume(it) }, { k.resumeWithException(it) })
            }
        })
    }

    private suspend fun send(b: Request.Builder, c: OkHttpClient): String {
        val req = b.header("User-Agent", AGENT).build()
        val first = try { answer(c, req) } catch (e: IOException) { null }
        if (first != null) {
            if (first.first in 200..299) return first.second
            if (first.first != 429 && first.first < 500) throw HttpError(first.first, "HTTP ${first.first}: ${first.second.take(200)}")
            delay(2500)
        } else delay(300)
        val (code, body) = answer(c, req)
        if (code in 200..299) return body
        throw HttpError(code, "HTTP $code: ${body.take(200)}")
    }

    /** Follows a short link and returns the address it ends up at. */
    suspend fun resolve(url: String): String = withContext(Dispatchers.IO) {
        client.newCall(Request.Builder().url(url).header("User-Agent", "Mozilla/5.0 (Linux; Android 16)").build())
            .execute().use { it.request.url.toString() }
    }
}
