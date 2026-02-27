package core

import android.content.Context
import android.net.Uri
import java.io.InputStream
import java.io.OutputStream

interface CloudStorage {
    /**
     * 初始化存储服务
     */
    suspend fun initialize(context: Context)

    /**
     * 打开文件进行读取
     */
    suspend fun openFileForRead(uri: Uri): InputStream

    /**
     * 打开文件进行写入
     */
    suspend fun openFileForWrite(uri: Uri): OutputStream

    /**
     * 列出目录内容
     */
    suspend fun listFiles(uri: Uri): List<CloudFile>

    /**
     * 创建目录
     */
    suspend fun createDirectory(uri: Uri, directoryName: String)

    /**
     * 删除文件
     */
    suspend fun deleteFile(uri: Uri)

    /**
     * 获取文件信息
     */
    suspend fun getFileInfo(uri: Uri): CloudFile?

    /**
     * 检查文件是否存在
     */
    suspend fun exists(uri: Uri): Boolean

    /**
     * 获取存储服务名称
     */
    fun getName(): String

    /**
     * 获取存储服务类型
     */
    fun getType(): StorageType
}

enum class StorageType {
    WEBDAV,
    DROPBOX,
    ONEDRIVE,
    GOOGLE_DRIVE,
    LOCAL
}

data class CloudFile(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val lastModified: Long
)
