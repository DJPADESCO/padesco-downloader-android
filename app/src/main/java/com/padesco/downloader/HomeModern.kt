package com.padesco.downloader

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PdlHomeSearch(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    onSearch: () -> Unit,
    onPaste: () -> Unit,
    modifier: Modifier = Modifier
) {
    var focused by remember { mutableStateOf(false) }
    val border by animateColorAsState(if (focused) Blue else Color(0xFFDDE5F5), animationSpec = tween(200), label = "homeBorder")
    val lift by animateFloatAsState(if (focused) 10f else 4f, animationSpec = tween(200), label = "homeLift")
    val shape = RoundedCornerShape(28.dp)
    Row(
        modifier
            .fillMaxWidth()
            .height(56.dp)
            .shadow(lift.dp, shape, ambientColor = Color(0x330A1330), spotColor = Color(0x330A1330))
            .clip(shape)
            .background(Color.White)
            .border(BorderStroke(1.5.dp, border), shape)
            .padding(start = 16.dp, end = 8.dp),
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
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }
            )
        }
        AnimatedVisibility(visible = value.isEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Box(
                Modifier.size(40.dp).pressable { onPaste() }.clip(CircleShape).background(Blue),
                contentAlignment = Alignment.Center
            ) {
                Icon(Ic.paste, contentDescription = "Coller", tint = Color.White, modifier = Modifier.size(20.dp))
            }
        }
        AnimatedVisibility(visible = value.isNotEmpty(), enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Box(
                Modifier.size(36.dp).pressable { onChange("") }.clip(CircleShape).background(Selected),
                contentAlignment = Alignment.Center
            ) {
                Icon(Ic.close, contentDescription = "Effacer", tint = Navy, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
fun PdlPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val fill by animateColorAsState(if (selected) Navy else Color.White, animationSpec = tween(220), label = "pillFill")
    val ink by animateColorAsState(if (selected) Color.White else Navy, animationSpec = tween(220), label = "pillInk")
    val line by animateColorAsState(if (selected) Navy else Color(0xFFDDE5F5), animationSpec = tween(220), label = "pillLine")
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .pressable { onClick() }
            .clip(shape)
            .background(fill)
            .border(BorderStroke(1.dp, line), shape)
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(label, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
    }
}
