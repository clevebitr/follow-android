package dev.follow.tv.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.util.LruCache
import android.widget.ImageView
import dev.follow.tv.storage.TvStorage
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ExecutorService

/** 封面异步加载与内存/磁盘缓存；下载在后台线程，结果回主线程设置。 */
class CoverLoader(
    private val storage: TvStorage,
    private val executor: ExecutorService,
    private val mainHandler: Handler,
) {
    private val memory = object : LruCache<String, Bitmap>(12 * 1024) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    fun load(url: String?, imageView: ImageView) {
        if (url.isNullOrBlank()) {
            imageView.setTag(null)
            imageView.setImageDrawable(null)
            return
        }
        imageView.setTag(url)
        memory.get(url)?.let {
            imageView.setImageBitmap(it)
            return
        }
        imageView.setImageDrawable(null)
        executor.execute {
            val bitmap = loadBitmap(url)
            if (bitmap == null) return@execute
            memory.put(url, bitmap)
            mainHandler.post {
                if (imageView.getTag() == url) imageView.setImageBitmap(bitmap)
            }
        }
    }

    private fun loadBitmap(url: String): Bitmap? {
        val cacheFile = storage.coverCacheFile(url)
        if (cacheFile.isFile) {
            val cached = runCatching { BitmapFactory.decodeFile(cacheFile.absolutePath) }.getOrNull()
            if (cached != null) return cached
        }
        return download(url, cacheFile)
    }

    private fun download(url: String, target: File): Bitmap? {
        var connection: HttpURLConnection? = null
        return runCatching {
            connection = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 6_000
                readTimeout = 10_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", DESKTOP_UA)
                if (url.contains("hdslb.com") || url.contains("bilibili.com")) {
                    setRequestProperty("Referer", "https://www.bilibili.com/")
                } else if (url.contains("music.126.net")) {
                    setRequestProperty("Referer", "https://music.163.com/")
                }
            }
            if (connection!!.responseCode !in 200..299) return null
            val bytes = connection!!.inputStream.use { input ->
                val output = ByteArrayOutputStream()
                val buffer = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    if (read > 0) output.write(buffer, 0, read)
                }
                output.toByteArray()
            }
            if (bytes.isEmpty()) return null
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
            runCatching {
                target.parentFile?.mkdirs()
                target.writeBytes(bytes)
            }
            bitmap
        }.getOrNull()
    }

    private companion object {
        const val DESKTOP_UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Safari/537.36"
    }
}
