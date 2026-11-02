package com.pos.tax.reconciliation.ui.feature.products.scanner.components

import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pos.tax.reconciliation.core.hardware.camera.BarcodeAnalyzer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
internal fun CameraPreview(
    paused: Boolean,
    onBarcode: (String) -> Unit,
    formats: IntArray = com.pos.tax.reconciliation.core.hardware.camera.DEFAULT_BARCODE_FORMATS,
    torchOn: Boolean = false,
    onTorchAvailable: (Boolean) -> Unit = {},
    onCameraError: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val latestOnBarcode by androidx.compose.runtime.rememberUpdatedState(onBarcode)
    // Cờ chặn: sau khi nhận một mã thì bỏ qua các khung hình tiếp theo cho tới khi màn cho phép quét lại.
    val gate = remember { AtomicBoolean(false) }
    val camera = remember { androidx.compose.runtime.mutableStateOf<androidx.camera.core.Camera?>(null) }
    val latestTorchAvailable by androidx.compose.runtime.rememberUpdatedState(onTorchAvailable)
    val latestError by androidx.compose.runtime.rememberUpdatedState(onCameraError)
    LaunchedEffect(torchOn, camera.value) { camera.value?.let { runCatching { it.cameraControl.enableTorch(torchOn) } } }
    LaunchedEffect(paused) { if (!paused) gate.set(false) }

    DisposableEffect(lifecycleOwner) {
        val future = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            val provider = future.get()
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also { a ->
                    a.setAnalyzer(executor, BarcodeAnalyzer(formats) { code ->
                        if (gate.compareAndSet(false, true)) {
                            previewView.post { latestOnBarcode(code) }
                        }
                    })
                }
            runCatching {
                provider.unbindAll()
                val bound = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                camera.value = bound
                latestTorchAvailable(bound.cameraInfo.hasFlashUnit())
            }.onFailure { latestError() }
        }
        future.addListener(listener, ContextCompat.getMainExecutor(context))
        onDispose {
            runCatching { future.get().unbindAll() }
            executor.shutdown()
        }
    }
    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}
