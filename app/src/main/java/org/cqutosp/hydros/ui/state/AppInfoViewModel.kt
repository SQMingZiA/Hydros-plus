package org.cqutosp.hydros.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.cqutosp.hydros.BuildConfig
import org.cqutosp.hydros.data.feedback.FailureOperation
import org.cqutosp.hydros.data.feedback.failureFeedback
import org.cqutosp.hydros.data.update.AppRelease
import org.cqutosp.hydros.data.update.AppUpdateSource
import org.cqutosp.hydros.data.update.GitHubAppUpdates
import org.cqutosp.hydros.data.update.UpdateCheckSetting
import org.cqutosp.hydros.data.update.isNewerRelease
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant


data class AppUpdateUiState(
    val checking: Boolean = false,
    val checked: Boolean = false,
    val release: AppRelease? = null,
    val error: String? = null,
    val hasUpdate: Boolean = false,
    val lastChecked: Instant? = null,
)

data class ReleaseHistoryUiState(
    val loading: Boolean = false, val loaded: Boolean = false,
    val releases: List<AppRelease> = emptyList(), val error: String? = null,
    val nextPage: Int = 1, val hasMore: Boolean = true,
)

class AppInfoViewModel(
    private val source: AppUpdateSource = GitHubAppUpdates(),
    private val autoCheckEnabled: () -> Boolean = UpdateCheckSetting::enabled,
) : ViewModel() {
    private val mutable = MutableStateFlow(AppUpdateUiState())
    val updates = mutable.asStateFlow()
    private val historyMutable = MutableStateFlow(ReleaseHistoryUiState())
    val history = historyMutable.asStateFlow()
    private val detailMutable = MutableStateFlow(ReleaseHistoryUiState())
    val detail = detailMutable.asStateFlow()
    private var detailJob: Job? = null
    private var historyJob: Job? = null
    private var checkJob: Job? = null
    private var checkingManually = false

    fun loadRelease(tag: String) {
        detailJob?.cancel()
        detailMutable.value = ReleaseHistoryUiState(loading = true)
        detailJob = viewModelScope.launch {
            try {
                val release = source.release(tag)
                detailMutable.value = ReleaseHistoryUiState(loaded = true, releases = listOfNotNull(release),
                    error = if (release == null) "未获取到此版本的发布信息" else null, hasMore = false)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { detailMutable.value = ReleaseHistoryUiState(error = failureFeedback(error, FailureOperation.UPDATE).text, hasMore = false) }
        }
    }

    init {
        checkForUpdates()
    }

    fun checkForUpdates(manual: Boolean = false) {
        // 开发者页可以把自动检测关掉：网关不可达时不必每次启动都提示失败。
        if (!manual && !autoCheckEnabled()) return
        if (mutable.value.checking) {
            if (!manual || checkingManually) return
            checkJob?.cancel()
        }
        checkingManually = manual
        mutable.value = mutable.value.copy(checking = true, error = null)
        checkJob = viewModelScope.launch {
            try {
                val release = if (manual) source.latestFresh() else source.latest()
                ensureActive()
                val hasUpdate = release?.let { isNewerRelease(it.version, BuildConfig.VERSION_NAME) } == true
                mutable.value = mutable.value.copy(checking = false, checked = true, release = release,
                    lastChecked = Instant.now(), error = null, hasUpdate = hasUpdate)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) {
                mutable.value = mutable.value.copy(checking = false, error = failureFeedback(error, FailureOperation.UPDATE).text)
            }
        }
    }

    /** 更新源切换后：清掉旧源结果，立即用新源重查最新版本与历史列表。 */
    fun onSourceChanged() {
        checkJob?.cancel()
        historyJob?.cancel()
        detailJob?.cancel()
        mutable.value = mutable.value.copy(checking = false, checked = false, release = null, error = null, hasUpdate = false)
        historyMutable.value = ReleaseHistoryUiState()
        detailMutable.value = ReleaseHistoryUiState()
        checkForUpdates(manual = true)
        loadHistory(refresh = true)
    }

    fun onAutoCheckChanged(enabled: Boolean) {
        if (enabled) {
            checkForUpdates()
        } else if (!mutable.value.checking || !checkingManually) {
            checkJob?.cancel()
            mutable.value = mutable.value.copy(checking = false, error = null)
        }
    }

    fun loadHistory(refresh: Boolean = false) {
        val state = historyMutable.value
        if (state.loading || (!refresh && !state.hasMore)) return
        val page = if (refresh) 1 else state.nextPage
        historyMutable.value = state.copy(loading = true, error = null)
        historyJob = viewModelScope.launch {
            try {
                val releases = source.history(page)
                ensureActive()
                historyMutable.value = ReleaseHistoryUiState(loaded = true,
                    releases = ((if (refresh) emptyList() else state.releases) + releases.releases).distinctBy { it.tag },
                    nextPage = page + 1, hasMore = releases.hasMore)
            } catch (error: CancellationException) { throw error }
            catch (error: Exception) { historyMutable.value = state.copy(error = failureFeedback(error, FailureOperation.UPDATE).text) }
        }
    }
}
