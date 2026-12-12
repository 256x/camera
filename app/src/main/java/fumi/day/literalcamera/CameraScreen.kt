package fumi.day.literalcamera

import android.content.Context
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.media.MediaActionSound
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.View
import android.widget.Toast
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.lifecycle.awaitInstance
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.runtime.produceState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.Image
import android.util.Size
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FilterBAndW
import androidx.compose.material.icons.filled.FlashAuto
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.GridOff
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.launch
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** 4:3固定の解像度プリセット。size=nullは端末の最大。 */
private data class ResPreset(val label: String, val size: android.util.Size?)

private val ResPresets = listOf(
    ResPreset("Max", null),
    ResPreset("8MP (3264×2448)", android.util.Size(3264, 2448)),
    ResPreset("5MP (2592×1944)", android.util.Size(2592, 1944)),
    ResPreset("2MP (1600×1200)", android.util.Size(1600, 1200)),
)

private fun captureResolutionSelector(preset: ResPreset): ResolutionSelector =
    ResolutionSelector.Builder()
        .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
        .setResolutionStrategy(
            preset.size?.let {
                ResolutionStrategy(it, ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER)
            } ?: ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY
        )
        .build()

@Composable
fun CameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val settings = remember { Settings(context) }

    var mono by remember { mutableStateOf(settings.mono) }
    var grid by remember { mutableStateOf(settings.grid) }
    var sound by remember { mutableStateOf(settings.shutterSound) }
    var flash by remember { mutableIntStateOf(settings.flashMode) }

    var showInfo by remember { mutableStateOf(false) }
    var resIndex by remember { mutableIntStateOf(settings.resolution.coerceIn(ResPresets.indices)) }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var evIndex by remember { mutableFloatStateOf(0f) }
    var busy by remember { mutableStateOf(false) }
    var focusPoint by remember { mutableStateOf<Offset?>(null) }

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val imageCapture = remember(resIndex) {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
            .setJpegQuality(PhotoSaver.JPEG_QUALITY)
            .setResolutionSelector(captureResolutionSelector(ResPresets[resIndex]))
            .build()
    }
    val scope = rememberCoroutineScope()
    val shutterScale = remember { Animatable(1f) }
    val ioExecutor = remember { Executors.newSingleThreadExecutor() }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }
    val actionSound = remember { MediaActionSound().apply { load(MediaActionSound.SHUTTER_CLICK) } }

    // 重力センサーから撮影写真の回転を更新(UIは縦固定)。
    // OrientationEventListenerは端末を下向きに傾けるとUNKNOWNを返し直前値に固定されるため、
    // 重力のX/Y成分から直接判定する。境界付近のばたつきはヒステリシスで抑える。
    DisposableEffect(imageCapture) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_GRAVITY)
            ?: sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        // 現在の向き(端末の回転角 0/90/180/270)
        var current = 0
        val listener = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val x = e.values[0]
                val y = e.values[1]
                // ほぼ水平(X/Yが小さい)は向きが決まらないので無視
                if (x * x + y * y < 2.25f) return
                val angle = Math.toDegrees(kotlin.math.atan2(-y.toDouble(), -x.toDouble()))
                val o = ((90 - angle.roundToInt()) % 360 + 360) % 360
                val d = (o - current + 540) % 360 - 180
                if (kotlin.math.abs(d) < 60) return
                current = ((o + 45) / 90 % 4) * 90
                imageCapture.targetRotation = when (current) {
                    90 -> Surface.ROTATION_270
                    180 -> Surface.ROTATION_180
                    270 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        if (sensor != null) sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
        onDispose { sm.unregisterListener(listener) }
    }
    DisposableEffect(Unit) {
        onDispose {
            ioExecutor.shutdown()
            actionSound.release()
        }
    }

    // バインド(レンズ切替時に再実行)
    LaunchedEffect(imageCapture) {
        val provider = ProcessCameraProvider.awaitInstance(context)
        val preview = Preview.Builder()
            .setResolutionSelector(
                ResolutionSelector.Builder()
                    .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                    .build()
            )
            .build()
            .also { it.surfaceProvider = previewView.surfaceProvider }
        provider.unbindAll()
        camera = provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageCapture)
        evIndex = 0f
    }

    val hasFlash = camera?.cameraInfo?.hasFlashUnit() == true
    LaunchedEffect(flash, hasFlash, imageCapture) {
        imageCapture.flashMode = if (hasFlash) flash else ImageCapture.FLASH_MODE_OFF
    }

    // モノクロはプレビューにもグレースケールを掛ける
    LaunchedEffect(mono) {
        val paint = if (mono) {
            Paint().apply {
                colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
            }
        } else null
        previewView.setLayerType(if (mono) View.LAYER_TYPE_HARDWARE else View.LAYER_TYPE_NONE, paint)
    }

    // EV適用: カメラ起動前や他操作で取りこぼしても、値が変わる/カメラが準備できるたびに再適用+リトライ
    val evInt = evIndex.roundToInt()
    LaunchedEffect(camera, evInt) {
        val cam = camera ?: return@LaunchedEffect
        repeat(5) {
            val ok = try {
                cam.cameraControl.setExposureCompensationIndex(evInt).await()
                true
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                false
            }
            if (ok) return@LaunchedEffect
            kotlinx.coroutines.delay(300)
        }
    }

    LaunchedEffect(focusPoint) {
        if (focusPoint != null) {
            kotlinx.coroutines.delay(1200)
            focusPoint = null
        }
    }

    val evRange = camera?.cameraInfo?.exposureState?.exposureCompensationRange
    val evStep = camera?.cameraInfo?.exposureState?.exposureCompensationStep?.toFloat() ?: 0f

    // 最後に撮った1枚(再起動後も保持)。自アプリが作成したURIなので読み取り権限なしでサムネを取れる。
    var lastUri by remember { mutableStateOf(settings.lastPhoto?.let(Uri::parse)) }
    val lastThumb by produceState<ImageBitmap?>(null, lastUri) {
        val uri = lastUri
        value = if (uri == null) null else withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.loadThumbnail(uri, Size(192, 192), null).asImageBitmap()
            }.getOrNull()
        }
    }

    fun shoot() {
        if (busy) return
        busy = true
        // 撮影フィードバック: プレビューが一瞬縮んで戻る(音OFFでも視覚で分かる)
        scope.launch {
            shutterScale.animateTo(0.95f, tween(70))
            shutterScale.animateTo(1f, tween(120))
        }
        if (sound) actionSound.play(MediaActionSound.SHUTTER_CLICK)
        val resolver = context.contentResolver
        if (mono) {
            imageCapture.takePicture(ioExecutor, object : ImageCapture.OnImageCapturedCallback() {
                override fun onCaptureSuccess(image: ImageProxy) {
                    try {
                        val saved = PhotoSaver.saveMono(context, image)
                        mainExecutor.execute { lastUri = saved; settings.lastPhoto = saved.toString(); busy = false }
                    } catch (e: Exception) {
                        mainExecutor.execute { busy = false; toast(context, "Save failed: ${e.message}") }
                    }
                }

                override fun onError(e: ImageCaptureException) {
                    mainExecutor.execute { busy = false; toast(context, "Capture failed: ${e.message}") }
                }
            })
        } else {
            imageCapture.takePicture(
                PhotoSaver.colorOutput(resolver),
                mainExecutor,
                object : ImageCapture.OnImageSavedCallback {
                    override fun onImageSaved(r: ImageCapture.OutputFileResults) { lastUri = r.savedUri; settings.lastPhoto = r.savedUri?.toString(); busy = false }
                    override fun onError(e: ImageCaptureException) {
                        busy = false
                        toast(context, "Capture failed: ${e.message}")
                    }
                },
            )
        }
    }

    if (showInfo) {
        InfoDialog(context, resIndex, { resIndex = it; settings.resolution = it }) { showInfo = false }
    }

    Column(
        Modifier.fillMaxSize().background(Color.Black).statusBarsPadding().navigationBarsPadding(),
    ) {
        // 上部: トグル群
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            if (hasFlash) {
                Toggle(
                    when (flash) {
                        ImageCapture.FLASH_MODE_ON -> Icons.Filled.FlashOn
                        ImageCapture.FLASH_MODE_AUTO -> Icons.Filled.FlashAuto
                        else -> Icons.Filled.FlashOff
                    },
                    "Flash",
                    flash != ImageCapture.FLASH_MODE_OFF,
                ) {
                    flash = when (flash) {
                        ImageCapture.FLASH_MODE_OFF -> ImageCapture.FLASH_MODE_AUTO
                        ImageCapture.FLASH_MODE_AUTO -> ImageCapture.FLASH_MODE_ON
                        else -> ImageCapture.FLASH_MODE_OFF
                    }
                    settings.flashMode = flash
                }
            }
            Toggle(if (grid) Icons.Filled.GridOn else Icons.Filled.GridOff, "Grid", grid) { grid = !grid; settings.grid = grid }
            Toggle(Icons.Filled.FilterBAndW, "Monochrome", mono) { mono = !mono; settings.mono = mono }
            Toggle(if (sound) Icons.Filled.VolumeUp else Icons.Filled.VolumeOff, "Shutter sound", sound) { sound = !sound; settings.shutterSound = sound }
            Toggle(Icons.Filled.Settings, "Settings", true) { showInfo = true }
        }

        // プレビュー(4:3)
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(3f / 4f)
                .graphicsLayer { scaleX = shutterScale.value; scaleY = shutterScale.value },
        ) {
            AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
            if (grid) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Color.White.copy(alpha = 0.5f)
                    for (i in 1..2) {
                        val x = size.width * i / 3
                        val y = size.height * i / 3
                        drawLine(c, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                        drawLine(c, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
                    }
                }
            }
            // タップフォーカス
            Box(
                Modifier.fillMaxSize().pointerInput(camera) {
                    detectTapGestures { pos ->
                        val cam = camera ?: return@detectTapGestures
                        val point = previewView.meteringPointFactory.createPoint(pos.x, pos.y)
                        cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
                        focusPoint = pos
                    }
                },
            )
            focusPoint?.let { p ->
                val half = with(LocalDensity.current) { 32.dp.roundToPx() }
                Box(
                    Modifier
                        .offset { IntOffset(p.x.roundToInt() - half, p.y.roundToInt() - half) }
                        .size(64.dp)
                        .border(1.5.dp, Color.White, CircleShape),
                )
            }
        }

        // 露出補正
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp)) {
            if (evRange != null && evRange.upper > evRange.lower) {
                val ev = evIndex.roundToInt() * evStep
                Text(
                    "EV " + (if (ev > 0) "+" else "") + "%.1f".format(ev),
                    color = if (evIndex.roundToInt() == 0) Color.White.copy(alpha = 0.6f) else Color.White,
                    fontSize = 12.sp,
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
                Slider(
                    value = evIndex,
                    onValueChange = { evIndex = it },
                    valueRange = evRange.lower.toFloat()..evRange.upper.toFloat(),
                    steps = (evRange.upper - evRange.lower - 1).coerceAtLeast(0),
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = Color.White.copy(alpha = 0.7f),
                        inactiveTrackColor = Color.White.copy(alpha = 0.25f),
                        activeTickColor = Color.Transparent,
                        inactiveTickColor = Color.Transparent,
                    ),
                )
            }
        }

        // シャッター+レンズ切替
        Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(76.dp)
                    .border(4.dp, Color.White, CircleShape)
                    .padding(7.dp)
                    .clip(CircleShape)
                    .background(if (busy) Color.Gray else Color.White)
                    .clickable(enabled = !busy) { shoot() },
            )
            // 兄弟アプリ LiteralGallery を開く(最新の写真が先頭に出る)。未インストールなら非表示。
            val galleryIntent = remember {
                context.packageManager.getLaunchIntentForPackage(GALLERY_PACKAGE)
            }
            if (galleryIntent != null) {
                val open = Modifier
                    .align(Alignment.CenterStart)
                    .padding(start = 40.dp)
                val thumb = lastThumb
                if (thumb != null) {
                    Image(
                        thumb,
                        contentDescription = "Open gallery",
                        contentScale = ContentScale.Crop,
                        modifier = open
                            .size(48.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .border(1.dp, Color.White.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                            .clickable { context.startActivity(galleryIntent) },
                    )
                } else {
                    Icon(
                        Icons.Filled.PhotoLibrary,
                        contentDescription = "Open gallery",
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = open
                            .clip(CircleShape)
                            .clickable { context.startActivity(galleryIntent) }
                            .padding(10.dp)
                            .size(28.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun Toggle(icon: ImageVector, desc: String, on: Boolean, onClick: () -> Unit) {
    Icon(
        icon,
        contentDescription = desc,
        tint = if (on) Color.White else Color.White.copy(alpha = 0.35f),
        modifier = Modifier.clip(CircleShape).clickable(onClick = onClick).padding(10.dp).size(24.dp),
    )
}

private const val GALLERY_PACKAGE = "fumi.day.literalgallery"

private fun toast(context: Context, msg: String) =
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

private suspend fun <T> com.google.common.util.concurrent.ListenableFuture<T>.await(): T =
    kotlinx.coroutines.suspendCancellableCoroutine { cont ->
        addListener({
            try {
                cont.resumeWith(Result.success(get()))
            } catch (e: Exception) {
                cont.resumeWith(Result.failure(e.cause ?: e))
            }
        }, Runnable::run)
        cont.invokeOnCancellation { cancel(false) }
    }

@Composable
private fun InfoDialog(context: Context, resIndex: Int, onResolution: (Int) -> Unit, onDismiss: () -> Unit) {
    val pi = remember { context.packageManager.getPackageInfo(context.packageName, 0) }
    val version = "${pi.versionName} (${pi.longVersionCode})"
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) { Text("OK") }
        },
        title = { Text("Literal Camera") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Resolution (4:3)", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                ResPresets.forEachIndexed { i, preset ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onResolution(i) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        androidx.compose.material3.RadioButton(selected = i == resIndex, onClick = { onResolution(i) })
                        Text(preset.label, fontSize = 15.sp)
                    }
                }
                Column(Modifier.padding(top = 4.dp)) {
                    Text("Version", fontSize = 12.sp, color = Color.White.copy(alpha = 0.6f))
                    Text(version, fontSize = 15.sp)
                }
            }
        },
    )
}
