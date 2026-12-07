package com.padesco.downloader

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object Features {
    var shorts by mutableStateOf(true)
    var games by mutableStateOf(true)
    var explorer by mutableStateOf(true)
    var discover by mutableStateOf(true)

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun load(context: Context) {
        val saved = prefs(context)
        shorts = saved.getBoolean("f_shorts", true)
        games = saved.getBoolean("f_games", true)
        explorer = saved.getBoolean("f_explorer", true)
        discover = saved.getBoolean("f_discover", true)
    }

    fun set(context: Context, key: String, value: Boolean) {
        when (key) {
            "shorts" -> shorts = value
            "games" -> games = value
            "explorer" -> explorer = value
            "discover" -> discover = value
        }
        prefs(context).edit().putBoolean("f_$key", value).apply()
    }
}

object Adult {
    var enabled by mutableStateOf(false)

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    fun load(context: Context) {
        enabled = prefs(context).getBoolean("adult", false)
    }

    fun allowed(context: Context): Boolean = enabled && !Kids.active(context)

    fun enable(context: Context) {
        enabled = true
        prefs(context).edit().putBoolean("adult", true).apply()
    }

    fun disable(context: Context) {
        enabled = false
        prefs(context).edit().putBoolean("adult", false).apply()
    }
}

@Composable
fun AdultDialog(onDone: (Boolean) -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val needCode = Parental.on(context)
    var code by remember { mutableStateOf("") }
    var sure by remember { mutableStateOf(false) }
    var wrong by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { onDone(false) },
        title = { Text("Contenus adultes (18+)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Cela retire le filtre de PDL qui bloque les sites et recherches pour adultes. " +
                        "Réservé aux personnes majeures selon la loi de leur pays. PDL ne peut pas vérifier ton âge : tu en es responsable. " +
                        "Jamais disponible dans PDL Kids. Les moteurs de recherche peuvent garder leur propre filtre.",
                    fontSize = 14.sp
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = sure, onCheckedChange = { sure = it })
                    Text("Je confirme avoir l'âge légal de la majorité.", fontSize = 14.sp, modifier = androidx.compose.ui.Modifier.fillMaxWidth())
                }
                if (needCode) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = {
                            if (it.length <= 4 && it.all { c -> c.isDigit() }) code = it
                            wrong = ""
                        },
                        label = { Text("Code parental") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
                if (wrong.isNotEmpty()) Text(wrong, color = Alert)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                when {
                    !sure -> wrong = "Coche la confirmation."
                    !needCode -> {
                        Adult.enable(context)
                        onDone(true)
                    }
                    code.length != 4 -> wrong = "Entre ton code à 4 chiffres."
                    Parental.check(context, code) -> {
                        Adult.enable(context)
                        onDone(true)
                    }
                    else -> {
                        val wait = Parental.lockedSeconds(context)
                        wrong = if (wait > 0L) "Trop d'essais. Réessaie dans $wait s." else "Code incorrect."
                    }
                }
            }) { Text("Activer") }
        },
        dismissButton = { TextButton(onClick = { onDone(false) }) { Text("Annuler") } }
    )
}
