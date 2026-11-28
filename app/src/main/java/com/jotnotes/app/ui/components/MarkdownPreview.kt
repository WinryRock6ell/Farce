package com.jotnotes.app.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jotnotes.app.util.MdBlock
import com.jotnotes.app.util.inlineMarkdown
import com.jotnotes.app.util.parseMarkdown
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private val IMAGE_MAX_SIZE = 1600

/**
 * Renders a markdown note for the preview mode of the editor.
 * When [onToggleTodo] is provided, checkbox lines become tappable.
 */
@Composable
fun MarkdownPreview(
    markdown: String,
    resolveImage: (String) -> File?,
    modifier: Modifier = Modifier,
    onToggleTodo: ((Int) -> Unit)? = null,
) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    if (blocks.isEmpty()) {
        Box(modifier.fillMaxWidth().padding(20.dp)) {
            Text(
                text = "这里还没有内容",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(blocks.size) { index ->
            BlockView(blocks[index], resolveImage, onToggleTodo)
        }
    }
}

@Composable
private fun BlockView(
    block: MdBlock,
    resolveImage: (String) -> File?,
    onToggleTodo: ((Int) -> Unit)?,
) {
    val colors = MaterialTheme.colorScheme
    val typography = MaterialTheme.typography
    val codeStyle = SpanStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 14.sp,
        background = colors.surfaceContainerHigh,
    )

    when (block) {
        is MdBlock.Heading -> Text(
            text = inlineMarkdown(block.text, codeStyle, colors.primary),
            style = when (block.level) {
                1 -> typography.headlineSmall
                2 -> typography.titleLarge
                else -> typography.titleMedium
            },
            color = colors.onSurface,
        )

        is MdBlock.Paragraph -> Text(
            text = inlineMarkdown(block.text, codeStyle, colors.primary),
            style = typography.bodyLarge,
            color = colors.onSurface,
        )

        is MdBlock.Bullet -> Row {
            Text(
                text = if (block.ordered) "${block.number}." else "•",
                style = typography.bodyLarge,
                color = colors.primary,
                modifier = Modifier.width(28.dp),
            )
            Text(
                text = inlineMarkdown(block.text, codeStyle, colors.primary),
                style = typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
        }

        is MdBlock.Todo -> Row(
            verticalAlignment = Alignment.Top,
            modifier = Modifier
                .fillMaxWidth()
                .clickable(enabled = onToggleTodo != null) { onToggleTodo?.invoke(block.line) },
        ) {
            val boxModifier = Modifier
                .padding(top = 4.dp)
                .size(18.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(if (block.done) colors.primary else Color.Transparent)
                .border(
                    width = 1.5.dp,
                    color = if (block.done) colors.primary else colors.outline,
                    shape = RoundedCornerShape(5.dp),
                )
            Box(boxModifier, contentAlignment = Alignment.Center) {
                if (block.done) {
                    Icon(
                        imageVector = Icons.Filled.Check,
                        contentDescription = null,
                        tint = colors.onPrimary,
                        modifier = Modifier.size(13.dp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Text(
                text = inlineMarkdown(block.text, codeStyle, colors.primary),
                style = typography.bodyLarge,
                color = if (block.done) colors.onSurfaceVariant else colors.onSurface,
                modifier = Modifier.weight(1f),
            )
        }

        is MdBlock.Quote -> Row(modifier = Modifier.height(IntrinsicSize.Min)) {
            Box(
                Modifier
                    .width(3.dp)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(2.dp))
                    .background(colors.primary.copy(alpha = 0.6f)),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                text = inlineMarkdown(block.text, codeStyle, colors.primary),
                style = typography.bodyLarge,
                color = colors.onSurfaceVariant,
                modifier = Modifier.weight(1f),
            )
        }

        is MdBlock.Code -> Surface(
            shape = RoundedCornerShape(12.dp),
            color = colors.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = block.text,
                fontFamily = FontFamily.Monospace,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                color = colors.onSurface,
                modifier = Modifier.padding(12.dp),
            )
        }

        is MdBlock.Image -> {
            val file = resolveImage(block.target)
            if (file != null && file.isFile) {
                LocalImage(file = file, alt = block.alt)
            } else {
                Text(
                    text = "［图片：${block.alt.ifBlank { block.target }}］",
                    style = typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                )
            }
        }

        MdBlock.Rule -> HorizontalDivider(color = colors.outlineVariant)
    }
}

@Composable
private fun LocalImage(file: File, alt: String) {
    val bitmap by produceState<Bitmap?>(initialValue = null, key1 = file.absolutePath) {
        value = withContext(Dispatchers.IO) { decodeSampled(file) }
    }
    val image = bitmap
    if (image == null) {
        Text(
            text = "［图片无法显示］",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        return
    }
    Image(
        bitmap = image.asImageBitmap(),
        contentDescription = alt,
        contentScale = ContentScale.FillWidth,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp)),
    )
}

private fun decodeSampled(file: File): Bitmap? = runCatching {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, bounds)
    var sample = 1
    while (bounds.outWidth / sample > IMAGE_MAX_SIZE || bounds.outHeight / sample > IMAGE_MAX_SIZE) {
        sample *= 2
    }
    BitmapFactory.decodeFile(
        file.absolutePath,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}.getOrNull()
