package io.github.oks328.m3music.ui

import android.content.Context
import android.graphics.Bitmap
import android.util.AtomicFile
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal fun savedCover(context: Context, url: String): File =
    File(context.filesDir, "download-covers/${UUID.nameUUIDFromBytes(url.toByteArray())}.jpg")

internal suspend fun saveCover(context: Context, url: String): File? = withContext(Dispatchers.IO) {
    val file = savedCover(context, url)
    if (file.isFile) return@withContext file
    val result = context.imageLoader.execute(
        ImageRequest.Builder(context).data(largeArtworkUrl(url)).size(720).allowHardware(false).build()
    ) as? SuccessResult ?: return@withContext null
    file.parentFile?.mkdirs()
    // Another caller may have finished the same cover while the image was loading.
    synchronized(coverWriteLock) {
        if (!file.isFile) {
            val target = AtomicFile(file)
            val stream = target.startWrite()
            try {
                check(result.drawable.toBitmap().compress(Bitmap.CompressFormat.JPEG, 92, stream))
                target.finishWrite(stream)
            } catch (failure: Throwable) {
                target.failWrite(stream)
                throw failure
            }
        }
    }
    file
}

private val coverWriteLock = Any()
