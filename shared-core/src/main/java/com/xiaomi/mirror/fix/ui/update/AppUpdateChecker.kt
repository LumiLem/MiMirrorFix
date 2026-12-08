package com.xiaomi.mirror.fix.ui.update

import android.content.Context
import android.os.Build
import com.xiaomi.mirror.fix.bridge.BridgeProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL

enum class UpdateChannel(
    val key: String,
    val label: String,
    val summary: String
) {
    STABLE(
        key = "stable",
        label = "仅正式版",
        summary = "仅提醒稳定的 v* 正式发布版本"
    ),
    BETA(
        key = "beta",
        label = "正式版 + 测试版",
        summary = "同时检查 dev-latest 测试版更新"
    );

    companion object {
        fun fromKey(raw: String?, defaultBeta: Boolean): UpdateChannel {
            return entries.firstOrNull { it.key == raw }
                ?: if (defaultBeta) BETA else STABLE
        }
    }
}

data class LocalAppVersion(
    val packageName: String,
    val versionName: String,
    val versionCode: Long,
    val baseParts: List<Int>,
    val isBeta: Boolean,
    val betaBuild: Int,
    val betaSha: String
) {
    val isLibXposed: Boolean
        get() = packageName == BridgeProtocol.PKG_LIBXPOSED

    val displayLabel: String
        get() = "v$versionName ($versionCode)"
}

data class AppUpdateInfo(
    val displayVersion: String,
    val tagName: String,
    val isPrerelease: Boolean,
    val publishedDate: String,
    val changelog: String,
    val releasePageUrl: String,
    val directApkUrl: String?,
    val apkFileName: String?
)

sealed interface UpdateCheckResult {
    data class Available(
        val currentVersionLabel: String,
        val update: AppUpdateInfo
    ) : UpdateCheckResult

    data class UpToDate(
        val currentVersionLabel: String,
        val latestCheckedVersion: String?
    ) : UpdateCheckResult

    data class Error(val message: String) : UpdateCheckResult
}

object AppUpdateChecker {

    const val RELEASES_PAGE_URL = "https://github.com/LumiLem/MiMirrorFix/releases"
    private const val RELEASES_API_URL =
        "https://api.github.com/repos/LumiLem/MiMirrorFix/releases?per_page=8"
    private const val TIMEOUT_MS = 8_000
    private val BETA_LABEL_REGEX = Regex("beta-(\\d+)-([0-9a-fA-F]{6,})")
    private val BETA_VER_REGEX = Regex("-beta\\.(\\d+)(?:\\.([0-9a-fA-F]+))?")
    private val BODY_VERSION_REGEX = Regex("\\*\\*版本号\\*\\*:\\s*`([^`]+)`(?:\\s*\\(`(\\d+)`\\))?")

    fun resolveLocalVersion(context: Context): LocalAppVersion {
        val pkg = context.packageName
        return try {
            val info = context.packageManager.getPackageInfo(pkg, 0)
            val vName = info.versionName ?: "2.0"
            val vCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.longVersionCode
            } else {
                @Suppress("DEPRECATION")
                info.versionCode.toLong()
            }
            parseLocalVersion(pkg, vName, vCode)
        } catch (_: Throwable) {
            parseLocalVersion(pkg, "2.0", 0L)
        }
    }

    internal fun parseLocalVersion(pkg: String, versionName: String, versionCode: Long): LocalAppVersion {
        val clean = versionName.trim().removePrefix("v")
        val betaMatch = BETA_VER_REGEX.find(clean)
        val dashBetaMatch = if (betaMatch == null) BETA_LABEL_REGEX.find(clean) else null
        val isBeta = betaMatch != null || dashBetaMatch != null || clean.contains("beta", ignoreCase = true)
        val betaBuild = (betaMatch?.groupValues?.getOrNull(1)
            ?: dashBetaMatch?.groupValues?.getOrNull(1))?.toIntOrNull() ?: 0
        val betaSha = betaMatch?.groupValues?.getOrNull(2).orEmpty()
            .ifEmpty { dashBetaMatch?.groupValues?.getOrNull(2).orEmpty() }
        return LocalAppVersion(
            packageName = pkg,
            versionName = clean,
            versionCode = versionCode,
            baseParts = parseBaseParts(clean),
            isBeta = isBeta,
            betaBuild = betaBuild,
            betaSha = betaSha
        )
    }

    suspend fun checkForUpdate(
        context: Context,
        channel: UpdateChannel
    ): UpdateCheckResult = withContext(Dispatchers.IO) {
        val local = resolveLocalVersion(context)
        try {
            val conn = (URL(RELEASES_API_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = TIMEOUT_MS
                readTimeout = TIMEOUT_MS
                requestMethod = "GET"
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "MiMirrorFix/${local.versionName}")
            }
            try {
                val code = conn.responseCode
                if (code == 403 || code == 429) {
                    return@withContext UpdateCheckResult.Error(
                        "GitHub API 访问频率受限 (HTTP $code)，请稍后再试或直接前往 Releases 页面查看。"
                    )
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    return@withContext UpdateCheckResult.Error(
                        "检查更新失败 (HTTP $code)，请稍后重试或前往 Releases 页面查看。"
                    )
                }
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val releases = JSONArray(body)
                evaluateReleases(local, releases, channel)
            } finally {
                conn.disconnect()
            }
        } catch (_: SocketTimeoutException) {
            UpdateCheckResult.Error("连接 GitHub 超时，请检查当前网络环境或直接前往 Releases 页面。")
        } catch (e: IOException) {
            UpdateCheckResult.Error(
                "网络请求失败: ${e.message ?: "无法连接到 GitHub"}"
            )
        } catch (t: Throwable) {
            UpdateCheckResult.Error("解析版本信息失败: ${t.message ?: "未知错误"}")
        }
    }

    private fun evaluateReleases(
        local: LocalAppVersion,
        releases: JSONArray,
        channel: UpdateChannel
    ): UpdateCheckResult {
        var bestStableCandidate: CandidateRelease? = null
        var bestBetaCandidate: CandidateRelease? = null

        for (i in 0 until releases.length()) {
            val obj = releases.optJSONObject(i) ?: continue
            if (obj.optBoolean("draft", false)) continue

            val candidate = parseCandidate(obj, local.isLibXposed) ?: continue
            if (!candidate.isPrerelease) {
                if (bestStableCandidate == null || isCandidateHigher(candidate, bestStableCandidate)) {
                    bestStableCandidate = candidate
                }
            } else if (channel == UpdateChannel.BETA) {
                if (bestBetaCandidate == null || isCandidateHigher(candidate, bestBetaCandidate)) {
                    bestBetaCandidate = candidate
                }
            }
        }

        val stableNewer = bestStableCandidate?.takeIf { isNewerThanLocal(it, local) }
        val betaNewer = if (channel == UpdateChannel.BETA) {
            bestBetaCandidate?.takeIf { isNewerThanLocal(it, local) }
        } else {
            null
        }

        val chosen = when {
            stableNewer != null && betaNewer != null -> {
                if (isCandidateHigher(stableNewer, betaNewer)) stableNewer else betaNewer
            }
            stableNewer != null -> stableNewer
            betaNewer != null -> betaNewer
            else -> null
        }

        if (chosen != null) {
            return UpdateCheckResult.Available(
                currentVersionLabel = local.displayLabel,
                update = chosen.toAppUpdateInfo()
            )
        }

        val checkedTop = when {
            channel == UpdateChannel.BETA && bestBetaCandidate != null &&
                (bestStableCandidate == null || isCandidateHigher(bestBetaCandidate, bestStableCandidate)) ->
                bestBetaCandidate.displayVersion
            else -> bestStableCandidate?.displayVersion ?: bestBetaCandidate?.displayVersion
        }
        return UpdateCheckResult.UpToDate(
            currentVersionLabel = local.displayLabel,
            latestCheckedVersion = checkedTop
        )
    }

    private data class CandidateRelease(
        val tagName: String,
        val displayVersion: String,
        val baseParts: List<Int>,
        val versionCode: Long,
        val isPrerelease: Boolean,
        val betaBuild: Int,
        val publishedDate: String,
        val changelog: String,
        val htmlUrl: String,
        val directApkUrl: String?,
        val apkFileName: String?
    ) {
        fun toAppUpdateInfo() = AppUpdateInfo(
            displayVersion = displayVersion,
            tagName = tagName,
            isPrerelease = isPrerelease,
            publishedDate = publishedDate,
            changelog = changelog,
            releasePageUrl = htmlUrl,
            directApkUrl = directApkUrl,
            apkFileName = apkFileName
        )
    }

    private fun parseCandidate(obj: JSONObject, isLibXposed: Boolean): CandidateRelease? {
        val tagName = obj.optString("tag_name", "").trim()
        if (tagName.isEmpty()) return null

        val name = obj.optString("name", "").trim()
        val body = obj.optString("body", "").trim()
        val prerelease = obj.optBoolean("prerelease", false) || tagName == "dev-latest"
        val htmlUrl = obj.optString("html_url", RELEASES_PAGE_URL)
        val publishedDate = obj.optString("published_at", "").take(10)
        val assets = obj.optJSONArray("assets")

        val bodyMatch = BODY_VERSION_REGEX.find(body)
        val bodyVersionStr = bodyMatch?.groupValues?.getOrNull(1)?.trim().orEmpty()
        val bodyVersionCode = bodyMatch?.groupValues?.getOrNull(2)?.toLongOrNull() ?: 0L

        val labelInName = BETA_LABEL_REGEX.find(name)?.value
        val labelMatch = BETA_LABEL_REGEX.find(labelInName ?: tagName)
        var betaBuild = labelMatch?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        if (betaBuild == 0 && bodyVersionStr.isNotEmpty()) {
            betaBuild = BETA_VER_REGEX.find(bodyVersionStr)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        }

        val (apkUrl, apkName, fallbackBetaBuild) = pickAssetForArch(
            assets = assets,
            preferredLabel = labelInName ?: if (tagName != "dev-latest") tagName else null,
            isLibXposed = isLibXposed
        )
        if (betaBuild == 0 && fallbackBetaBuild > 0) {
            betaBuild = fallbackBetaBuild
        }

        val versionSource = when {
            bodyVersionStr.isNotEmpty() -> bodyVersionStr
            tagName != "dev-latest" -> tagName.removePrefix("v")
            else -> "2.0"
        }
        val baseParts = parseBaseParts(versionSource)
        val displayVersion = when {
            bodyVersionStr.isNotEmpty() -> "v$bodyVersionStr"
            labelInName != null -> labelInName
            tagName.startsWith("v") -> tagName
            else -> name.ifEmpty { tagName }
        }

        return CandidateRelease(
            tagName = tagName,
            displayVersion = displayVersion,
            baseParts = baseParts,
            versionCode = bodyVersionCode,
            isPrerelease = prerelease,
            betaBuild = betaBuild,
            publishedDate = publishedDate,
            changelog = body.ifEmpty { name },
            htmlUrl = htmlUrl,
            directApkUrl = apkUrl,
            apkFileName = apkName
        )
    }

    private fun pickAssetForArch(
        assets: JSONArray?,
        preferredLabel: String?,
        isLibXposed: Boolean
    ): Triple<String?, String?, Int> {
        if (assets == null || assets.length() == 0) return Triple(null, null, 0)
        val archSuffix = if (isLibXposed) "-libxposed.apk" else "-traditional.apk"

        var exactUrl: String? = null
        var exactName: String? = null
        var bestBuild = -1
        var bestUrl: String? = null
        var bestName: String? = null
        var firstUrl: String? = null
        var firstName: String? = null

        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name", "")
            val url = asset.optString("browser_download_url", "")
            if (!name.endsWith(archSuffix) || url.isEmpty()) continue

            if (firstUrl == null) {
                firstUrl = url
                firstName = name
            }
            if (preferredLabel != null && name == "MiMirrorFix-$preferredLabel$archSuffix") {
                exactUrl = url
                exactName = name
                break
            }
            val b = BETA_LABEL_REGEX.find(name)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            if (b > bestBuild) {
                bestBuild = b
                bestUrl = url
                bestName = name
            }
        }

        return when {
            exactUrl != null -> Triple(exactUrl, exactName, bestBuild.coerceAtLeast(0))
            bestUrl != null -> Triple(bestUrl, bestName, bestBuild.coerceAtLeast(0))
            else -> Triple(firstUrl, firstName, 0)
        }
    }

    private fun isNewerThanLocal(remote: CandidateRelease, local: LocalAppVersion): Boolean {
        val baseCmp = compareParts(remote.baseParts, local.baseParts)
        if (baseCmp > 0) return true
        if (baseCmp < 0) return false

        // 基础版本号相同（如 2.0）：正式版高于同基础版本的测试版（SemVer: 2.0 > 2.0-beta.60）
        if (!remote.isPrerelease && local.isBeta) {
            return true
        }
        // 同为测试版：比较 CI 构建序号
        if (remote.isPrerelease && local.isBeta) {
            return remote.betaBuild > local.betaBuild
        }
        // 同为正式版：比较 versionCode（若 Release 正文中提供了 versionCode）
        if (!remote.isPrerelease && !local.isBeta) {
            return remote.versionCode > local.versionCode && local.versionCode > 0L
        }
        return false
    }

    private fun isCandidateHigher(a: CandidateRelease, b: CandidateRelease): Boolean {
        val baseCmp = compareParts(a.baseParts, b.baseParts)
        if (baseCmp != 0) return baseCmp > 0
        if (!a.isPrerelease && b.isPrerelease) return true
        if (a.isPrerelease && !b.isPrerelease) return false
        if (a.isPrerelease && b.isPrerelease && a.betaBuild != b.betaBuild) {
            return a.betaBuild > b.betaBuild
        }
        return a.versionCode > b.versionCode
    }

    private fun parseBaseParts(version: String): List<Int> {
        val core = version.removePrefix("v").substringBefore('-')
        val nums = core.split('.')
            .take(3)
            .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() ?: 0 }
        return List(3) { idx -> nums.getOrElse(idx) { 0 } }
    }

    private fun compareParts(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until 3) {
            if (a[i] != b[i]) return a[i].compareTo(b[i])
        }
        return 0
    }
}
