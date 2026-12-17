package com.padesco.downloader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        if (pressed) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 420f),
        label = "press"
    )
    return this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(interactionSource = source, indication = null, onClick = onClick)
}

@Composable
fun Modifier.shimmer(): Modifier {
    val moving = motionEnabled(LocalContext.current)
    val transition = rememberInfiniteTransition(label = "shimmer")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing)),
        label = "phase"
    )
    val start = if (moving) -300f + phase * 1100f else 0f
    return this.background(
        Brush.horizontalGradient(
            listOf(Color(0xFFE4EAF7), Color(0xFFF6F8FE), Color(0xFFE4EAF7)),
            startX = start,
            endX = start + 300f
        )
    )
}

@Composable
fun PdlSearchField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier) {
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(if (focused) Blue else Color(0xFFDDE5F5), animationSpec = tween(200), label = "searchBorder")
    val lift by animateFloatAsState(if (focused) 10f else 4f, animationSpec = tween(200), label = "searchLift")
    val shape = RoundedCornerShape(26.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .shadow(lift.dp, shape, ambientColor = Color(0x330A1330), spotColor = Color(0x330A1330))
            .clip(shape)
            .background(Color.White)
            .border(BorderStroke(1.5.dp, border), shape)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Ic.search, contentDescription = null, tint = if (focused) Blue else Grey, modifier = Modifier.size(22.dp))
        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (value.isEmpty()) {
                Text(placeholder, color = Grey, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(color = Navy, fontSize = 15.sp),
                cursorBrush = SolidColor(Blue),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            )
        }
        AnimatedVisibility(visible = value.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Box(
                Modifier.size(28.dp).pressable { onChange("") }.clip(CircleShape).background(Selected),
                contentAlignment = Alignment.Center
            ) {
                Icon(Ic.close, contentDescription = "Effacer", tint = Navy, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
fun PdlTabs(labels: List<String>, selected: Int, compact: Boolean = false, onSelect: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        labels.forEachIndexed { index, label ->
            val on = index == selected
            val fill by animateColorAsState(if (on) Navy else Color.White, animationSpec = tween(220), label = "tabFill")
            val ink by animateColorAsState(if (on) Color.White else Navy, animationSpec = tween(220), label = "tabInk")
            val line by animateColorAsState(if (on) Navy else Color(0xFFDDE5F5), animationSpec = tween(220), label = "tabLine")
            val shape = RoundedCornerShape(20.dp)
            Box(
                Modifier
                    .pressable { onSelect(index) }
                    .clip(shape)
                    .background(fill)
                    .border(BorderStroke(1.dp, line), shape)
                    .padding(horizontal = if (compact) 12.dp else 16.dp, vertical = if (compact) 6.dp else 9.dp)
            ) {
                Text(label, color = ink, fontSize = if (compact) 13.sp else 14.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
fun PdlImage(url: String?, modifier: Modifier, shape: Shape, scale: ContentScale = ContentScale.Crop) {
    if (url.isNullOrEmpty()) {
        Box(modifier.clip(shape).background(Navy))
        return
    }
    val bitmap by produceState<ImageBitmap?>(null, url) {
        value = loadThumb(url)
    }
    Box(modifier.clip(shape)) {
        Crossfade(targetState = bitmap, animationSpec = tween(300), label = "image") { image ->
            if (image != null) {
                Image(bitmap = image, contentDescription = null, contentScale = scale, modifier = Modifier.fillMaxSize())
            } else {
                Box(Modifier.fillMaxSize().shimmer())
            }
        }
    }
}

@Composable
fun PdlBadge(text: String, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.clip(RoundedCornerShape(8.dp)).background(color).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Text(text, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun PdlSection(title: String, onAll: (() -> Unit)?) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, color = InkMain, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
        if (onAll != null) {
            Box(Modifier.pressable { onAll() }.padding(start = 12.dp, top = 4.dp, bottom = 4.dp)) {
                Text("Voir tout ›", color = Blue, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
