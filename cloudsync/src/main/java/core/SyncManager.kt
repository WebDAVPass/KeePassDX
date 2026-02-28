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
     * 处理 WebDAV URI 的同步
     */
    suspend fun syncWebDAVFile(storage: CloudStorage, webDavUri: Uri, localUri: Uri): SyncResult {
        try {
            // 检查同步状态
            val syncStatus = checkSyncStatus(storage, localUri, webDavUri)
            
            when (syncStatus) {
                is SyncStatus.LocalNewer -> {
                    // 本地文件较新，同步到云端
                    return syncToCloud(storage, localUri, webDavUri)
                }
                is SyncStatus.CloudNewer -> {
                    // 云端文件较新，同步到本地
                    return syncFromCloud(storage, webDavUri, localUri)
                }
                is SyncStatus.Synced -> {
                    // 文件已经同步，不需要操作
                    return SyncResult.Success
                }
                is SyncStatus.LocalMissing -> {
                    // 本地文件缺失，从云端同步
                    return syncFromCloud(storage, webDavUri, localUri)
                }
                is SyncStatus.CloudMissing -> {
                    // 云端文件缺失，同步到云端
                    return syncToCloud(storage, localUri, webDavUri)
                }
                is SyncStatus.Error -> {
                    return SyncResult.Failure(syncStatus.error)
                }
            }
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
     * 下载 WebDAV 数据库到本地缓存
     */
    suspend fun downloadWebDAVDatabase(storage: CloudStorage, webDavUri: Uri): File? {
        try {
            val cacheFile = getCacheFile(webDavUri)
            
            // 读取云端文件
            val cloudInputStream = storage.openFileForRead(webDavUri)
            
            // 写入缓存
            val outputStream = FileOutputStream(cacheFile)
            cloudInputStream.use { input ->
                outputStream.use { output ->
                    input.copyTo(output)
                }
            }
            
            return cacheFile
        } catch (e: Exception) {
            return null
        }
    }

    /**
     * 上传本地缓存到 WebDAV
     */
    suspend fun uploadWebDAVDatabase(storage: CloudStorage, webDavUri: Uri): SyncResult {
        try {
            val cacheFile = getCacheFile(webDavUri)
            if (!cacheFile.exists()) {
                return SyncResult.Failure(IOException("缓存文件不存在"))
            }
            
            // 读取缓存文件
            val inputStream = FileInputStream(cacheFile)
            
            // 写入云端
            val cloudOutputStream = storage.openFileForWrite(webDavUri)
            inputStream.use { input ->
                cloudOutputStream.use { output ->
                    input.copyTo(output)
                }
            }
            
            return SyncResult.Success
        } catch (e: Exception) {
            return SyncResult.Failure(e)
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
            // 检查是否是 WebDAV URI
            if (uri.scheme == "webdav") {
                // 对于 WebDAV URI，从缓存中获取信息
                val cacheFile = getCacheFile(uri)
                if (!cacheFile.exists()) return null
                return LocalFileInfo(
                    size = cacheFile.length(),
                    lastModified = cacheFile.lastModified()
                )
            }
            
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
