package za.co.houtenhuiz.routemeshort.data

import android.content.Context
import android.net.Uri
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull
import za.co.houtenhuiz.routemeshort.core.SlipReader
import java.io.File

/** Reads a photographed slip on the phone itself; nothing is sent anywhere. */
object SlipScan {
    suspend fun read(c: Context, photo: File): SlipReader.Slip? = lines(c, photo)?.let { SlipReader.read(it) }

    /** The text of a photo, one line per printed line, columns joined. */
    suspend fun lines(c: Context, photo: File): List<String>? = runCatching {
        val client = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        try {
            val t = withTimeoutOrNull(20_000) { client.process(InputImage.fromFilePath(c, Uri.fromFile(photo))).await() } ?: return null
            val words = t.textBlocks.flatMap { it.lines }.mapNotNull { l -> l.boundingBox?.let { SlipReader.Word(l.text, it.left, it.top, it.bottom) } }
            if (words.isEmpty()) null else SlipReader.rows(words)
        } finally { client.close() }
    }.onFailure { android.util.Log.w("Slip", "$it") }.getOrNull()
}
