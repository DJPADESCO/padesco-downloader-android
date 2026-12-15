package com.padesco.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val MePerson: ImageVector = ImageVector.Builder(
    name = "MePerson",
    defaultWidth = 24.dp,
    defaultHeight = 24.dp,
    viewportWidth = 24f,
    viewportHeight = 24f
).addPath(
    pathData = PathParser().parsePathString("M12,12c2.21,0 4,-1.79 4,-4s-1.79,-4 -4,-4 -4,1.79 -4,4 1.79,4 4,4zM12,14c-2.67,0 -8,1.34 -8,4v2h16v-2c0,-2.66 -5.33,-4 -8,-4z").toNodes(),
    fill = SolidColor(Color.White)
).build()

@Composable
private fun MeLine(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().shadow(2.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.White).clickable { onClick() }.padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = InkMain, modifier = Modifier.size(24.dp))
        Text(label, color = InkMain, fontSize = 16.sp, modifier = Modifier.weight(1f))
    }
}

@Composable
fun MeScreen(model: AppModel, actions: Actions) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Moi", color = InkMain, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Rise(0) { MeLine(Ic.folder, "Mes fichiers") { actions.files() } }
        Rise(1) { MeLine(Ic.settings, "Réglages") { actions.settings() } }
        Spacer(Modifier.height(4.dp))
        MyLists(model)
        Spacer(Modifier.height(4.dp))
        if (model.faves.isNotEmpty()) {
            Rise(2) { Shelf("Mes favoris", model.faves, model, "me") }
        } else {
            Rise(2) { Text("Tes favoris apparaîtront ici.", color = InkSoft, fontSize = 14.sp) }
        }
        Spacer(Modifier.height(8.dp))
        Text("Version " + BuildConfig.VERSION_NAME, color = InkSoft, fontSize = 12.sp)
    }
}
