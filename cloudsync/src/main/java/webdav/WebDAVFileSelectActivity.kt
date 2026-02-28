package webdav

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import core.CloudFile
import cloudsync.R
import webdav.WebDAVStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class WebDAVFileSelectActivity : AppCompatActivity() {

    private lateinit var urlEditText: EditText
    private lateinit var usernameEditText: EditText
    private lateinit var passwordEditText: EditText
    private lateinit var connectButton: Button
    private lateinit var fileListRecyclerView: RecyclerView
    private lateinit var progressBar: ProgressBar
    private lateinit var fileListAdapter: WebDAVFileListAdapter

    private var webDAVStorage: WebDAVStorage? = null
    private var currentPath = "/"

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_webdav_file_select)

        urlEditText = findViewById(R.id.webdav_url)
        usernameEditText = findViewById(R.id.webdav_username)
        passwordEditText = findViewById(R.id.webdav_password)
        connectButton = findViewById(R.id.webdav_connect)
        fileListRecyclerView = findViewById(R.id.webdav_file_list)
        progressBar = findViewById(R.id.webdav_progress)
        
        // 从 SharedPreferences 加载配置
        val configManager = WebDAVConfigManager(this)
        val config = configManager.loadConfig()
        if (config.url.isNotEmpty()) {
            urlEditText.setText(config.url)
            usernameEditText.setText(config.username)
            passwordEditText.setText(config.password)
            // 如果已有配置，自动连接
            connectToWebDAV(config.url, config.username, config.password)
        }

        fileListAdapter = WebDAVFileListAdapter(this) {
            if (it.isDirectory) {
                // 只使用目录名称作为相对路径，避免路径重复
                currentPath = if (currentPath == "/") {
                    "/${it.name}"
                } else {
                    "$currentPath/${it.name}"
                }
                loadFileList()
            } else {
                // 选择文件
                val resultIntent = Intent()
                resultIntent.putExtra(EXTRA_FILE_PATH, it.path)
                resultIntent.putExtra(EXTRA_FILE_NAME, it.name)
                setResult(RESULT_OK, resultIntent)
                finish()
            }
        }

        fileListRecyclerView.layoutManager = LinearLayoutManager(this)
        fileListRecyclerView.adapter = fileListAdapter

        connectButton.setOnClickListener {
            val url = urlEditText.text.toString().trim()
            val username = usernameEditText.text.toString().trim()
            val password = passwordEditText.text.toString().trim()

            if (url.isEmpty()) {
                Toast.makeText(this, "请输入 WebDAV 服务器 URL", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            connectToWebDAV(url, username, password)
        }
    }

    private fun connectToWebDAV(url: String, username: String, password: String) {
        progressBar.visibility = View.VISIBLE
        connectButton.isEnabled = false

        CoroutineScope(Dispatchers.IO).launch {
            try {
                webDAVStorage = WebDAVStorage(this@WebDAVFileSelectActivity)
                webDAVStorage?.setConfig(url, username, password)
                webDAVStorage?.initialize(this@WebDAVFileSelectActivity)
                // 保存配置到 SharedPreferences
                webDAVStorage?.saveConfig()

                withContext(Dispatchers.Main) {
                    loadFileList()
                }
            } catch (e: Exception) {
                Log.e("webdav", "连接失败: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@WebDAVFileSelectActivity, "连接失败: ${e.message}", Toast.LENGTH_SHORT).show()
                    progressBar.visibility = View.GONE
                    connectButton.isEnabled = true
                }
            }
        }
    }

    private fun loadFileList() {
        progressBar.visibility = View.VISIBLE

        CoroutineScope(Dispatchers.IO).launch {
            try {
                Log.e("webdav", "开始加载文件列表，currentPath: $currentPath")
                val files = webDAVStorage?.listFiles(android.net.Uri.parse(currentPath)) ?: emptyList()
                Log.e("webdav", "加载文件列表成功，文件数量: ${files.size}")
                for (file in files) {
                    Log.e("webdav", "文件: ${file.name}, 路径: ${file.path}, 是目录: ${file.isDirectory}")
                }

                withContext(Dispatchers.Main) {
                    fileListAdapter.setFiles(files)
                    progressBar.visibility = View.GONE
                    connectButton.isEnabled = true
                }
            } catch (e: Exception) {
                Log.e("webdav", "加载文件列表失败: ${e.message}", e)
                withContext(Dispatchers.Main) {
                    Toast.makeText(this@WebDAVFileSelectActivity, "加载文件列表失败: ${e.message}", Toast.LENGTH_SHORT).show()
                    progressBar.visibility = View.GONE
                    connectButton.isEnabled = true
                }
            }
        }
    }

    companion object {
        const val EXTRA_FILE_PATH = "EXTRA_FILE_PATH"
        const val EXTRA_FILE_NAME = "EXTRA_FILE_NAME"

        fun launch(context: Context, requestCode: Int) {
            val intent = Intent(context, WebDAVFileSelectActivity::class.java)
            (context as AppCompatActivity).startActivityForResult(intent, requestCode)
        }
    }
}
