package com.telpirion.compose.downloads

import com.ericmschmidt.classicsreader.reader.CatalogSecurity
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import javax.net.ssl.HttpsURLConnection

/**
 * Minimal HTTPS client built on `HttpsURLConnection` with strict HTTPS-only redirect validation
 * (needed for GitHub Releases 302 redirects to `release-assets.githubusercontent.com`), size caps,
 * and streaming SHA-256 verification.
 */
internal object HttpsFetcher {
    private const val CONNECT_TIMEOUT_MS = 15_000
    private const val READ_TIMEOUT_MS = 30_000
    private const val MAX_REDIRECTS = 5
    private const val BUFFER_BYTES = 16 * 1024
    const val MAX_CATALOG_BYTES = 2L * 1024L * 1024L
    const val MAX_EPUB_BYTES = 50L * 1024L * 1024L
    private const val USER_AGENT = "ClassicsReaderAndroid"

    fun fetchText(urlString: String, maxBytes: Long = MAX_CATALOG_BYTES): String {
        val conn = openHttpsWithRedirects(urlString)
        try {
            val contentLength = conn.contentLengthLong
            if (contentLength > maxBytes) {
                throw IOException("Remote manifest exceeds allowed size ($contentLength bytes).")
            }
            val out = ByteArrayOutputStream()
            val buf = ByteArray(BUFFER_BYTES)
            var total = 0L
            conn.inputStream.use { input ->
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    total += n
                    if (total > maxBytes) {
                        throw IOException("Remote manifest exceeded size limit.")
                    }
                    out.write(buf, 0, n)
                }
            }
            return out.toString(Charsets.UTF_8.name())
        } finally {
            conn.disconnect()
        }
    }

    suspend fun downloadVerifiedFile(
        urlString: String,
        destTmp: File,
        expectedSizeBytes: Long,
        expectedSha256: String,
        maxBytes: Long = MAX_EPUB_BYTES,
        isCancelled: () -> Boolean = { false },
        onBytesRead: suspend (Long) -> Unit = {},
    ) {
        require(CatalogSecurity.isValidSha256(expectedSha256)) { "Invalid expected SHA-256." }
        if (expectedSizeBytes > maxBytes) {
            throw IOException("File exceeds maximum allowed download size.")
        }
        val expectedDigest = hexToBytes(expectedSha256.trim().lowercase())
        val parent = destTmp.parentFile
        if (parent != null && !parent.exists()) parent.mkdirs()
        if (destTmp.exists()) destTmp.delete()

        val conn = openHttpsWithRedirects(urlString)
        try {
            val contentLength = conn.contentLengthLong
            if (contentLength > maxBytes) {
                throw IOException("Remote file exceeds size limit.")
            }
            if (expectedSizeBytes > 0L && contentLength > 0L && contentLength != expectedSizeBytes) {
                throw IOException("Unexpected file size ($contentLength != $expectedSizeBytes).")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(BUFFER_BYTES)
            var total = 0L
            conn.inputStream.use { input ->
                FileOutputStream(destTmp).use { output ->
                    while (true) {
                        if (isCancelled()) throw IOException("Download cancelled.")
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes || (expectedSizeBytes > 0L && total > expectedSizeBytes)) {
                            throw IOException("Downloaded file exceeded expected size.")
                        }
                        digest.update(buf, 0, n)
                        output.write(buf, 0, n)
                        onBytesRead(n.toLong())
                    }
                    output.fd.sync()
                }
            }
            if (expectedSizeBytes > 0L && total != expectedSizeBytes) {
                throw IOException("Incomplete download ($total of $expectedSizeBytes bytes).")
            }
            val actualDigest = digest.digest()
            if (!MessageDigest.isEqual(actualDigest, expectedDigest)) {
                throw IOException("SHA-256 verification failed for ${destTmp.name}.")
            }
        } catch (t: Throwable) {
            destTmp.delete()
            throw t
        } finally {
            conn.disconnect()
        }
    }

    private fun openHttpsWithRedirects(initialUrl: String): HttpsURLConnection {
        var current = initialUrl
        for (hop in 0..MAX_REDIRECTS) {
            if (!CatalogSecurity.isSafeHttpsUrl(current)) {
                throw IOException("Blocked non-HTTPS URL: $current")
            }
            val url = URL(current)
            val conn = url.openConnection() as? HttpsURLConnection
                ?: throw IOException("Expected HTTPS connection for $current")
            conn.instanceFollowRedirects = false
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.requestMethod = "GET"
            conn.setRequestProperty("User-Agent", USER_AGENT)
            val code = conn.responseCode
            if (code in setOf(
                    HttpURLConnection.HTTP_MOVED_PERM,
                    HttpURLConnection.HTTP_MOVED_TEMP,
                    HttpURLConnection.HTTP_SEE_OTHER,
                    307,
                    308,
                )
            ) {
                val location = conn.getHeaderField("Location")
                conn.disconnect()
                if (location.isNullOrBlank()) throw IOException("Redirect missing Location header.")
                current = URL(url, location).toString()
                continue
            }
            if (code != HttpURLConnection.HTTP_OK) {
                conn.disconnect()
                throw IOException("HTTP $code while fetching ${url.path.substringAfterLast('/')}.")
            }
            return conn
        }
        throw IOException("Too many redirects while downloading.")
    }

    private fun hexToBytes(hex: String): ByteArray {
        val len = hex.length / 2
        val out = ByteArray(len)
        for (i in 0 until len) {
            val hi = Character.digit(hex[i * 2], 16)
            val lo = Character.digit(hex[i * 2 + 1], 16)
            out[i] = ((hi shl 4) or lo).toByte()
        }
        return out
    }
}
