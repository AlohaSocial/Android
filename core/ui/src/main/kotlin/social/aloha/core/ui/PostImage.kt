// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.core.ui

import android.content.ClipData
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.StringRes
import androidx.core.content.FileProvider
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withTranslation
import androidx.core.net.toUri
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import coil3.imageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.google.zxing.common.BitMatrix
import java.io.File
import java.io.IOException
import java.text.NumberFormat
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import social.aloha.core.designsystem.ALOHA_SEED
import social.aloha.core.designsystem.qrOf
import social.aloha.core.model.AttachmentKind
import social.aloha.core.model.Poll

/**
 * What a post shared as a picture shows. A content warning keeps back the words, the picture and the
 * poll, and a sensitive picture stays out, so the picture never shows what the warning held back.
 */
internal data class PostImageContent(
    val spoiler: String?,
    val text: String,
    val pictureUrl: String?,
    val pictureAspect: Double,
    @StringRes val notice: Int?,
    val poll: Poll?,
) {
    companion object {
        fun of(row: StatusRowUi): PostImageContent {
            val warned = row.spoiler != null
            val picture = row.media.firstOrNull { it.type == AttachmentKind.Image }
            val covered = picture != null && (warned || row.sensitive)
            return PostImageContent(
                spoiler = row.spoiler?.text,
                text = if (warned) "" else row.plainText,
                pictureUrl = (picture?.url ?: picture?.previewUrl).takeUnless { covered },
                pictureAspect = picture?.displayAspectRatio ?: 1.0,
                notice = when {
                    warned -> R.string.post_image_warned
                    covered -> R.string.post_image_sensitive
                    else -> null
                },
                poll = row.poll.takeUnless { warned },
            )
        }
    }
}

/**
 * Draws [row] as a picture and offers it to the apps that take one, or offers its link where nothing
 * runs the drawing.
 */
internal fun sharePostImage(context: Context, row: StatusRowUi) {
    val url = row.url ?: return
    val owner = context.lifecycleOwner() ?: return shareLink(context, url)
    owner.lifecycleScope.launch {
        if (!shareImage(context, postImage(context, row))) shareLink(context, url)
    }
}

/**
 * Offers [image] as a picture to the apps that take one, each in its own file, so an app that reads it later
 * still finds it; only the few shared last are kept. False where it could not be written.
 */
public suspend fun shareImage(context: Context, image: Bitmap): Boolean {
    val file = try {
        withContext(Dispatchers.IO) {
            val hardware = image.config == Bitmap.Config.HARDWARE
            val software = if (hardware) image.copy(Bitmap.Config.ARGB_8888, false) else image
            sharedFile(context, "post", "png").also { file ->
                file.outputStream().use { software.compress(Bitmap.CompressFormat.PNG, 0, it) }
            }
        }
    } catch (_: IOException) {
        return false
    }
    offerFile(context, file, "image/png")
    return true
}

/** Offers [file], a picture of [type] in the shared folder, to the apps that take one, readable by the one chosen. */
internal fun offerFile(context: Context, file: File, type: String) {
    val uri = FileProvider.getUriForFile(context, context.packageName + PostImageProvider.AUTHORITY, file)
    val send = Intent(Intent.ACTION_SEND)
        .setType(type)
        .putExtra(Intent.EXTRA_STREAM, uri)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    send.clipData = ClipData.newRawUri(null, uri)
    context.startActivity(Intent.createChooser(send, null))
}

/** A new file for another app to read, named [prefix] and [extension]; the oldest past the last few go. */
internal fun sharedFile(context: Context, prefix: String, extension: String): File {
    val folder = File(context.cacheDir, PostImageProvider.FOLDER).apply { mkdirs() }
    folder.listFiles()?.sortedByDescending { it.lastModified() }?.drop(KEPT - 1)?.forEach { it.delete() }
    return File(folder, "$prefix-${UUID.randomUUID()}.$extension")
}

private suspend fun postImage(context: Context, row: StatusRowUi): Bitmap {
    val content = PostImageContent.of(row)
    val avatar = bitmapOf(context, row.author.avatarUrl, PostImagePainter.AVATAR)
    val picture = bitmapOf(context, content.pictureUrl, PostImagePainter.CONTENT)
    return withContext(Dispatchers.Default) { PostImagePainter(context, row, content, avatar, picture).paint() }
}

private suspend fun bitmapOf(context: Context, url: String?, size: Int): Bitmap? {
    url ?: return null
    val request = ImageRequest.Builder(context).data(url).size(size).allowHardware(false).build()
    return (context.imageLoader.execute(request) as? SuccessResult)?.image?.toBitmap()
}

private tailrec fun Context.lifecycleOwner(): LifecycleOwner? = when (this) {
    is LifecycleOwner -> this
    is ContextWrapper -> baseContext.lifecycleOwner()
    else -> null
}

/** Hands the drawn post to the app it is shared with, for the length of that share. */
internal class PostImageProvider : FileProvider(R.xml.post_images) {
    internal companion object {
        const val AUTHORITY = ".posts"
        const val FOLDER = "shared-posts"
    }
}

/**
 * Draws a post 1080 pixels wide, the width photo apps and stories take unscaled: who wrote it, what they
 * wrote, its first picture or its poll, and a QR code to it, on paper framed in the app's colour. It is
 * drawn light at one text size whatever the reader's settings, being a picture for other people's screens.
 */
internal class PostImagePainter(
    private val context: Context,
    private val row: StatusRowUi,
    private val content: PostImageContent,
    private val avatar: Bitmap?,
    private val picture: Bitmap?,
) {
    private class Block(val height: Int, val draw: Canvas.() -> Unit)

    fun paint(): Bitmap {
        val card = stack(listOfNotNull(header(), spoiler(), notice(), body(), picture(), poll(), footer()), GAP)
        val height = card.height + 2 * (FRAME + PAD)
        val bitmap = createBitmap(WIDTH, height)
        Canvas(bitmap).apply {
            drawColor(ALOHA_SEED)
            val paper = RectF(FRAME.toFloat(), FRAME.toFloat(), (WIDTH - FRAME).toFloat(), (height - FRAME).toFloat())
            drawRoundRect(paper, PAPER_RADIUS, PAPER_RADIUS, fill(PAPER))
            withTranslation((FRAME + PAD).toFloat(), (FRAME + PAD).toFloat()) { card.draw(this) }
        }
        return bitmap
    }

    private fun stack(blocks: List<Block>, gap: Int): Block =
        Block(blocks.sumOf { it.height } + gap * (blocks.size - 1).coerceAtLeast(0)) {
            var top = 0f
            blocks.forEach { block ->
                withTranslation(0f, top) { block.draw(this) }
                top += block.height + gap
            }
        }

    private fun header(): Block {
        val width = CONTENT - AVATAR - INSET
        val name = text(row.author.plainName, NAME_SIZE, INK, typeface = Typeface.DEFAULT_BOLD, width = width)
        val handle = text(row.author.handle, SMALL_SIZE, QUIET, width = width)
        val words = name.height + handle.height
        return Block(max(AVATAR, words)) {
            avatar?.let { drawCropped(it, RectF(0f, 0f, AVATAR.toFloat(), AVATAR.toFloat()), AVATAR / 2f) }
            withTranslation((AVATAR + INSET).toFloat(), ((AVATAR - words) / 2).coerceAtLeast(0).toFloat()) {
                name.draw(this)
                withTranslation(0f, name.height.toFloat()) { handle.draw(this) }
            }
        }
    }

    private fun spoiler(): Block? = content.spoiler?.let {
        block(text("⚠ $it", BODY_SIZE, INK, SPOILER_LINES, Typeface.DEFAULT_BOLD))
    }

    private fun notice(): Block? = content.notice?.let {
        val italic = Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
        block(text(context.getString(it), SMALL_SIZE, QUIET, SPOILER_LINES, italic))
    }

    private fun body(): Block? = content.text.takeIf { it.isNotBlank() }?.let {
        block(text(it, BODY_SIZE, INK, BODY_LINES, Typeface.SERIF))
    }

    private fun picture(): Block? = picture?.let { bitmap ->
        val height = min(CONTENT / max(content.pictureAspect, MIN_ASPECT), MAX_PICTURE).toInt()
        Block(height) { drawCropped(bitmap, RectF(0f, 0f, CONTENT.toFloat(), height.toFloat()), PICTURE_RADIUS) }
    }

    private fun poll(): Block? = content.poll?.let { poll ->
        val options = poll.options.indices.map { option(poll, it) }
        val count = poll.participantCount
        val voters = context.resources.getQuantityString(
            R.plurals.status_poll_voters,
            count,
            NumberFormat.getIntegerInstance().format(count),
        )
        stack(options + block(text(voters, SMALL_SIZE, QUIET)), INSET)
    }

    private fun option(poll: Poll, index: Int): Block {
        val results = poll.showsResults
        val share = poll.shareOfOptionAt(index)
        val title = text(poll.options[index].title, SMALL_SIZE, INK, width = CONTENT - SHARE_WIDTH)
        val percent = NumberFormat.getPercentInstance().format(share)
        val bar = if (results) BAR_GAP + BAR else 0
        return Block(title.height + bar) {
            title.draw(this)
            if (!results) return@Block
            val paint = fill(INK).apply {
                textSize = SMALL_SIZE
                textAlign = Paint.Align.RIGHT
            }
            drawText(percent, CONTENT.toFloat(), title.getLineBaseline(0).toFloat(), paint)
            val top = (title.height + BAR_GAP).toFloat()
            drawRoundRect(RectF(0f, top, CONTENT.toFloat(), top + BAR), BAR / 2f, BAR / 2f, fill(TRACK))
            val filled = RectF(0f, top, (CONTENT * share).toFloat(), top + BAR)
            drawRoundRect(filled, BAR / 2f, BAR / 2f, fill(ALOHA_SEED))
        }
    }

    private fun footer(): Block {
        val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
        val lines = listOfNotNull(date.format(row.createdAt), row.url?.toUri()?.host).joinToString("\n")
        val words = text(lines, SMALL_SIZE, QUIET, 2, width = CONTENT - QR - INSET)
        val code = row.url?.let(::qrOf)
        val height = max(words.height, if (code == null) 0 else QR)
        return Block(height) {
            withTranslation(0f, (height - words.height).toFloat()) { words.draw(this) }
            code?.let { drawQr(it, (CONTENT - QR).toFloat(), QR, INK) }
        }
    }

    private fun block(layout: StaticLayout) = Block(layout.height) { layout.draw(this) }

    private fun text(
        value: String,
        size: Float,
        color: Int,
        lines: Int = 1,
        typeface: Typeface = Typeface.DEFAULT,
        width: Int = CONTENT,
    ): StaticLayout {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size
            this.color = color
            this.typeface = typeface
        }
        return StaticLayout.Builder.obtain(value, 0, value.length, paint, width)
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .setLineSpacing(LINE_EXTRA, 1f)
            .build()
    }

    internal companion object {
        const val WIDTH = 1080
        const val FRAME = 42
        const val PAD = 60
        const val CONTENT = WIDTH - 2 * (FRAME + PAD)
        const val AVATAR = 132
        private const val GAP = 42
        private const val INSET = 30
        private const val QR = 216
        private const val BAR = 18
        private const val BAR_GAP = 12
        private const val SHARE_WIDTH = 150
        private const val BODY_LINES = 16
        private const val SPOILER_LINES = 4
        private const val NAME_SIZE = 48f
        private const val BODY_SIZE = 48f
        private const val SMALL_SIZE = 39f
        private const val LINE_EXTRA = 9f
        private const val PAPER_RADIUS = 66f
        private const val PICTURE_RADIUS = 36f
        private const val MIN_ASPECT = 0.5
        private const val MAX_PICTURE = 1080.0
        private const val INK = 0xFF1C1C1F.toInt()
        private const val QUIET = 0xFF616166.toInt()
        private const val PAPER = 0xFFFEFDFA.toInt()
        private const val TRACK = 0xFFE6E4E0.toInt()
    }
}

private fun Canvas.drawQr(matrix: BitMatrix, left: Float, size: Int, color: Int) {
    val module = size / matrix.width
    val start = left + (size - module * matrix.width) / 2
    val dark = Path()
    for (cell in 0 until matrix.width * matrix.height) {
        val x = cell % matrix.width
        val y = cell / matrix.width
        if (matrix[x, y]) {
            val l = start + x * module
            val t = (y * module).toFloat()
            dark.addRect(l, t, l + module, t + module, Path.Direction.CW)
        }
    }
    drawPath(dark, fill(color))
}

private fun Canvas.drawCropped(bitmap: Bitmap, into: RectF, radius: Float) {
    val scale = max(into.width() / bitmap.width, into.height() / bitmap.height)
    val placed = Matrix().apply {
        setScale(scale, scale)
        postTranslate(
            into.left + (into.width() - bitmap.width * scale) / 2,
            into.top + (into.height() - bitmap.height * scale) / 2,
        )
    }
    val shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(placed) }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
    drawRoundRect(into, radius, radius, paint)
}

private fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

private const val KEPT = 5
