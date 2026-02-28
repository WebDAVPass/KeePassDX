package webdav

import android.content.Context
import android.net.Uri
import android.preference.PreferenceManager
import android.util.Log
import core.CloudStorage
import core.CloudFile
import core.StorageType
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.FileNotFoundException
import java.io.InputStream
import java.io.OutputStream
import java.io.StringReader
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class WebDAVStorage(private val context: Context) : CloudStorage {

    private var baseUrl: String = ""
    private var username: String = ""
    private var password: String = ""
    private val configManager = WebDAVConfigManager(context)
    private val baseClient = OkHttpClient.Builder()
        .connectTimeout(25, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(25, TimeUnit.SECONDS)
        .build()

    override suspend fun initialize(context: Context) {
        // 从 SharedPreferences 加载 WebDAV 配置
        val config = configManager.loadConfig()
        if (config.url.isNotEmpty()) {
            baseUrl = config.url
            username = config.username
            password = config.password
        } else if (baseUrl.isEmpty()) {
            // 如果还没有设置配置，使用默认值
            baseUrl = "http://example.com/webdav"
            username = "user"
            password = "pass"
        }
    }

    /**
     * 保存配置到 SharedPreferences
     */
    fun saveConfig() {
        configManager.saveConfig(baseUrl, username, password)
    }

    override suspend fun openFileForRead(uri: Uri): InputStream {
        val url = buildUrl(uri)
        val request = Request.Builder()
            .url(URL(url))
            .method("GET", null)
            .build()

        val response = getClient().newCall(request).execute()
        checkStatus(response)
        return response.body?.byteStream() ?: throw Exception("Empty response body")
    }

    override suspend fun openFileForWrite(uri: Uri): OutputStream {
        val url = buildUrl(uri)
        // 使用 ByteArrayOutputStream 作为缓冲区
        return object : ByteArrayOutputStream() {
            override fun close() {
                super.close()
                // 当流关闭时，将数据上传到 WebDAV 服务器
                val data = toByteArray()
                uploadFile(url, data, true)
            }
        }
    }

    override suspend fun listFiles(uri: Uri): List<CloudFile> {
        val url = buildUrl(uri)
        Log.e("webdav", "构建的URL: $url")
        val requestBody = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<d:propfind xmlns:d=\"DAV:\">\n" +
                " <d:prop><d:displayname/><d:getlastmodified/><d:getcontentlength/></d:prop>\n" +
                "</d:propfind>\n"

        val request = Request.Builder()
            .url(URL(url))
            .method("PROPFIND", requestBody.toRequestBody("application/xml".toMediaType()))
            .addHeader("Depth", "1")
            .build()

        val response = getClient().newCall(request).execute()
        checkStatus(response)

        val xml = response.body?.string() ?: throw Exception("Empty response body")
        Log.e("webdav", "服务器响应XML: $xml")
        val parser = PropfindXmlParser()
        val responses = parser.parse(StringReader(xml))
        Log.e("webdav", "解析得到的响应数量: ${responses.size}")

        val result = mutableListOf<CloudFile>()
        for (r in responses) {
            val okprop = r.getOkProp()
            if (okprop != null) {
                val e = CloudFile(
                    name = okprop.DisplayName ?: getDisplayNameFromHref(r.href),
                    path = r.href,
                    isDirectory = r.href.endsWith("/") || okprop.IsCollection,
                    size = okprop.ContentLength?.toLongOrNull() ?: 0,
                    lastModified = okprop.LastModified?.let { WebDavUtil.parseDate(it)?.time } ?: 0
                )
                result.add(e)
                Log.e("webdav", "添加文件: ${e.name}, 路径: ${e.path}, 是目录: ${e.isDirectory}")
            } else {
                Log.e("webdav", "跳过响应，因为okprop为null")
            }
        }
        return result
    }

    override suspend fun createDirectory(uri: Uri, directoryName: String) {
        val url = buildUrl(uri) + "/$directoryName"
        val request = Request.Builder()
            .url(URL(url))
            .method("MKCOL", null)
            .build()

        val response = getClient().newCall(request).execute()
        checkStatus(response)
    }

    override suspend fun deleteFile(uri: Uri) {
        val url = buildUrl(uri)
        val request = Request.Builder()
            .url(URL(url))
            .delete()
            .build()

        val response = getClient().newCall(request).execute()
        checkStatus(response)
    }

    override suspend fun getFileInfo(uri: Uri): CloudFile? {
        val url = buildUrl(uri)
        val requestBody = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<d:propfind xmlns:d=\"DAV:\">\n" +
                " <d:prop><d:displayname/><d:getlastmodified/><d:getcontentlength/></d:prop>\n" +
                "</d:propfind>\n"

        val request = Request.Builder()
            .url(URL(url))
            .method("PROPFIND", requestBody.toRequestBody("application/xml".toMediaType()))
            .addHeader("Depth", "0")
            .build()

        val response = getClient().newCall(request).execute()
        checkStatus(response)

        val xml = response.body?.string() ?: throw Exception("Empty response body")
        val parser = PropfindXmlParser()
        val responses = parser.parse(StringReader(xml))

        return responses.firstOrNull()?.let { r ->
            val okprop = r.getOkProp()
            okprop?.let {
                CloudFile(
                    name = it.DisplayName ?: getDisplayNameFromHref(r.href),
                    path = r.href,
                    isDirectory = r.href.endsWith("/") || it.IsCollection,
                    size = it.ContentLength?.toLongOrNull() ?: 0,
                    lastModified = it.LastModified?.let { date -> WebDavUtil.parseDate(date)?.time } ?: 0
                )
            }
        }
    }

    override suspend fun exists(uri: Uri): Boolean {
        val url = buildUrl(uri)
        val requestBody = "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<d:propfind xmlns:d=\"DAV:\">\n" +
                "    <d:prop>\n" +
                "        <d:resourcetype/>\n" +
                "    </d:prop>\n" +
                "</d:propfind>\n"

        val request = Request.Builder()
            .url(URL(url))
            .method("PROPFIND", requestBody.toRequestBody("application/xml".toMediaType()))
            .addHeader("Depth", "0")
            .build()

        return try {
            val response = getClient().newCall(request).execute()
            response.isSuccessful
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
        // 对于webdav:// URI，我们需要从URI中提取文件路径，然后与baseUrl拼接
        // 例如：webdav:///dav/KeePass/2.kdbx -> /dav/KeePass/2.kdbx
        val path = uri.path ?: ""
        // 构建完整的WebDAV URL
        val baseUrlWithoutTrailingSlash = baseUrl.trimEnd('/')
        val pathWithoutLeadingSlash = path.trimStart('/')
        return if (pathWithoutLeadingSlash.isEmpty()) {
            baseUrlWithoutTrailingSlash
        } else {
            "$baseUrlWithoutTrailingSlash/$pathWithoutLeadingSlash"
        }
    }

    /**
     * 设置 WebDAV 配置
     */
    fun setConfig(url: String, user: String, pass: String) {
        baseUrl = url
        username = user
        password = pass
    }

    /**
     * 获取 OkHttpClient 实例
     */
    private fun getClient(): OkHttpClient {
        if (baseUrl.startsWith("http://") && !PreferenceManager.getDefaultSharedPreferences(context).getBoolean("permit_cleartext_traffic", false)) {
            throw Exception("Cleartext HTTP is disabled by user preference. Go to app settings/File handling if you really want to use HTTP.")
        }

        val credentials = Credentials.basic(username, password)

        val authenticator = Authenticator {
                route, response ->
            if (response.request.header("Authorization") != null) {
                null // 已经尝试过认证，失败了
            } else {
                response.request.newBuilder()
                    .header("Authorization", credentials)
                    .build()
            }
        }

        return baseClient.newBuilder()
            .authenticator(authenticator)
            .build()
    }

    /**
     * 检查响应状态
     */
    private fun checkStatus(response: Response) {
        if (!response.isSuccessful) {
            if (response.code == 404) {
                throw FileNotFoundException()
            }
            throw Exception("Received unexpected response: ${response.code} ${response.message}")
        }
    }

    /**
     * 上传文件
     */
    private fun uploadFile(url: String, data: ByteArray, writeTransactional: Boolean) {
        if (writeTransactional) {
            val randomSuffix = ".tmp." + generateRandomHexString(8)
            uploadFile(url + randomSuffix, data, false)
            renameOrMoveWebDavResource(url + randomSuffix, url, true)
            return
        }

        val requestBody = object : RequestBody() {
            override fun contentType() = "application/binary".toMediaType()

            override fun writeTo(sink: BufferedSink) {
                val inputStream = ByteArrayInputStream(data)
                val buffer = ByteArray(8192)
                var read: Int
                while (inputStream.read(buffer).also { read = it } != -1) {
                    sink.write(buffer, 0, read)
                    sink.flush()
                }
                inputStream.close()
            }

            override fun contentLength() = data.size.toLong()
        }

        val request = Request.Builder()
            .url(URL(url))
            .put(requestBody)
            .build()

        val response = getClient().newCall(request).execute()
        checkStatus(response)
    }

    /**
     * 重命名或移动 WebDAV 资源
     */
    private fun renameOrMoveWebDavResource(sourcePath: String, destinationPath: String, overwrite: Boolean) {
        val requestBuilder = Request.Builder()
            .url(URL(sourcePath))
            .method("MOVE", null)
            .header("Destination", destinationPath)

        if (overwrite) {
            requestBuilder.header("Overwrite", "T")
        } else {
            requestBuilder.header("Overwrite", "F")
        }

        val request = requestBuilder.build()
        val response = getClient().newCall(request).execute()

        if (!response.isSuccessful) {
            val statusCode = response.code
            val errorMessage = "Rename/Move failed for $sourcePath to $destinationPath: $statusCode ${response.message}"

            if (overwrite && statusCode == 409) {
                try {
                    response.close()
                    // 尝试删除目标文件
                    val deleteRequest = Request.Builder()
                        .url(URL(destinationPath))
                        .delete()
                        .build()
                    val deleteResponse = getClient().newCall(deleteRequest).execute()
                    deleteResponse.close()

                    // 重试 MOVE 操作
                    val retryResponse = getClient().newCall(request).execute()
                    if (retryResponse.isSuccessful) {
                        retryResponse.close()
                        return
                    } else {
                        throw Exception("Rename/Move failed even after retry: ${retryResponse.code} ${retryResponse.message}")
                    }
                } catch (e: Exception) {
                    throw Exception("Rename/Move failed and retry attempt also failed: $errorMessage (Retry error: ${e.message})")
                }
            }

            throw Exception(errorMessage)
        }
    }

    /**
     * 生成随机十六进制字符串
     */
    private fun generateRandomHexString(length: Int): String {
        val chars = "0123456789abcdef"
        val sb = StringBuilder(length)
        for (i in 0 until length) {
            sb.append(chars.random())
        }
        return sb.toString()
    }

    /**
     * 从 href 获取显示名称
     */
    private fun getDisplayNameFromHref(href: String): String {
        val path = if (href.endsWith("/")) href.substring(0, href.length - 1) else href
        val lastSlashIndex = path.lastIndexOf("/")
        return if (lastSlashIndex >= 0) {
            path.substring(lastSlashIndex + 1)
        } else {
            path
        }
    }
}
