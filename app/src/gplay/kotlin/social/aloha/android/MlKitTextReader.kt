// SPDX-FileCopyrightText: 2026 Aloha Social contributors
// SPDX-License-Identifier: MIT

package social.aloha.android

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import com.google.mlkit.common.MlKitException
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.tasks.await
import social.aloha.core.intelligence.TextReader
import social.aloha.core.model.LogArea
import timber.log.Timber

/** ML Kit's text recognition with the model the app carries: the picture and its text stay on the device. */
@Singleton
internal class MlKitTextReader @Inject constructor(@ApplicationContext private val context: Context) : TextReader {
    private val client by lazy {
        MlKitStart.ensure(context)
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    override val available: Boolean = Build.SUPPORTED_ABIS.firstOrNull() != UNBUNDLED_ABI

    override suspend fun read(picture: Bitmap): String? = try {
        client.process(InputImage.fromBitmap(picture, 0)).await().textBlocks.joinToString("\n\n") { it.text }
    } catch (e: MlKitException) {
        Timber.tag(LogArea.App.name).w("Text in a picture not read: %d", e.errorCode)
        null
    }
}

/** The processor the app leaves ML Kit’s reader out for. */
private const val UNBUNDLED_ABI = "x86"
