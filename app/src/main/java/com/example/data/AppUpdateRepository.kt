package com.example.data

import android.content.Context
import com.example.model.AppUpdateManifest
import com.example.model.CachedUpdateData
import com.example.model.ReleaseEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class AppUpdateRepository(context: Context) {
    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadCached(): CachedUpdateData? {
        val rawJson = prefs.getString(KEY_MANIFEST_JSON, null) ?: return null
        val checkedAt = prefs.getLong(KEY_LAST_CHECKED_MILLIS, 0L)
        val manifest = parseManifest(rawJson) ?: return null
        return CachedUpdateData(manifest = manifest, lastCheckedMillis = checkedAt)
    }

    suspend fun fetchAndCacheLatest(): Result<CachedUpdateData> = withContext(Dispatchers.IO) {
        var connection: HttpURLConnection? = null
        try {
            val url = URL(UPDATE_JSON_URL)
            connection = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = TIMEOUT_MILLIS
                readTimeout = TIMEOUT_MILLIS
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Cache-Control", "no-cache")
            }

            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                return@withContext Result.failure(
                    IllegalStateException("HTTP $code")
                )
            }

            val rawJson = connection.inputStream.use { input ->
                val buffer = ByteArray(4096)
                val out = ByteArrayOutputStream()
                var total = 0
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_RESPONSE_BYTES) {
                        throw IllegalStateException("Yanıt boyutu sınırı aşıldı.")
                    }
                    out.write(buffer, 0, read)
                }
                out.toString(Charsets.UTF_8.name())
            }

            val manifest = parseManifest(rawJson)
                ?: return@withContext Result.failure(
                    IllegalStateException("Sürüm bilgisi okunamadı.")
                )

            val checkedAt = System.currentTimeMillis()
            prefs.edit()
                .putString(KEY_MANIFEST_JSON, rawJson)
                .putLong(KEY_LAST_CHECKED_MILLIS, checkedAt)
                .apply()

            Result.success(CachedUpdateData(manifest = manifest, lastCheckedMillis = checkedAt))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    private fun parseManifest(rawJson: String): AppUpdateManifest? {
        return try {
            val root = JSONObject(rawJson)
            val latestCode = root.optInt("latestVersionCode", -1)
            if (latestCode < 0) return null

            val latestName = root.optString("latestVersionName", latestCode.toString()).trim()
            val apkUrl = root.optString("apkUrl", "").trim()
            val releasesArray = root.optJSONArray("releases") ?: JSONArray()

            val releases = mutableListOf<ReleaseEntry>()
            for (i in 0 until releasesArray.length()) {
                val obj = releasesArray.optJSONObject(i) ?: continue
                val versionCode = obj.optInt("versionCode", 0)
                val versionName = obj.optString("versionName", versionCode.toString()).trim()
                val date = obj.optString("date", "").trim()
                val notesArray = obj.optJSONArray("notes") ?: JSONArray()
                val notes = mutableListOf<String>()
                for (j in 0 until notesArray.length()) {
                    val note = notesArray.optString(j, "").trim()
                    if (note.isNotEmpty()) notes.add(note)
                }
                releases.add(
                    ReleaseEntry(
                        versionCode = versionCode,
                        versionName = versionName,
                        date = date,
                        notes = notes
                    )
                )
            }

            AppUpdateManifest(
                latestVersionCode = latestCode,
                latestVersionName = latestName,
                apkUrl = apkUrl,
                releases = releases.sortedByDescending { it.versionCode }
            )
        } catch (_: Exception) {
            null
        }
    }

    suspend fun downloadApk(
        apkUrl: String,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val trimmedUrl = apkUrl.trim()
        if (!trimmedUrl.startsWith("https://")) {
            return@withContext Result.failure(
                IllegalArgumentException("Geçerli bir HTTPS indirme bağlantısı gerekli.")
            )
        }

        val updatesDir = File(appContext.cacheDir, UPDATES_DIR_NAME).apply { mkdirs() }
        val targetFile = File(updatesDir, APK_FILE_NAME)
        if (targetFile.exists()) {
            targetFile.delete()
        }

        var connection: HttpURLConnection? = null
        try {
            var currentUrl = trimmedUrl
            var redirectCount = 0
            while (true) {
                connection?.disconnect()
                val parsed = URL(currentUrl)
                if (parsed.protocol != "https") {
                    throw IllegalStateException("Güvenli olmayan yönlendirme engellendi.")
                }
                connection = (parsed.openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    requestMethod = "GET"
                    connectTimeout = DOWNLOAD_CONNECT_TIMEOUT_MILLIS
                    readTimeout = DOWNLOAD_READ_TIMEOUT_MILLIS
                    setRequestProperty("Accept", "application/vnd.android.package-archive, */*")
                }
                val responseCode = connection.responseCode
                if (responseCode in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IllegalStateException("Yönlendirme adresi bulunamadı.")
                    redirectCount++
                    if (redirectCount > MAX_REDIRECTS) {
                        throw IllegalStateException("Çok fazla yönlendirme yapıldı.")
                    }
                    currentUrl = URL(parsed, location).toString()
                    continue
                }
                if (responseCode != HttpURLConnection.HTTP_OK) {
                    throw IllegalStateException("APK indirilemedi (HTTP $responseCode).")
                }
                break
            }

            val totalBytes = connection.contentLengthLong
            var downloadedBytes = 0L
            var lastReportedProgress = -2

            connection.inputStream.use { input ->
                FileOutputStream(targetFile).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        downloadedBytes += read
                        if (downloadedBytes > MAX_APK_BYTES) {
                            throw IllegalStateException("APK dosyası boyut sınırını aşıyor.")
                        }
                        output.write(buffer, 0, read)
                        val progress = if (totalBytes > 0L) {
                            ((downloadedBytes * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        } else {
                            -1
                        }
                        if (progress != lastReportedProgress) {
                            lastReportedProgress = progress
                            withContext(Dispatchers.Main.immediate) {
                                onProgress(progress)
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (targetFile.length() == 0L) {
                targetFile.delete()
                throw IllegalStateException("İndirilen APK dosyası boş.")
            }
            Result.success(targetFile)
        } catch (e: CancellationException) {
            targetFile.delete()
            throw e
        } catch (e: Exception) {
            targetFile.delete()
            Result.failure(e)
        } finally {
            connection?.disconnect()
        }
    }

    companion object {
        const val UPDATE_JSON_URL =
            "https://raw.githubusercontent.com/muzafferpolat/okuma-defteri-releases/refs/heads/main/version.json"
        private const val PREFS_NAME = "app_update_cache"
        private const val KEY_MANIFEST_JSON = "manifest_json"
        private const val KEY_LAST_CHECKED_MILLIS = "last_checked_millis"
        private const val TIMEOUT_MILLIS = 8000
        private const val MAX_RESPONSE_BYTES = 256 * 1024
        private const val UPDATES_DIR_NAME = "updates"
        private const val APK_FILE_NAME = "okuma-defteri-update.apk"
        private const val DOWNLOAD_CONNECT_TIMEOUT_MILLIS = 12000
        private const val DOWNLOAD_READ_TIMEOUT_MILLIS = 30000
        private const val MAX_REDIRECTS = 5
        private const val MAX_APK_BYTES = 200L * 1024L * 1024L
    }
}
