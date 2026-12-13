package com.padesco.downloader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.runtime.remember
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.delay

class QuietJob(val link: String, first: String) {
    var title by mutableStateOf(first)
    var state by mutableStateOf("run")
    var message by mutableStateOf("")
    var start: (() -> Unit)? = null
    var choose: (() -> Unit)? = null
    var task: kotlinx.coroutines.Job? = null
}

object Quiet {
    val jobs = mutableStateListOf<QuietJob>()
    var analyze: (String, String) -> Unit = { _, _ -> }
    var openDownloads: () -> Unit = {}
    var note by mutableStateOf("")
    var noteTick by mutableStateOf(0)

    fun say(text: String) {
        note = text
        noteTick += 1
    }
}

@Composable
fun QuietHost() {
    val ready = Quiet.jobs.firstOrNull { it.state == "ready" }
    Box(Modifier.fillMaxSize()) {
        Column(
            Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 8.dp, start = 12.dp, end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Quiet.jobs.toList().filter { it.state != "ready" }.forEach { job ->
                key(job) {
                    LaunchedEffect(job.state) {
                        if (job.state == "error") {
                            delay(6000)
                            Quiet.jobs.remove(job)
                        }
                    }
                    Row(
                        Modifier.clip(RoundedCornerShape(22.dp)).background(NavyLight).padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (job.state == "run") CircularProgressIndicator(Modifier.size(16.dp), color = Sky, strokeWidth = 2.dp)
                        Text(
                            if (job.state == "run") "Analyse : " + job.title else job.message,
                            color = Color.White,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 260.dp)
                        )
                        Icon(
                            Ic.close,
                            contentDescription = "Annuler",
                            tint = Color.White,
                            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(16.dp)).clickable {
                                job.task?.cancel()
                                Quiet.jobs.remove(job)
                            }.padding(7.dp)
                        )
                    }
                }
            }
        }
    }
    var last by remember { mutableStateOf("") }
    if (Quiet.note.isNotEmpty()) last = Quiet.note
    LaunchedEffect(Quiet.noteTick) {
        if (Quiet.note.isNotEmpty()) {
            delay(4500)
            Quiet.note = ""
        }
    }
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(
            visible = Quiet.note.isNotEmpty(),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp, start = 16.dp, end = 16.dp)
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(24.dp)).background(NavyLight).clickable {
                    Quiet.note = ""
                    Quiet.openDownloads()
                }.padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Ic.download, contentDescription = null, tint = Orange, modifier = Modifier.size(20.dp))
                Text(last, color = Color.White, fontSize = 13.sp, maxLines = 2, modifier = Modifier.widthIn(max = 230.dp))
                Text("Voir", color = Sky, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 8.dp))
            }
        }
    }
    if (ready != null) {
        Dialog(onDismissRequest = { Quiet.jobs.remove(ready) }) {
            Column(
                Modifier.clip(RoundedCornerShape(24.dp)).background(NavyLight).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Analyse terminée", color = Sky, fontSize = 13.sp)
                Text(ready.title, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                Button(
                    onClick = {
                        Quiet.jobs.remove(ready)
                        ready.start?.invoke()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Télécharger (qualité conseillée)", maxLines = 1) }
                OutlinedButton(
                    onClick = {
                        Quiet.jobs.remove(ready)
                        ready.choose?.invoke()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Choisir le format", color = Color.White, maxLines = 1) }
                TextButton(onClick = { Quiet.jobs.remove(ready) }, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("Plus tard", color = Sky)
                }
            }
        }
    }
}
