package com.padesco.downloader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.chaquo.python.Python
import com.chaquo.python.android.AndroidPlatform
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val Navy = Color(0xFF0A1330)
private val Blue = Color(0xFF1F4FE0)
private val Sky = Color(0xFF8FB3FF)

class ProgressBridge(private val action: (Double) -> Unit) {
    fun onProgress(percent: Double) {
        action(percent)
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!Python.isStarted()) {
            Python.start(AndroidPlatform(this))
        }
        val base = getExternalFilesDir(null) ?: filesDir
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Blue, background = Navy, surface = Navy)) {
                Surface(modifier = Modifier.fillMaxSize(), color = Navy) {
                    Screen(base)
                }
            }
        }
    }
}

private fun engine() = Python.getInstance().getModule("engine")

@Composable
fun Screen(baseFolder: File) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var title by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var percent by remember { mutableStateOf(0f) }
    var busy by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("PADESCO Downloader", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Prototype du moteur", color = Sky)
        OutlinedTextField(
            value = url,
            onValueChange = { url = it },
            label = { Text("Lien") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                enabled = !busy && url.isNotBlank(),
                onClick = {
                    val link = url.trim()
                    scope.launch {
                        busy = true
                        percent = 0f
                        status = "Analyse en cours..."
                        try {
                            val raw = withContext(Dispatchers.IO) {
                                engine().callAttr("analyze", link).toString()
                            }
                            val data = JSONObject(raw)
                            title = data.getString("title")
                            val heights = data.getJSONArray("qualities")
                            val list = (0 until heights.length()).joinToString(", ") { "${heights.getInt(it)}p" }
                            status = "${data.optString("platform")} · qualités : ${if (list.isEmpty()) "aucune" else list}"
                        } catch (e: Exception) {
                            status = "Échec de l'analyse : ${e.message}"
                        } finally {
                            busy = false
                        }
                    }
                }
            ) {
                Text("Analyser")
            }
            Button(
                enabled = !busy && url.isNotBlank(),
                onClick = {
                    val link = url.trim()
                    val folder = File(baseFolder, "Audios").apply { mkdirs() }
                    scope.launch {
                        busy = true
                        percent = 0f
                        status = "Téléchargement..."
                        try {
                            val bridge = ProgressBridge { percent = it.toFloat() }
                            val path = withContext(Dispatchers.IO) {
                                engine().callAttr("download_audio", link, folder.absolutePath, bridge).toString()
                            }
                            percent = 100f
                            status = "Terminé : $path"
                        } catch (e: Exception) {
                            status = "Échec du téléchargement : ${e.message}"
                        } finally {
                            busy = false
                        }
                    }
                }
            ) {
                Text("Télécharger l'audio")
            }
        }
        if (title.isNotEmpty()) {
            Text(title, color = Color.White, fontWeight = FontWeight.Bold)
        }
        if (busy || percent > 0f) {
            LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
        }
        Text(status, color = Sky)
    }
}
