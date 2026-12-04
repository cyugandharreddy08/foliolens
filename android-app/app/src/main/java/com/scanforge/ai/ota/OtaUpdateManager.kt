package com.scanforge.ai.ota

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.scanforge.ai.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

@Serializable
data class OtaManifest(
    val latestVersionCode: Int,
    val latestVersionName: String,
    val minSupportedVersionCode: Int = 1,
    val forceUpdate: Boolean = true,
    val apkUrl: String,
    val releaseNotes: String = ""
)

sealed class OtaState {
    data object UpToDate : OtaState()
    data class UpdateRequired(
        val manifest: OtaManifest,
        val isForced: Boolean,
        val isDownloading: Boolean = false,
        val progress: Float = 0f,
        val error: String? = null
    ) : OtaState()
}

object OtaUpdateManager {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun checkForUpdate(): OtaState = withContext(Dispatchers.IO) {
        try {
            val conn = (URL(BuildConfig.OTA_MANIFEST_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
                requestMethod = "GET"
            }
            if (conn.responseCode != HttpURLConnection.HTTP_OK) {
                return@withContext OtaState.UpToDate
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val manifest = json.decodeFromString<OtaManifest>(body)
            val current = BuildConfig.VERSION_CODE
            if (manifest.latestVersionCode > current) {
                val forced = manifest.forceUpdate || current < manifest.minSupportedVersionCode
                OtaState.UpdateRequired(manifest = manifest, isForced = forced)
            } else {
                OtaState.UpToDate
            }
        } catch (_: Throwable) {
            // Do not block offline usage if network is unavailable
            OtaState.UpToDate
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        manifest: OtaManifest,
        onProgress: (Float) -> Unit
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val updatesDir = File(context.cacheDir, "updates").apply { mkdirs() }
            val apkFile = File(updatesDir, "foliolens-${manifest.latestVersionName}.apk")

            val conn = (URL(manifest.apkUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 30000
                instanceFollowRedirects = true
            }
            val totalBytes = conn.contentLengthLong.coerceAtLeast(1L)
            var downloaded = 0L

            conn.inputStream.use { input ->
                FileOutputStream(apkFile).use { output ->
                    val buf = ByteArray(8192)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        onProgress((downloaded.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                    }
                }
            }

            withContext(Dispatchers.Main) {
                triggerApkInstall(context, apkFile)
            }
        }
    }

    private fun triggerApkInstall(context: Context, apkFile: File) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            !context.packageManager.canRequestPackageInstalls()
        ) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(settingsIntent)
            return
        }

        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(installIntent)
    }
}
