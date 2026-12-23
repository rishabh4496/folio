package com.folio.app.widget

import android.app.ActivityOptions
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import androidx.core.graphics.scale
import androidx.core.net.toUri
import androidx.glance.GlanceId
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.folio.app.MainActivity
import com.folio.app.R
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.URL
import kotlin.math.max
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class FolioWidgetResume(
    val mediaId: Long,
    val mediaTitle: String,
    val unitTitle: String,
    val mediaType: String,
    val coverUrl: String? = null,
)

/** Last-reading state shared with the app composition root and refreshed into the widget. */
object FolioWidgetResumeStore {
    private const val PREFERENCES = "folio_quick_resume_widget"

    fun save(context: Context, resume: FolioWidgetResume) {
        require(resume.mediaType == "manga" || resume.mediaType == "anime")
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit {
            putLong("media_id", resume.mediaId)
            putString("media_title", resume.mediaTitle)
            putString("unit_title", resume.unitTitle)
            putString("media_type", resume.mediaType)
            putString("cover_url", resume.coverUrl)
        }
    }

    suspend fun publish(context: Context, resume: FolioWidgetResume) {
        save(context, resume)
        FolioQuickResumeWidget().updateAll(context)
    }

    fun read(context: Context): FolioWidgetResume? {
        val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val id = preferences.getLong("media_id", Long.MIN_VALUE)
        val title = preferences.getString("media_title", null)?.takeIf(String::isNotBlank)
        val unit = preferences.getString("unit_title", null)?.takeIf(String::isNotBlank)
        val type = preferences.getString("media_type", null)?.takeIf { it == "manga" || it == "anime" }
        return if (id != Long.MIN_VALUE && title != null && unit != null && type != null) {
            FolioWidgetResume(id, title, unit, type, preferences.getString("cover_url", null))
        } else {
            null
        }
    }
}
@OptIn(ExperimentalGlanceApi::class)
class FolioQuickResumeWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val resume = FolioWidgetResumeStore.read(context)
        val cover = resume?.coverUrl?.let { loadCover(context, it, maxCoverBytes(context)) }
        val resumeIntent = Intent(context, MainActivity::class.java).apply {
            action = FolioWidgetResumeIntent.ACTION
            putExtra(FolioWidgetResumeIntent.EXTRA_MEDIA_ID, resume?.mediaId ?: -1L)
            putExtra(FolioWidgetResumeIntent.EXTRA_MEDIA_TYPE, resume?.mediaType)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val activityOptions = if (Build.VERSION.SDK_INT >= 36) {
            ActivityOptions.makeBasic().apply {
                setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOW_IF_VISIBLE)
            }.toBundle()
        } else {
            null
        }
        provideContent {
            val label = resume?.let { if (it.mediaType == "anime") "Continue Watching" else "Continue Reading" }
                ?: "Continue Reading / Watching"
            Row(
                modifier = GlanceModifier.fillMaxSize()
                    .background(Color(0xFF10151F))
                    .padding(14.dp)
                    .clickable(actionStartActivity(resumeIntent, activityOptions = activityOptions)),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Image(
                    provider = cover?.let(::ImageProvider) ?: ImageProvider(R.drawable.ic_folio),
                    contentDescription = resume?.mediaTitle ?: "Folio",
                    modifier = GlanceModifier.size(64.dp),
                )
                Spacer(GlanceModifier.width(12.dp))
                Column(modifier = GlanceModifier.width(160.dp)) {
                    Text(label, style = TextStyle(color = ColorProvider(Color(0xFF9EBAFF)), fontSize = 12.sp))
                    Spacer(GlanceModifier.height(3.dp))
                    Text(
                        resume?.mediaTitle ?: "Your next story is waiting",
                        style = TextStyle(color = ColorProvider(Color.White), fontSize = 16.sp),
                        maxLines = 1,
                    )
                    Text(
                        resume?.unitTitle ?: "Tap to open Folio",
                        style = TextStyle(color = ColorProvider(Color(0xFFB4BAC6)), fontSize = 12.sp),
                        maxLines = 1,
                    )
                }
            }
        }
    }

    private suspend fun loadCover(context: Context, url: String, maxBytes: Int): Bitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val uri = url.toUri()
            val bytes = if (uri.scheme == "content") {
                context.contentResolver.openInputStream(uri)?.use { stream -> stream.readBounded(MAX_SOURCE_BYTES) }
            } else if (uri.scheme == "https" || uri.scheme == "http") {
                val connection = URL(url).openConnection().apply {
                    connectTimeout = 2_000
                    readTimeout = 2_000
                    useCaches = true
                }
                connection.getInputStream().use { stream -> stream.readBounded(MAX_SOURCE_BYTES) }
            } else {
                null
            }
            bytes?.takeIf { it.isNotEmpty() && it.size <= MAX_SOURCE_BYTES }?.let { FolioWidgetBitmap.decode(it, maxBytes) }
        }.getOrNull()
    }

    private companion object {
        const val MAX_SOURCE_BYTES = 4 * 1024 * 1024
    }
}

private fun maxCoverBytes(context: Context): Int {
    val display = context.resources.displayMetrics
    val screenPixels = display.widthPixels.toLong() * display.heightPixels
    val platformLimit = screenPixels * Integer.BYTES * 3 / 2
    return minOf(MAX_COVER_BYTES, (platformLimit / 8).coerceAtLeast(Integer.BYTES.toLong()).toInt())
}

private const val MAX_COVER_BYTES = 512 * 1024

private fun InputStream.readBounded(maxBytes: Int): ByteArray {
    val output = ByteArrayOutputStream(minOf(maxBytes, 8 * 1024))
    val buffer = ByteArray(8 * 1024)
    var total = 0
    while (true) {
        val count = read(buffer, 0, minOf(buffer.size, maxBytes + 1 - total))
        if (count <= 0) break
        output.write(buffer, 0, count)
        total += count
        if (total > maxBytes) break
    }
    return output.toByteArray()
}

class FolioQuickResumeWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = FolioQuickResumeWidget()
}

object FolioWidgetResumeIntent {
    const val ACTION = "com.folio.app.action.RESUME"
    const val EXTRA_MEDIA_ID = "com.folio.app.extra.MEDIA_ID"
    const val EXTRA_MEDIA_TYPE = "com.folio.app.extra.MEDIA_TYPE"
}

object FolioWidgetBitmap {
    fun decode(encoded: ByteArray, maxBytes: Int): Bitmap? {
        require(maxBytes >= Integer.BYTES)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(encoded, 0, encoded.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val maxPixels = maxBytes / Integer.BYTES
        val sample = sampleSizeForBounds(bounds.outWidth, bounds.outHeight, maxPixels)
        val decoded = BitmapFactory.decodeByteArray(
            encoded,
            0,
            encoded.size,
            BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null
        val decodedPixels = decoded.width.toLong() * decoded.height
        if (decodedPixels <= maxPixels) return decoded
        val scale = sqrt(maxPixels.toDouble() / decodedPixels)
        val width = max(1, (decoded.width * scale).toInt())
        val height = max(1, (decoded.height * scale).toInt())
        return decoded.scale(width, height, filter = true).also {
            if (it !== decoded) decoded.recycle()
        }
    }

    internal fun sampleSizeForBounds(width: Int, height: Int, maxPixels: Int): Int {
        require(width > 0 && height > 0 && maxPixels > 0)
        var sample = 1
        while ((width.toLong() + sample - 1) / sample * ((height.toLong() + sample - 1) / sample) > maxPixels &&
            sample <= Int.MAX_VALUE / 2
        ) {
            sample *= 2
        }
        return sample
    }
}
