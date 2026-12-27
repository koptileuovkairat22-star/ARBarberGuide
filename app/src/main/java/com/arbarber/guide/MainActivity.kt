package com.arbarber.guide

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme(colorScheme = darkColorScheme()) { App() } }
    }

    @Composable
    private fun App() {
        var granted by remember {
            mutableStateOf(checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
        }
        val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
        if (granted) GuideScreen() else Box(Modifier.fillMaxSize(), Alignment.Center) {
            Button(onClick = { ask.launch(Manifest.permission.CAMERA) }) { Text("Разрешить камеру") }
        }
    }

    @Composable
    private fun GuideScreen() {
        val camera = remember { LifecycleCameraController(this).also { it.bindToLifecycle(this) } }
        var height by remember { mutableFloatStateOf(0.5f) }
        var curve by remember { mutableFloatStateOf(0f) }

        Box(Modifier.fillMaxSize()) {
            AndroidView(
                factory = { PreviewView(it).apply { controller = camera } },
                modifier = Modifier.fillMaxSize()
            )
            Canvas(Modifier.fillMaxSize()) {
                val y = size.height * height
                val bend = size.height * 0.15f * curve
                val path = Path().apply {
                    moveTo(0f, y)
                    quadraticTo(size.width / 2, y + bend * 2, size.width, y)
                }
                drawPath(path, Color(0x9900E5FF), style = Stroke(6.dp.toPx()))
                // засечки лежат на самой кривой
                for (i in 1..9) {
                    val t = i / 10f
                    val x = size.width * t
                    val py = y + 4 * t * (1 - t) * bend
                    drawLine(Color.White, Offset(x, py - 8.dp.toPx()), Offset(x, py + 8.dp.toPx()), 2.dp.toPx())
                }
            }
            Column(
                Modifier.align(Alignment.BottomCenter).background(Color(0xB0000000))
                    .navigationBarsPadding().padding(16.dp)
            ) {
                Text("Прототип: линия не привязана к голове", color = Color.Yellow)
                Text("Высота", color = Color.White)
                Slider(height, { height = it }, valueRange = 0.15f..0.7f)
                Text("Изгиб", color = Color.White)
                Slider(curve, { curve = it }, valueRange = -1f..1f)
            }
        }
    }
}
