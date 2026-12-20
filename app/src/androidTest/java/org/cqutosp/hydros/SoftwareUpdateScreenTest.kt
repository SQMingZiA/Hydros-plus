package org.cqutosp.hydros

import android.graphics.Bitmap
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.cqutosp.hydros.data.update.*
import org.cqutosp.hydros.ui.components.*
import org.cqutosp.hydros.ui.screens.*
import org.cqutosp.hydros.ui.state.*
import org.cqutosp.hydros.ui.theme.HydrosTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.time.Instant

class SoftwareUpdateScreenTest {
    @get:Rule val ui = createComposeRule()
    private val release = AppRelease("0.2.0", "v0.2.0", "## 新增\n- 完整的软件更新体验\n- 支持应用内查看更新历史", publishedAt = "2026-10-15T00:00:00Z",
        assets = listOf(ReleaseAsset("Hydros-universal.apk", "https://github.com/SQMingZiA/Hydros-plus/releases/download/v0.2.0/Hydros-universal.apk", 100, null)))

    private fun screenshot(name: String) {
        val dir = File(InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null), "update-screenshots").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { ui.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun newestAndFailureCardsProvideRecoveryAndMoreInformation() {
        var state by mutableStateOf(AppUpdateUiState(checked = true, lastChecked = Instant.parse("2026-10-15T01:02:03Z")))
        var checks = 0; var history = 0
        ui.setContent { HydrosTheme { HydrosSnackbarProvider { HydrosPage("软件更新", onBack = {}) {
            SoftwareUpdateScreen(state, onHistory = { history++ }, onCheck = { checks++ })
        } } } }
        ui.onNodeWithText("当前已是最新版本").assertIsDisplayed()
        screenshot("latest-light")
        ui.onNodeWithText("重新检查").performClick(); assertEquals(1, checks)
        ui.onNodeWithText("更新历史").performScrollTo().performClick(); assertEquals(1, history)
        ui.runOnIdle { state = AppUpdateUiState(error = "检查失败，请检查网络后重试") }
        ui.onNodeWithText("重试").performScrollTo().performClick(); assertEquals(2, checks)
        screenshot("error-light")
    }

    @Test fun updateOpensApkLinkAndOffersReleasePage() {
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened += uri }
        }
        ui.setContent {
            CompositionLocalProvider(LocalUriHandler provides handler) {
                HydrosTheme {
                    HydrosPage("软件更新") {
                        SoftwareUpdateScreen(AppUpdateUiState(checked = true, hasUpdate = true, release = release),
                            onCheck = {})
                    }
                }
            }
        }
        ui.onNodeWithText("浏览器下载更新").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(listOf(release.assets.single().url), opened) }
        ui.onNodeWithText("查看发布页").performScrollTo().performClick()
        ui.runOnIdle { assertEquals(release.url, opened.last()) }
        ui.onNodeWithText("去允许安装").assertDoesNotExist()
    }

    @Test fun historyShowsVersionAndDetailUsesMarkdown() {
        var selected by mutableStateOf<AppRelease?>(null)
        ui.setContent { HydrosTheme { HydrosSnackbarProvider { HydrosPage("更新历史", onBack = {}) {
            selected?.let { ReleaseDetailScreen(it) } ?: ReleaseHistoryScreen(ReleaseHistoryUiState(loaded = true, releases = listOf(release), hasMore = false), { selected = it }, {})
        } } } }
        ui.onNodeWithText("v0.2.0").performClick()
        ui.onNodeWithText("版本标签").assertIsDisplayed()
        ui.onNodeWithText("完整的软件更新体验", substring = true).assertExists()
    }
}
