package com.apom.music.feature.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.NewReleases
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dagger.hilt.android.qualifiers.ApplicationContext
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.isSuccess
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import javax.inject.Inject
import javax.inject.Singleton

const val APOM_RELEASES_API_URL = "https://api.github.com/repos/alfredafard/apom/releases/latest"
const val APOM_RELEASES_PAGE_URL = "https://github.com/alfredafard/apom/releases"

fun getAppVersionName(context: Context): String = runCatching {
    val pkgInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getPackageInfo(
            context.packageName,
            android.content.pm.PackageManager.PackageInfoFlags.of(0),
        )
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(context.packageName, 0)
    }
    pkgInfo.versionName.orEmpty().ifBlank { "1.1.0" }
}.getOrDefault("1.1.0")

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class UpdateAvailable(
        val currentVersion: String,
        val latestVersion: String,
        val releaseName: String,
        val releaseNotes: String,
        val releasePageUrl: String,
        val apkDownloadUrl: String?,
        val apkSizeBytes: Long?,
    ) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

@Singleton
class GitHubUpdateChecker @Inject constructor(
    @ApplicationContext private val context: Context,
    private val httpClient: HttpClient,
    private val json: Json,
) {
    val currentVersion: String
        get() = getAppVersionName(context)

    suspend fun checkLatestRelease(): UpdateCheckState {
        val current = currentVersion
        return runCatching {
            val response = httpClient.get(APOM_RELEASES_API_URL) {
                header(HttpHeaders.Accept, "application/vnd.github+json")
                header(HttpHeaders.UserAgent, "APOM/$current")
            }
            if (!response.status.isSuccess()) {
                val hint = if (response.status.value == 404) {
                    "No published release found on GitHub yet."
                } else {
                    "GitHub returned HTTP ${response.status.value}."
                }
                return@runCatching UpdateCheckState.Error(hint)
            }

            val obj = json.parseToJsonElement(response.bodyAsText()).jsonObject
            val tagName = obj["tag_name"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            if (tagName.isBlank()) {
                return@runCatching UpdateCheckState.Error("Release tag missing from GitHub response.")
            }
            val latestVersion = normalizeVersion(tagName)
            val releaseName = obj["name"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { "APOM $tagName" }
            val releaseNotes = obj["body"]?.jsonPrimitive?.contentOrNull.orEmpty().trim()
            val htmlUrl = obj["html_url"]?.jsonPrimitive?.contentOrNull.orEmpty().ifBlank { APOM_RELEASES_PAGE_URL }

            val assets = obj["assets"]?.jsonArray
            val apkAsset = assets
                ?.mapNotNull { runCatching { it.jsonObject }.getOrNull() }
                ?.firstOrNull { asset ->
                    val name = asset["name"]?.jsonPrimitive?.contentOrNull.orEmpty().lowercase()
                    name.endsWith(".apk")
                }
            val apkUrl = apkAsset?.get("browser_download_url")?.jsonPrimitive?.contentOrNull
            val apkSize = apkAsset?.get("size")?.jsonPrimitive?.longOrNull

            if (isNewerVersion(latestVersion, current)) {
                UpdateCheckState.UpdateAvailable(
                    currentVersion = current,
                    latestVersion = latestVersion,
                    releaseName = releaseName,
                    releaseNotes = releaseNotes,
                    releasePageUrl = htmlUrl,
                    apkDownloadUrl = apkUrl,
                    apkSizeBytes = apkSize,
                )
            } else {
                UpdateCheckState.UpToDate(currentVersion = current)
            }
        }.getOrElse { err ->
            UpdateCheckState.Error(err.message ?: "Could not reach GitHub Releases.")
        }
    }

    private fun normalizeVersion(raw: String): String =
        raw.trim().removePrefix("v").removePrefix("V").substringBefore("-").substringBefore("+")

    private fun isNewerVersion(candidate: String, current: String): Boolean {
        val candParts = normalizeVersion(candidate).split(".").map { it.toIntOrNull() ?: 0 }
        val currParts = normalizeVersion(current).split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(candParts.size, currParts.size)
        for (i in 0 until maxLen) {
            val c = candParts.getOrElse(i) { 0 }
            val cur = currParts.getOrElse(i) { 0 }
            if (c != cur) return c > cur
        }
        return false
    }
}

@Composable
fun UpdateCheckDialog(
    state: UpdateCheckState,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (state is UpdateCheckState.Idle) return
    val context = LocalContext.current

    val openUrl: (String) -> Unit = { url ->
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        icon = {
            when (state) {
                UpdateCheckState.Checking -> CircularProgressIndicator(
                    modifier = Modifier.size(28.dp),
                    strokeWidth = 2.5.dp,
                )
                is UpdateCheckState.UpToDate -> Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                is UpdateCheckState.UpdateAvailable -> Icon(
                    imageVector = Icons.Rounded.NewReleases,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                is UpdateCheckState.Error -> Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                )
                UpdateCheckState.Idle -> Unit
            }
        },
        title = {
            Text(
                text = when (state) {
                    UpdateCheckState.Checking -> "Checking for updates"
                    is UpdateCheckState.UpToDate -> "You're up to date"
                    is UpdateCheckState.UpdateAvailable -> "Update available"
                    is UpdateCheckState.Error -> "Update check failed"
                    UpdateCheckState.Idle -> ""
                },
            )
        },
        text = {
            when (state) {
                UpdateCheckState.Checking -> Text(
                    "Checking GitHub Releases (alfredafard/apom)…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is UpdateCheckState.UpToDate -> Text(
                    "APOM v${state.currentVersion} is the latest published version on GitHub.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                is UpdateCheckState.UpdateAvailable -> {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = "v${state.currentVersion}  →  v${state.latestVersion}",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                )
                                if (state.apkSizeBytes != null && state.apkSizeBytes > 0L) {
                                    Text(
                                        text = String.format("%.1f MB", state.apkSizeBytes / (1024f * 1024f)),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
                                    )
                                }
                            }
                        }
                        if (state.releaseNotes.isNotBlank()) {
                            Text(
                                text = "What's new",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                text = state.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .heightIn(max = 180.dp)
                                    .verticalScroll(rememberScrollState()),
                            )
                        }
                    }
                }
                is UpdateCheckState.Error -> Text(
                    state.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                UpdateCheckState.Idle -> Unit
            }
        },
        confirmButton = {
            when (state) {
                is UpdateCheckState.UpdateAvailable -> {
                    val downloadTarget = state.apkDownloadUrl ?: state.releasePageUrl
                    Button(
                        shape = CircleShape,
                        onClick = {
                            openUrl(downloadTarget)
                            onDismiss()
                        },
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(if (state.apkDownloadUrl != null) "Download APK" else "Open Release")
                    }
                }
                is UpdateCheckState.Error -> Button(shape = CircleShape, onClick = onRetry) {
                    Text("Retry")
                }
                UpdateCheckState.Checking -> TextButton(onClick = onDismiss) { Text("Cancel") }
                else -> Button(shape = CircleShape, onClick = onDismiss) { Text("OK") }
            }
        },
        dismissButton = {
            when (state) {
                is UpdateCheckState.UpdateAvailable -> {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (state.apkDownloadUrl != null) {
                            OutlinedButton(
                                shape = CircleShape,
                                onClick = { openUrl(state.releasePageUrl) },
                            ) {
                                Text("Notes")
                            }
                        }
                        TextButton(onClick = onDismiss) { Text("Later") }
                    }
                }
                is UpdateCheckState.Error -> TextButton(onClick = onDismiss) { Text("Close") }
                else -> Unit
            }
        },
    )
}
