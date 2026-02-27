package core

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException

class SyncManager(private val context: Context) {

    private val cacheDir = File(context.cacheDir, "cloudsync")

    init {
        if (!cacheDir.exists()) {
            cacheDir.mkdirs()
        }
    }

    /**
     * 同步文件到云端
     */
    suspend fun syncToCloud(storage: CloudStorage, localUri: Uri, cloudUri: Uri): SyncResult {
        try {
            // 读取本地文件
            val localInputStream = context.contentResolver.openInputStream(localUri)
                ?: return SyncResult.Failure(IOException("无法打开本地文件"))

            // 写入云端
            val cloudOutputStream = storage.openFileForWrite(cloudUri)
            localInputStream.use { input ->
                cloudOutputStream.use { output ->
                    input.copyTo(output)
                }
            }

            // 更新缓存
            updateCache(cloudUri, localUri)

            return SyncResult.Success
        } catch (e: Exception) {
            return SyncResult.Failure(e)
        }
    }

    /**
     * 从云端同步文件到本地
     */
    suspend fun syncFromCloud(storage: CloudStorage, cloudUri: Uri, localUri: Uri): SyncResult {
        try {
            // 读取云端文件
            val cloudInputStream = storage.openFileForRead(cloudUri)
            
            // 写入本地
            val localOutputStream = context.contentResolver.openOutputStream(localUri)
                ?: return SyncResult.Failure(IOException("无法打开本地文件"))

            cloudInputStream.use { input ->
                localOutputStream.use { output ->
                    input.copyTo(output)
                }
            }

            // 更新缓存
            updateCache(cloudUri, localUri)

            return SyncResult.Success
        } catch (e: Exception) {
            return SyncResult.Failure(e)
        }
    }

    /**
     * 检查同步状态
     */
    suspend fun checkSyncStatus(storage: CloudStorage, localUri: Uri, cloudUri: Uri): SyncStatus {
        try {
            val localFileInfo = getLocalFileInfo(localUri)
            val cloudFileInfo = storage.getFileInfo(cloudUri)

            if (localFileInfo == null) {
                return SyncStatus.LocalMissing
            }

            if (cloudFileInfo == null) {
                return SyncStatus.CloudMissing
            }

            return when {
                localFileInfo.lastModified > cloudFileInfo.lastModified -> SyncStatus.LocalNewer
                localFileInfo.lastModified < cloudFileInfo.lastModified -> SyncStatus.CloudNewer
                else -> SyncStatus.Synced
            }
        } catch (e: Exception) {
            return SyncStatus.Error(e)
        }
    }

    /**
     * 更新缓存
     */
    private fun updateCache(cloudUri: Uri, localUri: Uri) {
        val cacheFile = getCacheFile(cloudUri)
        try {
            val inputStream = context.contentResolver.openInputStream(localUri)
            val outputStream = FileOutputStream(cacheFile)
            inputStream?.use { input ->
                outputStream.use { output ->
                    input.copyTo(output)
                }
            }
        } catch (e: Exception) {
            // 缓存更新失败，不影响主操作
        }
    }

    /**
     * 从缓存读取文件
     */
    fun getFromCache(cloudUri: Uri): File? {
        val cacheFile = getCacheFile(cloudUri)
        return if (cacheFile.exists()) cacheFile else null
    }

    /**
     * 获取缓存文件
     */
    private fun getCacheFile(cloudUri: Uri): File {
        val fileName = cloudUri.toString().hashCode().toString()
        return File(cacheDir, fileName)
    }

    /**
     * 获取本地文件信息
     */
    private fun getLocalFileInfo(uri: Uri): LocalFileInfo? {
        try {
            val file = File(uri.path ?: return null)
            if (!file.exists()) return null
            return LocalFileInfo(
                size = file.length(),
                lastModified = file.lastModified()
            )
        } catch (e: Exception) {
            return null
        }
    }

    data class LocalFileInfo(
        val size: Long,
        val lastModified: Long
    )

    sealed class SyncResult {
        object Success : SyncResult()
        data class Failure(val error: Exception) : SyncResult()
    }

    sealed class SyncStatus {
        object Synced : SyncStatus()
        object LocalNewer : SyncStatus()
        object CloudNewer : SyncStatus()
        object LocalMissing : SyncStatus()
        object CloudMissing : SyncStatus()
        data class Error(val error: Exception) : SyncStatus()
    }
}
