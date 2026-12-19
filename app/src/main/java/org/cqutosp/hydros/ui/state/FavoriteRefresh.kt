package org.cqutosp.hydros.ui.state

import org.cqutosp.hydros.data.HydrosDependencies
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal class FavoriteRefresh(
    private val graph: HydrosDependencies,
    private val mutable: MutableStateFlow<HydrosUiState>,
    private val viewModelScope: CoroutineScope,
) {
    private var favoriteRefreshAt = 0L
    private var favoriteRefreshJob: Job? = null

    /**
     * 回到首页时刷新收藏设备状态：先用蓝牙广播确认是否还在附近，再按 60 秒节流查询云端。
     * 离开蓝牙范围立即置为离线；重新出现时马上核实一次在线状态。
     */
    fun refresh() {
        val current = mutable.value
        if (!current.signedIn || current.demoMode || current.reauthentication != null || current.session != null) return
        val auth = graph.auth.credentials.value ?: return
        val now = System.currentTimeMillis()
        val cloudDue = now - favoriteRefreshAt >= 60_000
        val targets = current.favoriteDeviceIds.mapNotNull { id -> current.devices.find { it.id == id } }
            .filter { it.status != DeviceStatus.BUSY && it.id !in current.connectedDeviceIds }
        if (targets.isEmpty()) return
        if (favoriteRefreshJob?.isActive == true) return
        if (cloudDue) favoriteRefreshAt = now
        favoriteRefreshJob = viewModelScope.launch {
            val presence = try { graph.devices.presence(targets) }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
            if (graph.auth.credentials.value != auth || mutable.value.session != null || mutable.value.demoMode) return@launch
            if (presence != null) {
                mutable.update { latest ->
                    latest.copy(devices = latest.devices.map { device ->
                        if (presence[device.id] == false && device.status != DeviceStatus.OFFLINE &&
                            device.id != latest.connectingId && device.id !in latest.connectedDeviceIds &&
                            device.id in latest.favoriteDeviceIds) {
                            device.copy(status = DeviceStatus.OFFLINE)
                        } else device
                    })
                }
            }
            val returningIds = targets
                .filter { presence?.get(it.id) == true && it.status == DeviceStatus.OFFLINE }
                .map { it.id }
                .toSet()
            if (!cloudDue && returningIds.isEmpty()) return@launch
            val permits = Semaphore(3)
            targets.filter { cloudDue || it.id in returningIds }.forEach { device ->
                launch {
                    permits.withPermit {
                        if (graph.auth.credentials.value != auth || mutable.value.session != null || mutable.value.demoMode) return@withPermit
                        val fresh = try { graph.devices.check(auth, device) }
                            catch (e: CancellationException) { throw e }
                            catch (_: Exception) { return@withPermit }
                        if (graph.auth.credentials.value != auth) return@withPermit
                        val next = if (presence?.get(fresh.id) == false) fresh.copy(status = DeviceStatus.OFFLINE) else fresh
                        mutable.update { latest ->
                            if (latest.demoMode || latest.session != null || next.id in latest.connectedDeviceIds ||
                                latest.connectingId == next.id || next.id !in latest.favoriteDeviceIds) latest
                            else latest.copy(devices = latest.devices.map { if (it.id == next.id) next else it })
                        }
                    }
                }
            }
        }
    }
}
