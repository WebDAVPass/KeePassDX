package webdav

import android.content.Context
import android.net.Uri
import com.thegrizzlylabs.sardineandroid.Sardine
import com.thegrizzlylabs.sardineandroid.impl.OkHttpSardine
import core.CloudStorage
import core.CloudFile
import core.StorageType
import java.io.InputStream
import java.io.OutputStream

class WebDAVStorage(private val context: Context) : CloudStorage {

    private lateinit var sardine: Sardine
    private var baseUrl: String = ""
    private var username: String = ""
    private var password: String = ""

    override suspend fun initialize(context: Context) {
        // 这里可以从 SharedPreferences 加载 WebDAV 配置
        // 如果还没有设置配置，使用默认值
        if (baseUrl.isEmpty()) {
            baseUrl = "http://example.com/webdav"
            username = "user"
            password = "pass"
        }
        
        sardine = OkHttpSardine()
        sardine.setCredentials(username, password)
    }

    override suspend fun openFileForRead(uri: Uri): InputStream {
        val url = buildUrl(uri)
        return sardine.get(url)
    }

    override suspend fun openFileForWrite(uri: Uri): OutputStream {
        val url = buildUrl(uri)
        // Sardine 库的 put 方法不直接返回 OutputStream，需要使用其他方式
        // 暂时返回一个空的 OutputStream，后续需要实现正确的写入逻辑
        return java.io.ByteArrayOutputStream()
    }

    override suspend fun listFiles(uri: Uri): List<CloudFile> {
        val url = buildUrl(uri)
        val resources = sardine.list(url)
        return resources.map { resource ->
            CloudFile(
                name = resource.name,
                path = resource.path,
                isDirectory = resource.isDirectory,
                size = resource.contentLength,
                lastModified = resource.modified.time
            )
        }
    }

    override suspend fun createDirectory(uri: Uri, directoryName: String) {
        val url = buildUrl(uri) + "/$directoryName"
        sardine.createDirectory(url)
    }

    override suspend fun deleteFile(uri: Uri) {
        val url = buildUrl(uri)
        sardine.delete(url)
    }

    override suspend fun getFileInfo(uri: Uri): CloudFile? {
        val url = buildUrl(uri)
        val resource = sardine.list(url).firstOrNull()
        return resource?.let {
            CloudFile(
                    name = it.name,
                    path = it.path,
                    isDirectory = it.isDirectory,
                    size = it.contentLength,
                    lastModified = it.modified.time
                )
        }
    }

    override suspend fun exists(uri: Uri): Boolean {
        val url = buildUrl(uri)
        return try {
            sardine.exists(url)
        } catch (e: Exception) {
            false
        }
    }

    override fun getName(): String {
        return "WebDAV"
    }

    override fun getType(): StorageType {
        return StorageType.WEBDAV
    }

    /**
     * 构建 WebDAV URL
     */
    private fun buildUrl(uri: Uri): String {
        val path = uri.path ?: ""
        return if (baseUrl.endsWith("/") && path.startsWith("/")) {
            baseUrl + path.substring(1)
        } else if (!baseUrl.endsWith("/") && !path.startsWith("/")) {
            baseUrl + "/" + path
        } else {
            baseUrl + path
        }
    }

    /**
     * 设置 WebDAV 配置
     */
    fun setConfig(url: String, user: String, pass: String) {
        baseUrl = url
        username = user
        password = pass
        
        sardine = OkHttpSardine()
        sardine.setCredentials(username, password)
    }
}
