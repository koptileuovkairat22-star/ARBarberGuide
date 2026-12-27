package com.arbarber.guide

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color as AColor
import android.graphics.Matrix
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

private class Frame(val image: Bitmap, val marks: List<Offset>)

class MainActivity : ComponentActivity() {
    private var frame by mutableStateOf<Frame?>(null)
    @Volatile private var target: FloatArray? = null
    private val worker = Executors.newSingleThreadExecutor()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { App() } }
    }

    override fun onDestroy() {
        super.onDestroy()
        worker.shutdown()
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val analysis = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .build()
            analysis.setAnalyzer(worker) { proxy ->
                val raw = proxy.toBitmap()
                val turn = Matrix().apply { postRotate(proxy.imageInfo.rotationDegrees.toFloat()) }
                val image = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, turn, true)
                proxy.close()
                frame = Frame(image, findMarks(image))
            }
            val provider = future.get()
            provider.unbindAll()
            provider.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, analysis)
        }, mainExecutor)
    }

    // Ищем два самых больших пятна выбранного цвета
    private fun findMarks(image: Bitmap): List<Offset> {
        val ref = target ?: return emptyList()
        val step = 4
        val w = image.width / step
        val h = image.height / step
        val hsv = FloatArray(3)
        val hit = BooleanArray(w * h) { i ->
            AColor.colorToHSV(image.getPixel(i % w * step, i / w * step), hsv)
            val d = abs(hsv[0] - ref[0])
            min(d, 360 - d) < 14 && hsv[1] > maxOf(0.4f, ref[1] * 0.6f) && hsv[2] > 0.25f
        }
        val blobs = mutableListOf<Pair<Int, Offset>>()
        val stack = ArrayDeque<Int>()
        for (start in hit.indices) {
            if (!hit[start]) continue
            hit[start] = false
            stack.add(start)
            var n = 0
            var sx = 0f
            var sy = 0f
            while (stack.isNotEmpty()) {
                val i = stack.removeLast()
                val x = i % w
                val y = i / w
                n++
                sx += x
                sy += y
                for (j in intArrayOf(
                    if (x > 0) i - 1 else -1, if (x < w - 1) i + 1 else -1, i - w, i + w
                )) if (j >= 0 && j < hit.size && hit[j]) {
                    hit[j] = false
                    stack.add(j)
                }
            }
            if (n >= 6) blobs.add(n to Offset(sx / n * step, sy / n * step))
        }
        val best = blobs.sortedByDescending { it.first }.take(2)
        if (best.size < 2 || best[1].first < best[0].first / 4) return emptyList()
        return best.map { it.second }.sortedBy { it.x }
    }

    @Composable
    private fun App() {
        var granted by remember {
            mutableStateOf(checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
        if (granted) {
            LaunchedEffect(Unit) { startCamera() }
            GuideScreen()
        } else Box(Modifier.fillMaxSize(), Alignment.Center) {
            Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text("Разрешить камеру") }
        }
    }

    @Composable
    private fun GuideScreen() {
        var height by remember { mutableFloatStateOf(0f) }
        var curve by remember { mutableFloatStateOf(0f) }
        var hint by remember { mutableStateOf("Нажмите на одну из двух меток") }

        Column(Modifier.fillMaxSize().background(Color.Black).systemBarsPadding()) {
            Canvas(Modifier.weight(1f).fillMaxWidth().pointerInput(Unit) {
                detectTapGestures { tap ->
                    val img = frame?.image ?: return@detectTapGestures
                    val s = min(size.width.toFloat() / img.width, size.height.toFloat() / img.height)
                    val x = ((tap.x - (size.width - img.width * s) / 2) / s).toInt()
                    val y = ((tap.y - (size.height - img.height * s) / 2) / s).toInt()
                    if (x in 0 until img.width && y in 0 until img.height) {
                        val hsv = FloatArray(3)
                        AColor.colorToHSV(img.getPixel(x, y), hsv)
                        if (hsv[1] < 0.5f || hsv[2] < 0.3f) {
                            hint = "Цвет слишком бледный или тёмный"
                        } else {
                            target = hsv
                            hint = "Цвет выбран"
                        }
                    }
                }
            }) {
                val f = frame ?: return@Canvas
                val s = min(size.width / f.image.width, size.height / f.image.height)
                val origin = Offset((size.width - f.image.width * s) / 2, (size.height - f.image.height * s) / 2)
                drawImage(
                    f.image.asImageBitmap(),
                    dstOffset = IntOffset(origin.x.toInt(), origin.y.toInt()),
                    dstSize = IntSize((f.image.width * s).toInt(), (f.image.height * s).toInt())
                )
                if (f.marks.size < 2) return@Canvas
                val a = origin + f.marks[0] * s
                val b = origin + f.marks[1] * s
                val d = b - a
                val len = hypot(d.x, d.y)
                if (len < 1f) return@Canvas
                val down = Offset(-d.y / len, d.x / len)
                val p0 = a + down * (height * len)
                val p2 = b + down * (height * len)
                val p1 = (p0 + p2) / 2f + down * (curve * len)
                val path = Path().apply {
                    moveTo(p0.x, p0.y)
                    quadraticTo(p1.x, p1.y, p2.x, p2.y)
                }
                drawPath(path, Color(0x9900E5FF), style = Stroke(5.dp.toPx()))
                drawCircle(Color.Yellow, 7.dp.toPx(), a, style = Stroke(2.dp.toPx()))
                drawCircle(Color.Yellow, 7.dp.toPx(), b, style = Stroke(2.dp.toPx()))
            }
            Column(Modifier.padding(16.dp)) {
                val lost = target != null && (frame?.marks?.size ?: 0) < 2
                Text(if (lost) "Метки потеряны: нужны две в кадре" else hint, color = Color.Yellow)
                Text("Смещение", color = Color.White)
                Slider(height, { height = it }, valueRange = -1f..1f)
                Text("Изгиб", color = Color.White)
                Slider(curve, { curve = it }, valueRange = -1f..1f)
            }
        }
    }
}
