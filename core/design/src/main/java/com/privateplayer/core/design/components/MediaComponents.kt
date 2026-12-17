package com.privateplayer.core.design.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.privateplayer.core.design.theme.PlaceholderPalettes
import com.privateplayer.core.design.theme.PrismAmber
import com.privateplayer.core.design.theme.PrismIndigo
import com.privateplayer.core.design.theme.Radius
import com.privateplayer.core.design.theme.Spacing
import com.privateplayer.core.design.theme.tabular
import com.privateplayer.core.design.R
import java.io.File
import kotlin.math.absoluteValue

/**
 * 缩略图容器：真实缩略图 + 稳定占位渐变 + 时长/进度/收藏角标。
 *
 * 占位色按 [fallbackKey] 稳定哈希，同一媒体在任何页面颜色一致，避免列表“闪烁换色”。
 */
@Composable
fun MediaThumbnail(
    thumbnailFile: File?,
    fallbackKey: Long,
    modifier: Modifier = Modifier,
    cornerRadius: androidx.compose.ui.unit.Dp = Radius.thumbnail,
    contentScale: ContentScale = ContentScale.Crop,
    durationText: String? = null,
    progress: Float? = null,
    isFavorite: Boolean = false,
    showPlayBadge: Boolean = false,
    thumbnailStamp: Long? = null,
    compact: Boolean = false,
) {
    val palette = remember(fallbackKey) {
        PlaceholderPalettes[(fallbackKey.hashCode().absoluteValue) % PlaceholderPalettes.size]
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.linearGradient(palette)),
    ) {
        if (thumbnailFile != null) {
            val context = LocalContext.current
            val memoryCacheKey = if (thumbnailStamp != null) {
                "${thumbnailFile.absolutePath}:$thumbnailStamp"
            } else {
                thumbnailFile.absolutePath
            }
            val request = remember(thumbnailFile.absolutePath, thumbnailStamp) {
                ImageRequest.Builder(context)
                    .data(thumbnailFile)
                    .memoryCacheKey(memoryCacheKey)
                    .crossfade(180)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Icon(
                imageVector = Icons.Outlined.Movie,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.30f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(if (compact) 22.dp else 36.dp),
            )
        }

        if (showPlayBadge) {
            Surface(
                color = Color.Black.copy(alpha = 0.45f),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.padding(Spacing.md),
                )
            }
        }

        if (isFavorite) {
            Surface(
                color = Color.Black.copy(alpha = 0.60f),
                shape = CircleShape,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(Spacing.xs)
                    .size(if (compact) 20.dp else 24.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Favorite,
                    contentDescription = stringResource(R.string.design_favorite),
                    tint = PrismAmber,
                    modifier = Modifier.padding(if (compact) Spacing.xxs else Spacing.xs),
                )
            }
        }

        val activeProgress = progress?.takeIf { it > 0f }

        if (durationText != null) {
            val badgeRadius = (cornerRadius - 4.dp).coerceAtLeast(4.dp)
            val badgePadding = if (activeProgress != null) {
                Modifier.padding(
                    start = Spacing.xs,
                    end = Spacing.xs,
                    top = Spacing.xs,
                    bottom = Spacing.xs + 3.dp,
                )
            } else {
                Modifier.padding(Spacing.xs)
            }
            Surface(
                color = Color.Black.copy(alpha = 0.66f),
                shape = RoundedCornerShape(badgeRadius),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .then(badgePadding),
            ) {
                Text(
                    text = durationText,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = Spacing.xs, vertical = Spacing.xxs),
                )
            }
        }

        if (activeProgress != null) {
            LinearProgressIndicator(
                progress = { activeProgress.coerceIn(0f, 1f) },
                color = PrismIndigo,
                trackColor = Color.Black.copy(alpha = 0.55f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(3.dp),
            )
        }
    }
}


