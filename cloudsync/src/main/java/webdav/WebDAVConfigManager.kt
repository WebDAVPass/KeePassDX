package webdav

import android.content.Context
import android.content.SharedPreferences

class WebDAVConfigManager(context: Context) {
    private val sharedPreferences: SharedPreferences = context.getSharedPreferences("webdav_config", Context.MODE_PRIVATE)

    fun saveConfig(url: String, username: String, password: String) {
        sharedPreferences.edit()
            .putString(KEY_URL, url)
            .putString(KEY_USERNAME, username)
            .putString(KEY_PASSWORD, password)
            .apply()
    }

    fun loadConfig(): WebDAVConfig {
        val url = sharedPreferences.getString(KEY_URL, "") ?: ""
        val username = sharedPreferences.getString(KEY_USERNAME, "") ?: ""
        val password = sharedPreferences.getString(KEY_PASSWORD, "") ?: ""
        return WebDAVConfig(url, username, password)
    }

    data class WebDAVConfig(
        val url: String,
        val username: String,
        val password: String
    )

    companion object {
        private const val KEY_URL = "webdav_url"
        private const val KEY_USERNAME = "webdav_username"
        private const val KEY_PASSWORD = "webdav_password"
    }
}