package com.javi.javify.update

import android.app.Application
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.javi.javify.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

object Updater {
    /**
     * El APK descargado (~unos MB) se quedaba en la caché tras instalarlo. Se borran los
     * de versiones ya instaladas; uno más nuevo se deja por si el instalador sigue abierto.
     */
    fun cleanInstalled(context: Context) {
        val dir = File(context.cacheDir, "updates")
        dir.listFiles()?.forEach { file ->
            val code = Regex("""javify-(\d+)\.apk""").matchEntire(file.name)?.groupValues?.get(1)?.toIntOrNull()
            if (code == null || code <= BuildConfig.VERSION_CODE) file.delete()
        }
    }
}

/** Una versión publicada en GitHub Releases. */
data class ReleaseInfo(
    val versionName: String,
    val versionCode: Int,
    val notes: String,
    val apkUrl: String,
)

sealed interface UpdateState {
    data object Idle : UpdateState
    data class Available(val release: ReleaseInfo) : UpdateState
    data class Downloading(val release: ReleaseInfo, val progress: Float?) : UpdateState
    data class Error(val message: String) : UpdateState
}

/**
 * Comprueba la última versión publicada en GitHub Releases (repo público, sin clave de API)
 * y, si el usuario quiere, la descarga y abre el instalador de Android.
 *
 * Formato de cada release (lo genera publicar.ps1):
 *  - tag "v<versionName>"
 *  - un adjunto "javify-<versionCode>.apk"
 */
class UpdateViewModel(app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private var checked = false

    /** Se llama al abrir la app; sólo comprueba una vez por proceso. */
    fun checkOnce() {
        if (checked || BuildConfig.UPDATE_REPO.isBlank()) return
        checked = true
        viewModelScope.launch {
            val latest = runCatching { fetchLatest(BuildConfig.UPDATE_REPO) }.getOrNull()
            if (latest != null && latest.versionCode > BuildConfig.VERSION_CODE) {
                _state.value = UpdateState.Available(latest)
            }
        }
    }

    fun dismiss() {
        _state.value = UpdateState.Idle
    }

    /**
     * Descarga el APK y abre el instalador. Si falta el permiso "instalar apps desconocidas",
     * abre los ajustes para darlo; el diálogo sigue abierto para volver a pulsar Actualizar.
     */
    fun downloadAndInstall(context: Context, release: ReleaseInfo) {
        if (!canInstall(context)) {
            openInstallPermissionSettings(context)
            return
        }
        viewModelScope.launch {
            _state.value = UpdateState.Downloading(release, null)
            try {
                val apk = download(release) { p ->
                    _state.value = UpdateState.Downloading(release, p)
                }
                _state.value = UpdateState.Idle
                launchInstaller(context, apk)
            } catch (e: Exception) {
                _state.value = UpdateState.Error("No se pudo descargar la actualización: ${e.message}")
            }
        }
    }

    private fun canInstall(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    private fun openInstallPermissionSettings(context: Context) {
        val intent = Intent(
            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
            Uri.parse("package:${context.packageName}"),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private suspend fun fetchLatest(repo: String): ReleaseInfo? = withContext(Dispatchers.IO) {
        val conn = open("https://api.github.com/repos/$repo/releases/latest").apply {
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            if (conn.responseCode != 200) return@withContext null
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            val assets = json.getJSONArray("assets")
            val apkName = Regex("""javify-(\d+)\.apk""")
            for (i in 0 until assets.length()) {
                val asset = assets.getJSONObject(i)
                val match = apkName.matchEntire(asset.optString("name")) ?: continue
                return@withContext ReleaseInfo(
                    versionName = json.optString("tag_name").removePrefix("v"),
                    versionCode = match.groupValues[1].toInt(),
                    notes = json.optString("body").trim(),
                    apkUrl = asset.getString("browser_download_url"),
                )
            }
            null
        } finally {
            conn.disconnect()
        }
    }

    private suspend fun download(release: ReleaseInfo, onProgress: (Float?) -> Unit): File =
        withContext(Dispatchers.IO) {
            val dir = File(getApplication<Application>().cacheDir, "updates").apply {
                deleteRecursively(); mkdirs()
            }
            val target = File(dir, "javify-${release.versionCode}.apk")
            val conn = open(release.apkUrl).apply { readTimeout = 30_000 }
            try {
                if (conn.responseCode != 200) throw IOException("HTTP ${conn.responseCode}")
                val total = conn.contentLengthLong
                conn.inputStream.use { input ->
                    target.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var done = 0L
                        var lastReported = -1
                        while (true) {
                            val n = input.read(buffer)
                            if (n < 0) break
                            output.write(buffer, 0, n)
                            done += n
                            if (total > 0) {
                                val pct = (done * 100 / total).toInt()
                                if (pct != lastReported) {
                                    lastReported = pct
                                    onProgress(pct / 100f)
                                }
                            }
                        }
                    }
                }
                target
            } finally {
                conn.disconnect()
            }
        }

    private fun launchInstaller(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 10_000
            readTimeout = 10_000
            instanceFollowRedirects = true
            setRequestProperty("User-Agent", "Javify/${BuildConfig.VERSION_NAME}")
        }
}
