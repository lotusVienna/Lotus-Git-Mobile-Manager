package com.lotus.gitmobile.data

import android.net.Uri
import android.provider.DocumentsContract

object PathUtils {
    /**
     * 把系统“选择文件夹”返回的地址换算成真实路径。
     * 只支持手机内部存储和 SD 卡（ExternalStorageProvider）；云盘、下载目录等返回 null。
     */
    fun treeUriToPath(uri: Uri): String? {
        if (uri.authority != "com.android.externalstorage.documents") return null
        val docId = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: return null
        val volume = docId.substringBefore(':')
        val relative = docId.substringAfter(':', "").trim('/')
        val base = if (volume.equals("primary", ignoreCase = true)) "/storage/emulated/0" else "/storage/$volume"
        return if (relative.isEmpty()) base else "$base/$relative"
    }
}
