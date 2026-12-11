package com.mrpc.lumora

import android.os.Handler
import android.os.Looper
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Our own QR scanner (CameraX + ZXing). It does not need Google Play services, so it also works on phones
 * without them (many Chinese-ROM / Huawei phones), where the Google scanner module is simply not available.
 */
@Composable
fun QrScannerDialog(onResult: (String) -> Unit, onError: () -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, dismissOnClickOutside = false)) {
        QrScannerView(onResult, onError, onClose)
    }
}

@Composable
private fun QrScannerView(onResult: (String) -> Unit, onError: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val owner = ctx as? LifecycleOwner
    val exec = remember { Executors.newSingleThreadExecutor() }
    val done = remember { AtomicBoolean(false) }
    val provider = remember { arrayOfNulls<ProcessCameraProvider>(1) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val onRes by rememberUpdatedState(onResult)
    val onErr by rememberUpdatedState(onError)
    DisposableEffect(Unit) {
        onDispose {
            done.set(true)
            try { provider[0]?.unbindAll() } catch (e: Exception) {}
            exec.shutdown()
        }
    }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                val pv = PreviewView(c).apply {
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                }
                if (owner == null) { main.post { onErr() } }
                else {
                    val fut = ProcessCameraProvider.getInstance(c)
                    fut.addListener({
                        try {
                            val prov = fut.get(); provider[0] = prov
                            val preview = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                            val ana = ImageAnalysis.Builder().setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST).build()
                            val reader = MultiFormatReader().apply {
                                setHints(mapOf(DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE), DecodeHintType.TRY_HARDER to true))
                            }
                            ana.setAnalyzer(exec, ImageAnalysis.Analyzer { img ->
                                try {
                                    if (!done.get()) {
                                        val text = decodeQr(reader, img)
                                        if (text != null && done.compareAndSet(false, true)) main.post { onRes(text) }
                                    }
                                } finally { img.close() }
                            })
                            prov.unbindAll()
                            prov.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, ana)
                        } catch (e: Exception) { main.post { onErr() } }
                    }, ContextCompat.getMainExecutor(c))
                }
                pv
            }
        )
        // aiming frame + hint
        Box(Modifier.align(Alignment.Center).size(250.dp).border(3.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(24.dp)))
        Text(
            str(R.string.scan_hint), Modifier.align(Alignment.BottomCenter).padding(32.dp).background(Color(0x99000000), RoundedCornerShape(14.dp)).padding(12.dp),
            color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center
        )
        IconButton(onClose, Modifier.align(Alignment.TopStart).padding(12.dp).background(Color(0x66000000), RoundedCornerShape(50))) {
            Icon(Icons.Rounded.Close, str(R.string.close), tint = Color.White)
        }
    }
}

private fun decodeQr(reader: MultiFormatReader, img: ImageProxy): String? {
    return try {
        val plane = img.planes[0]
        val buf = plane.buffer
        val data = ByteArray(buf.remaining()); buf.get(data)
        val w = img.width; val h = img.height; val stride = plane.rowStride
        val lum = if (stride == w) data else ByteArray(w * h).also { out ->
            for (y in 0 until h) {
                val from = y * stride
                if (from + w <= data.size) System.arraycopy(data, from, out, y * w, w)
            }
        }
        val src = PlanarYUVLuminanceSource(lum, w, h, 0, 0, w, h, false)
        reader.decodeWithState(BinaryBitmap(HybridBinarizer(src))).text
    } catch (e: Exception) { null } finally { reader.reset() }
}
