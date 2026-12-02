package com.lucaisgrowing.museswitcher.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lucaisgrowing.museswitcher.model.AuthState
import com.lucaisgrowing.museswitcher.model.MuseAccountRecord
import com.lucaisgrowing.museswitcher.ui.theme.LocalMuseColors
import com.lucaisgrowing.museswitcher.ui.theme.MuseColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

fun MuseAccountRecord.remainingQuotaPercent(): Int? =
    quotaDetail?.planUsedPercent?.let { (100 - it).coerceIn(0, 100) }
        ?: quotaPercent?.coerceIn(0, 100)

fun quotaRingColor(remainingPct: Int, colors: MuseColors): Color = when {
    remainingPct <= 10 -> colors.danger
    remainingPct <= 25 -> colors.warn
    else -> colors.online
}

object MuseAvatarCache {
    private const val MAX_AVATAR_BYTES = 5 * 1024 * 1024

    private val memoryCache = LruCache<String, ImageBitmap>(48)
    private val inFlight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()
    private val cacheScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun getCached(rawUrl: String?, targetPx: Int): ImageBitmap? {
        val url = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val bucket = bucketPx(targetPx)
        return memoryCache.get(cacheKey(url, bucket))
    }

    suspend fun load(rawUrl: String?, targetPx: Int): ImageBitmap? {
        val url = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val bucket = bucketPx(targetPx)
        val key = cacheKey(url, bucket)
        memoryCache.get(key)?.let { return it }

        val newJob = cacheScope.async(start = CoroutineStart.LAZY) {
            try {
                decodeAvatar(url, bucket)?.also { bmp ->
                    memoryCache.put(key, bmp)
                }
            } catch (_: Throwable) {
                null
            }
        }
        newJob.invokeOnCompletion { inFlight.remove(key, newJob) }

        val existing = inFlight.putIfAbsent(key, newJob)
        val deferred = if (existing == null) {
            newJob.start()
            newJob
        } else {
            newJob.cancel()
            existing
        }
        return deferred.await()
    }

    private fun bucketPx(targetPx: Int): Int {
        val clamped = targetPx.coerceIn(32, 512)
        return ((clamped + 31) / 32) * 32
    }

    private fun cacheKey(url: String, bucketPx: Int): String = "$url@$bucketPx"

    private fun decodeAvatar(url: String, reqPx: Int): ImageBitmap? {
        if (url.startsWith("data:image/", ignoreCase = true)) {
            val commaIdx = url.indexOf(',')
            if (commaIdx <= 0) return null
            val header = url.substring(0, commaIdx).lowercase()
            if (!header.contains(";base64")) return null
            val encoded = url.substring(commaIdx + 1).trim()
            if (encoded.isEmpty() || encoded.length > MAX_AVATAR_BYTES * 2) return null
            val bytes = runCatching { Base64.decode(encoded, Base64.DEFAULT) }.getOrNull() ?: return null
            return decodeSampledBitmap(bytes, reqPx)
        }

        val parsed = url.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "http" && parsed.scheme != "https") return null

        val req = Request.Builder()
            .url(parsed)
            .get()
            .build()

        val bytes = client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body ?: return null
            val contentLength = body.contentLength()
            if (contentLength > MAX_AVATAR_BYTES) return null
            val rawBytes = body.bytes()
            if (rawBytes.isEmpty() || rawBytes.size > MAX_AVATAR_BYTES) return null
            rawBytes
        }
        return decodeSampledBitmap(bytes, reqPx)
    }

    private fun decodeSampledBitmap(bytes: ByteArray, reqPx: Int): ImageBitmap? {
        if (bytes.isEmpty()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val srcW = bounds.outWidth
        val srcH = bounds.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        val target = reqPx.coerceAtLeast(1)
        var inSampleSize = 1
        if (srcH > target || srcW > target) {
            val halfH = srcH / 2
            val halfW = srcW / 2
            while (halfH / inSampleSize >= target && halfW / inSampleSize >= target) {
                inSampleSize *= 2
            }
        }

        val opts = BitmapFactory.Options().apply {
            this.inSampleSize = inSampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)?.asImageBitmap()
    }
}

@Composable
fun MuseAvatarWithQuotaRing(
    account: MuseAccountRecord?,
    size: Dp,
    showRing: Boolean = true,
    showStatusDot: Boolean = true,
    dotBorderColor: Color = LocalMuseColors.current.chromeBg,
    ringStrokeWidth: Dp = 2.dp,
    modifier: Modifier = Modifier
) {
    val colors = LocalMuseColors.current
    val density = LocalDensity.current
    val remainingPct = account?.remainingQuotaPercent()
    val drawRing = showRing && remainingPct != null
    val ringGap = if (size >= 28.dp) 1.5.dp else 1.dp
    val innerSize = if (drawRing) {
        (size - (ringStrokeWidth + ringGap) * 2).coerceAtLeast(12.dp)
    } else {
        size
    }
    val targetPx = with(density) { innerSize.roundToPx() }.coerceAtLeast(1)

    val avatarUrl = account?.avatarUrl?.trim()?.takeIf { it.isNotEmpty() }
    val cachedInitial = remember(avatarUrl, targetPx) {
        MuseAvatarCache.getCached(avatarUrl, targetPx)
    }
    val bitmap by produceState<ImageBitmap?>(
        initialValue = cachedInitial,
        key1 = avatarUrl,
        key2 = targetPx
    ) {
        value = if (avatarUrl == null) {
            null
        } else {
            MuseAvatarCache.getCached(avatarUrl, targetPx)
                ?: MuseAvatarCache.load(avatarUrl, targetPx)
        }
    }

    val label = account?.alias?.trim()?.takeIf { it.isNotEmpty() }
        ?: account?.displayName?.trim()?.takeIf { it.isNotEmpty() }
        ?: account?.email?.trim()?.takeIf { it.isNotEmpty() }
        ?: "M"
    val initial = label.firstOrNull()?.uppercase() ?: "M"

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        if (showRing && remainingPct != null) {
            val trackColor = colors.textMuted.copy(alpha = 0.24f)
            val arcColor = quotaRingColor(remainingPct, colors)
            Canvas(modifier = Modifier.matchParentSize()) {
                val strokePx = ringStrokeWidth.toPx()
                val inset = strokePx / 2f
                val arcSize = Size(
                    width = (this.size.width - strokePx).coerceAtLeast(1f),
                    height = (this.size.height - strokePx).coerceAtLeast(1f)
                )
                drawArc(
                    color = trackColor,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(inset, inset),
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round)
                )
                if (remainingPct > 0) {
                    drawArc(
                        color = arcColor,
                        startAngle = -90f,
                        sweepAngle = (remainingPct.coerceIn(0, 100) / 100f) * 360f,
                        useCenter = false,
                        topLeft = Offset(inset, inset),
                        size = arcSize,
                        style = Stroke(width = strokePx, cap = StrokeCap.Round)
                    )
                }
            }
        }

        val loadedBitmap = bitmap
        if (loadedBitmap != null) {
            Image(
                bitmap = loadedBitmap,
                contentDescription = account?.alias ?: "账号头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(innerSize)
                    .clip(CircleShape)
                    .background(colors.panelSubtle)
            )
        } else {
            val fontSp = (innerSize.value * 0.46f).coerceIn(8f, 22f).sp
            Box(
                modifier = Modifier
                    .size(innerSize)
                    .clip(CircleShape)
                    .background(colors.primarySoft),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initial,
                    color = colors.primary,
                    fontSize = fontSp,
                    lineHeight = fontSp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        if (showStatusDot) {
            val statusColor = when (account?.authState) {
                AuthState.AUTHENTICATED -> colors.online
                AuthState.LOGGED_OUT -> colors.danger
                else -> colors.warn
            }
            val dotSize = (size * 0.30f).coerceIn(8.dp, 13.dp)
            val dotBorderWidth = if (size >= 36.dp) 2.dp else 1.5.dp
            Box(
                modifier = Modifier
                    .size(dotSize)
                    .align(Alignment.BottomEnd)
                    .clip(CircleShape)
                    .background(dotBorderColor)
                    .padding(dotBorderWidth)
                    .clip(CircleShape)
                    .background(statusColor)
            )
        }
    }
}
