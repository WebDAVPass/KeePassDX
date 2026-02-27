package core

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.*
import java.util.concurrent.ConcurrentHashMap

class SyncStatusManager(private val context: Context) {

    private val syncStatusMap = ConcurrentHashMap<Uri, SyncState>()
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    /**
     * 开始同步操作
     */
    fun startSync(storage: CloudStorage, localUri: Uri, cloudUri: Uri, callback: SyncCallback? = null) {
        val syncState = SyncState(
            storage = storage,
            localUri = localUri,
            cloudUri = cloudUri,
            status = SyncStatus.STARTED,
            lastSyncTime = System.currentTimeMillis()
        )
        syncStatusMap[localUri] = syncState

        scope.launch {
            try {
                val syncManager = SyncManager(context)
                val status = syncManager.checkSyncStatus(storage, localUri, cloudUri)

                when (status) {
                    is SyncManager.SyncStatus.LocalNewer -> {
                        val result = syncManager.syncToCloud(storage, localUri, cloudUri)
                        handleSyncResult(localUri, result, callback)
                    }
                    is SyncManager.SyncStatus.CloudNewer -> {
                        val result = syncManager.syncFromCloud(storage, cloudUri, localUri)
                        handleSyncResult(localUri, result, callback)
                    }
                    is SyncManager.SyncStatus.Synced -> {
                        updateSyncStatus(localUri, SyncStatus.SYNCED, callback)
                    }
                    else -> {
                        updateSyncStatus(localUri, SyncStatus.ERROR, callback)
                    }
                }
            } catch (e: Exception) {
                updateSyncStatus(localUri, SyncStatus.ERROR, callback)
            }
        }
    }

    /**
     * 处理同步结果
     */
    private fun handleSyncResult(uri: Uri, result: SyncManager.SyncResult, callback: SyncCallback?) {
        when (result) {
            is SyncManager.SyncResult.Success -> {
                updateSyncStatus(uri, SyncStatus.SYNCED, callback)
            }
            is SyncManager.SyncResult.Failure -> {
                updateSyncStatus(uri, SyncStatus.ERROR, callback)
                // 可以在这里添加重试逻辑
                retrySync(uri, result.error)
            }
        }
    }

    /**
     * 重试同步
     */
    private fun retrySync(uri: Uri, error: Exception) {
        val syncState = syncStatusMap[uri]
        if (syncState != null && syncState.retryCount < MAX_RETRIES) {
            scope.launch(Dispatchers.IO) {
                delay(RETRY_DELAY_MS * (syncState.retryCount + 1))
                startSync(syncState.storage, syncState.localUri, syncState.cloudUri)
                syncState.retryCount++
                syncStatusMap[uri] = syncState
            }
        }
    }

    /**
     * 更新同步状态
     */
    private fun updateSyncStatus(uri: Uri, status: SyncStatus, callback: SyncCallback?) {
        val syncState = syncStatusMap[uri]
        if (syncState != null) {
            val updatedState = syncState.copy(
                status = status,
                lastSyncTime = System.currentTimeMillis()
            )
            syncStatusMap[uri] = updatedState
            callback?.onSyncStatusChanged(updatedState)
        }
    }

    /**
     * 获取同步状态
     */
    fun getSyncStatus(uri: Uri): SyncState? {
        return syncStatusMap[uri]
    }

    /**
     * 取消同步
     */
    fun cancelSync(uri: Uri) {
        syncStatusMap.remove(uri)
    }

    /**
     * 清理同步状态
     */
    fun clearSyncStatus(uri: Uri) {
        syncStatusMap.remove(uri)
    }

    /**
     * 清理所有同步状态
     */
    fun clearAllSyncStatus() {
        syncStatusMap.clear()
    }

    /**
     * 同步状态
     */
    data class SyncState(
        val storage: CloudStorage,
        val localUri: Uri,
        val cloudUri: Uri,
        var status: SyncStatus,
        var lastSyncTime: Long,
        var retryCount: Int = 0
    )

    /**
     * 同步状态枚举
     */
    enum class SyncStatus {
        IDLE,       // 空闲
        STARTED,    // 开始同步
        SYNCING,    // 正在同步
        SYNCED,     // 同步完成
        ERROR       // 同步错误
    }

    /**
     * 同步回调接口
     */
    interface SyncCallback {
        fun onSyncStatusChanged(syncState: SyncState)
    }

    companion object {
        private const val MAX_RETRIES = 3
        private const val RETRY_DELAY_MS = 1000L
    }
}
