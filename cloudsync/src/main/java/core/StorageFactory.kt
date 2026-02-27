package core

import android.content.Context
import webdav.WebDAVStorage

object StorageFactory {
    /**
     * 创建云存储服务实例
     */
    fun createStorage(type: StorageType, context: Context): CloudStorage? {
        return when (type) {
            StorageType.WEBDAV -> WebDAVStorage(context)
            // 预留其他存储类型的实现
            StorageType.DROPBOX -> null
            StorageType.ONEDRIVE -> null
            StorageType.GOOGLE_DRIVE -> null
            StorageType.LOCAL -> null
        }
    }

    /**
     * 获取所有支持的存储类型
     */
    fun getSupportedStorageTypes(): List<StorageType> {
        return listOf(StorageType.WEBDAV)
        // 后续添加其他支持的存储类型
    }

    /**
     * 获取存储类型的显示名称
     */
    fun getStorageDisplayName(type: StorageType): String {
        return when (type) {
            StorageType.WEBDAV -> "WebDAV"
            StorageType.DROPBOX -> "Dropbox"
            StorageType.ONEDRIVE -> "OneDrive"
            StorageType.GOOGLE_DRIVE -> "Google Drive"
            StorageType.LOCAL -> "本地存储"
        }
    }
}
