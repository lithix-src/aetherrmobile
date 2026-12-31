package aetherrf.app.ui

import android.content.Context
import android.view.ViewGroup.LayoutParams
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors

/** Shows the camera and reads codes on the phone itself. No picture is kept or sent. */
@Composable
fun Scanner(modifier: Modifier, found: (String) -> Unit) {
    val context = LocalContext.current
    val owner = LocalLifecycleOwner.current
    val tell by rememberUpdatedState(found)
    val camera = remember { controller(context) }
    DisposableEffect(camera, owner) {
        val thread = Executors.newSingleThreadExecutor()
        var last = ""
        camera.setImageAnalysisAnalyzer(thread) { image ->
            image.use(CodeReader::read)?.let { text -> context.mainExecutor.execute { if (text != last) { last = text; tell(text) } } }
        }
        camera.bindToLifecycle(owner)
        onDispose {
            camera.clearImageAnalysisAnalyzer()
            camera.unbind()
            thread.shutdown()
        }
    }
    Box(modifier.semantics { contentDescription = "The camera, looking for the code" }.drawWithContent {
        drawContent()
        val side = size.minDimension * .66f
        drawRoundRect(Ink.lime, Offset((size.width - side) / 2, (size.height - side) / 2), Size(side, side), CornerRadius(12.dp.toPx()), Stroke(3.dp.toPx()))
    }) {
        AndroidView({ PreviewView(it).apply { layoutParams = LayoutParams(MATCH_PARENT, MATCH_PARENT); controller = camera; implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }, Modifier.matchParentSize())
    }
}

private fun controller(context: Context) = LifecycleCameraController(context).apply {
    cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
    setEnabledUseCases(CameraController.IMAGE_ANALYSIS)
    imageAnalysisBackpressureStrategy = ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST
}

/** Finds a QR code in a picture. The station prints light on dark or dark on light, so it tries both. */
object CodeReader {
    private val reader = MultiFormatReader().apply { setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true)) }

    fun read(image: ImageProxy): String? {
        val plane = image.planes[0]
        val bytes = ByteArray(plane.buffer.remaining()).also(plane.buffer::get)
        return read(bytes, plane.rowStride, image.width, image.height)
    }

    fun read(gray: ByteArray, rowStride: Int, width: Int, height: Int): String? {
        // The last row of a picture may be shorter than the others.
        val whole = if (gray.size >= rowStride * height) gray else gray.copyOf(rowStride * height)
        val source = PlanarYUVLuminanceSource(whole, rowStride, height, 0, 0, width, height, false)
        return decode(source) ?: decode(source.invert())
    }

    private fun decode(source: LuminanceSource): String? = try {
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(source))).text
    } catch (_: ReaderException) {
        null
    } finally {
        reader.reset()
    }
}
