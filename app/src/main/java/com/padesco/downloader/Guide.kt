package com.padesco.downloader

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class GuidePage(val icon: ImageVector, val title: String, val text: String)

private val guidePages = listOf(
    GuidePage(Ic.download, "Télécharge", "PDL télécharge tes vidéos et tes musiques."),
    GuidePage(Ic.paste, "Colle un lien", "Copie un lien dans YouTube, TikTok ou Facebook, puis colle-le ici. Ou écris un titre pour chercher."),
    GuidePage(Ic.folder, "Retrouve tes fichiers", "Choisis le format, puis retrouve ton fichier dans « Mes fichiers » pour le regarder ou l'envoyer."),
    GuidePage(Ic.share, "Partage", "Envoie un fichier sur WhatsApp, ou partage-le avec un ami connecté au même Wi-Fi."),
    GuidePage(Ic.compass, "Explore", "Cherche et parcours des sites Internet, avec tes favoris.")
)

@Composable
fun Guide(onDone: () -> Unit) {
    var step by remember { mutableStateOf(0) }
    var drag by remember { mutableStateOf(0f) }
    val last = guidePages.size - 1
    val page = guidePages[step]
    BackHandler { if (step > 0) step -= 1 else onDone() }
    Column(
        Modifier
            .fillMaxSize()
            .background(Light)
            .pointerInput(Unit) { detectTapGestures {} }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { drag = 0f },
                    onDragEnd = {
                        if (drag < -80f && step < last) step += 1
                        else if (drag > 80f && step > 0) step -= 1
                    },
                    onHorizontalDrag = { _, amount -> drag += amount }
                )
            }
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
            TextButton(onClick = onDone, colors = ButtonDefaults.textButtonColors(contentColor = Navy)) { Text("Passer") }
        }
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(24.dp)
            ) {
                Box(Modifier.size(132.dp).clip(CircleShape).background(Navy), contentAlignment = Alignment.Center) {
                    Icon(page.icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(64.dp))
                }
                Text(page.title, color = Navy, fontSize = 24.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Text(page.text, color = Grey, fontSize = 17.sp, textAlign = TextAlign.Center)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            guidePages.indices.forEach { index ->
                Box(
                    Modifier
                        .size(if (index == step) 24.dp else 8.dp, 8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (index == step) Orange else Color(0xFFB8C3DD))
                )
            }
        }
        Button(
            onClick = { if (step < last) step += 1 else onDone() },
            colors = ButtonDefaults.buttonColors(containerColor = Orange, contentColor = Navy),
            modifier = Modifier.fillMaxWidth().height(54.dp)
        ) {
            Text(if (step < last) "Suivant" else "Commencer", fontSize = 17.sp)
        }
    }
}
