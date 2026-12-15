package dev.slev.dshremote

import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

/**
 * Identifies a DSH web host by fetching its anonymously served web manifest.
 * This is a convenience check only; access control remains with DSH itself.
 */
object DshProbe {
    sealed interface Result {
        data object Dsh : Result
        data class NotDsh(val httpStatus: Int) : Result
        data class Unreachable(val detail: String?) : Result
    }

    private const val MAX_MANIFEST_BYTES = 64 * 1024

    fun probe(
        baseUrl: String,
        connectTimeoutMs: Int = 3_500,
        readTimeoutMs: Int = 3_500,
    ): Result {
        val manifestUrl = baseUrl.trimEnd('/') + "/manifest.webmanifest"
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(manifestUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = connectTimeoutMs
                readTimeout = readTimeoutMs
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty(
                    "Accept",
                    "application/manifest+json, application/json;q=0.9, */*;q=0.8",
                )
            }
            val status = connection.responseCode
            if (status !in 200..299) {
                Result.NotDsh(status)
            } else {
                val body = connection.inputStream.use { readLimited(it, MAX_MANIFEST_BYTES) }
                if (isDshManifest(body)) Result.Dsh else Result.NotDsh(status)
            }
        } catch (_: SocketTimeoutException) {
            Result.Unreachable("timeout")
        } catch (e: IOException) {
            Result.Unreachable(e.javaClass.simpleName)
        } finally {
            connection?.disconnect()
        }
    }

    fun isDshManifest(json: String): Boolean = try {
        val manifest = JSONObject(json)
        manifest.optString("name") == "DeepSeek Harness" ||
            manifest.optString("short_name") == "DSH"
    } catch (_: JSONException) {
        false
    }

    private fun readLimited(input: InputStream, limit: Int): String {
        val output = ByteArrayOutputStream()
        val buffer = ByteArray(4 * 1024)
        var total = 0
        while (total < limit) {
            val read = input.read(buffer, 0, minOf(buffer.size, limit - total))
            if (read < 0) break
            output.write(buffer, 0, read)
            total += read
        }
        return output.toString(Charsets.UTF_8.name())
    }
}
