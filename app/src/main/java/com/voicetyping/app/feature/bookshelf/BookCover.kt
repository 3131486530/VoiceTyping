package com.voicetyping.app.feature.bookshelf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.widget.ImageView
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 封面解码目标的最长边：卡片里只是缩略图，按原始尺寸解码大图会白白吃内存。 */
private const val COVER_MAX_PX = 720

/**
 * 解码结果：要么一张静态位图，要么一个自带播放能力的动图 Drawable。
 *
 * 判断依据是文件内容本身（ImageDecoder 解出来的类型），不看扩展名，
 * 因此 WebP 静态图、动图 WebP、GIF、PNG 都走同一套逻辑。
 */
private sealed interface CoverContent {
    class Still(val bitmap: Bitmap) : CoverContent
    class Animated(val drawable: Drawable) : CoverContent
}

/**
 * 书籍封面：默认按框等比裁切填满；[fitWhole] 为 true 时整张图完整显示、四周留白。
 * 没有封面回退到占位图案。
 */
@Composable
fun BookCover(
    path: String?,
    modifier: Modifier = Modifier,
    corner: Dp = 10.dp,
    fitWhole: Boolean = false,
) {
    val shape = RoundedCornerShape(corner)
    Box(
        modifier = modifier
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val content by produceState<CoverContent?>(initialValue = null, path) {
            value = withContext(Dispatchers.IO) { decodeCover(path) }
        }
        when (val current = content) {
            is CoverContent.Still -> Image(
                bitmap = current.bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = if (fitWhole) ContentScale.Fit else ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )

            is CoverContent.Animated -> AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    ImageView(context).apply {
                        scaleType = if (fitWhole) {
                            ImageView.ScaleType.FIT_CENTER
                        } else {
                            ImageView.ScaleType.CENTER_CROP
                        }
                        setImageDrawable(current.drawable)
                        resumeAnimation()
                    }
                },
                // 动图对象由 produceState 持有，重组时只要还是同一张就不重新设置，
                // 否则 setImageDrawable 会把播放进度重置回第一帧。
                update = { view ->
                    if (view.drawable !== current.drawable) {
                        view.setImageDrawable(current.drawable)
                        view.resumeAnimation()
                    }
                },
            )

            null -> Icon(
                imageVector = Icons.Outlined.AutoStories,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.outline,
            )
        }
    }
}

/** 动图需要显式 start 才会播放；静态图这里是空操作。 */
private fun ImageView.resumeAnimation() {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
    startAnimatedIfNeeded()
}

@RequiresApi(Build.VERSION_CODES.P)
private fun ImageView.startAnimatedIfNeeded() {
    val animated = drawable as? AnimatedImageDrawable ?: return
    if (!animated.isRunning) animated.start()
}

private fun decodeCover(path: String?): CoverContent? {
    val file = path?.let { File(it) } ?: return null
    if (!file.isFile) return null
    val animated = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        decodeAnimated(file)
    } else {
        null
    }
    if (animated != null) return CoverContent.Animated(animated)
    val still = decodeStill(file) ?: return null
    return CoverContent.Still(still)
}

/**
 * 动画优先：先按动图解码，只有解出来确实是 AnimatedImageDrawable 才当动图用。
 *
 * ImageDecoder 自 API 28 起提供，低版本直接返回 null 走位图分支，
 * 静态封面在 Android 8 上同样能显示。
 */
@RequiresApi(Build.VERSION_CODES.P)
private fun decodeAnimated(file: File): Drawable? = runCatching {
    ImageDecoder.decodeDrawable(ImageDecoder.createSource(file)) { decoder, info, _ ->
        val longest = maxOf(info.size.width, info.size.height)
        if (longest > COVER_MAX_PX) {
            val scale = COVER_MAX_PX.toFloat() / longest
            decoder.setTargetSize(
                (info.size.width * scale).toInt().coerceAtLeast(1),
                (info.size.height * scale).toInt().coerceAtLeast(1),
            )
        }
    }
}.getOrNull()?.takeIf { it is AnimatedImageDrawable }

/** 静态图解码：先读尺寸算采样率，再按需解码，避免一张大图直接把内存顶满。 */
private fun decodeStill(file: File): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= COVER_MAX_PX || bounds.outHeight / (sample * 2) >= COVER_MAX_PX) {
        sample *= 2
    }
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return runCatching { BitmapFactory.decodeFile(file.path, options) }.getOrNull()
}