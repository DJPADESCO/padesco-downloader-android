package com.padesco.downloader

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun RecoveryDialog(later: Boolean, onSaved: () -> Unit, onCancel: () -> Unit) {
    val context = LocalContext.current
    val custom = Parental.questions.size
    var step by remember { mutableStateOf(0) }
    var picks by remember { mutableStateOf(listOf(-1, -1)) }
    var owns by remember { mutableStateOf(listOf("", "")) }
    var answers by remember { mutableStateOf(listOf("", "")) }
    var note by remember { mutableStateOf("") }

    fun question(i: Int): String = if (picks[i] == custom) owns[i].trim() else Parental.questions.getOrElse(picks[i]) { "" }

    AlertDialog(
        onDismissRequest = {},
        title = { Text("Questions de secours (" + (step + 1) + " sur 2)") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    if (step == 0) "Si tu oublies le code, ces 2 questions permettront d'en créer un nouveau. Choisis des réponses qu'un enfant ne connaît pas."
                    else "Choisis une deuxième question, différente de la première.",
                    fontSize = 14.sp
                )
                (0..custom).filter { step == 0 || it == custom || it != picks[0] }.forEach { index ->
                    Row(
                        Modifier.fillMaxWidth().clickable {
                            picks = picks.toMutableList().also { it[step] = index }
                            note = ""
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(selected = picks[step] == index, onClick = null)
                        Text(
                            if (index == custom) "Écrire ma propre question" else Parental.questions[index],
                            fontSize = 14.sp,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
                if (picks[step] == custom) {
                    OutlinedTextField(
                        value = owns[step],
                        onValueChange = { value ->
                            owns = owns.toMutableList().also { it[step] = value.take(80) }
                            note = ""
                        },
                        singleLine = true,
                        label = { Text("Ta question") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (picks[step] >= 0) {
                    OutlinedTextField(
                        value = answers[step],
                        onValueChange = { value ->
                            answers = answers.toMutableList().also { it[step] = value.take(60) }
                            note = ""
                        },
                        singleLine = true,
                        label = { Text("Ta réponse") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (note.isNotEmpty()) Text(note, color = InkAlert, fontSize = 13.sp)
            }
        },
        confirmButton = {
            PdlLinkButton(onClick = {
                if (picks[step] < 0) {
                    note = "Choisis une question."
                } else if (question(step).length < 5) {
                    note = "Écris ta question."
                } else if (answers[step].trim().length < 2) {
                    note = "Écris une réponse d'au moins 2 lettres."
                } else if (step == 0) {
                    if (picks[1] == picks[0] && picks[0] != custom) picks = listOf(picks[0], -1)
                    step = 1
                    note = ""
                } else if (Parental.setRecovery(context, question(0), answers[0], question(1), answers[1])) {
                    onSaved()
                } else {
                    note = "Les deux questions doivent être différentes, avec des réponses d'au moins 2 lettres ou chiffres."
                }
            }) { Text(if (step == 0) "Suivant" else "Enregistrer") }
        },
        dismissButton = {
            PdlLinkButton(onClick = {
                if (step == 1) {
                    step = 0
                    note = ""
                } else {
                    onCancel()
                }
            }) { Text(if (step == 1) "Retour" else if (later) "Plus tard" else "Annuler") }
        }
    )
}

private fun duration(seconds: Long): String =
    "%d h %02d min %02d s".format(seconds / 3600, (seconds % 3600) / 60, seconds % 60)

@Composable
fun ForgotDialog(onReset: () -> Unit, onWiped: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val asked = remember { Parental.recoveryQuestions(context) }
    val hasRecovery = remember { Parental.hasRecovery(context) }
    var phase by remember { mutableStateOf(if (hasRecovery) "ask" else "wipe") }
    var one by remember { mutableStateOf("") }
    var two by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var left by remember { mutableStateOf(Parental.wipeSeconds(context)) }

    LaunchedEffect(phase) {
        while (phase == "wipe") {
            left = Parental.wipeSeconds(context)
            delay(1000)
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Text(
                when (phase) {
                    "ask" -> "Code oublié"
                    "code" -> "Nouveau code"
                    else -> "Supprimer les données de PDL Kids"
                }
            )
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (phase) {
                    "ask" -> {
                        Text("Réponds à tes 2 questions de secours.", fontSize = 14.sp)
                        Text(asked.first, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        OutlinedTextField(
                            value = one,
                            onValueChange = {
                                one = it.take(60)
                                note = ""
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Text(asked.second, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        OutlinedTextField(
                            value = two,
                            onValueChange = {
                                two = it.take(60)
                                note = ""
                            },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (note.isNotEmpty()) Text(note, color = InkAlert, fontSize = 13.sp)
                        PdlLinkButton(onClick = {
                            phase = "wipe"
                            note = ""
                        }) { Text("J'ai aussi oublié les réponses") }
                    }
                    "code" -> {
                        Text("Choisis un nouveau code à 4 chiffres.", fontSize = 14.sp)
                        OutlinedTextField(
                            value = code,
                            onValueChange = {
                                if (it.length <= 4 && it.all { c -> c.isDigit() }) code = it
                                note = ""
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                            visualTransformation = PasswordVisualTransformation()
                        )
                        if (note.isNotEmpty()) Text(note, color = InkAlert, fontSize = 13.sp)
                    }
                    else -> {
                        if (!hasRecovery) Text("Aucune question de secours n'a été enregistrée.", fontSize = 14.sp)
                        Text(
                            "Cela efface le code, les questions de secours et les réglages de PDL Kids : contenus validés, âge, sources, mots bloqués, jeux masqués. Tes téléchargements et le reste de PDL ne sont pas touchés.",
                            fontSize = 14.sp
                        )
                        when {
                            left < 0L -> Text("Par sécurité, la suppression n'est possible que 24 h après la demande. Tu pourras l'annuler pendant ce temps.", fontSize = 14.sp)
                            left > 0L -> {
                                Text("Suppression possible dans " + duration(left) + ".", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text("Reviens ici après ce délai, avec « Code oublié ? ».", fontSize = 14.sp)
                            }
                            else -> Text("Le délai est passé. Tu peux supprimer les données maintenant.", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (phase) {
                "ask" -> PdlLinkButton(onClick = {
                    if (Parental.checkRecovery(context, one, two)) {
                        phase = "code"
                        note = ""
                    } else {
                        val wait = Parental.lockedSeconds(context)
                        note = if (wait > 0L) "Trop d'essais. Réessaie dans $wait s." else "Réponses incorrectes."
                    }
                }) { Text("Valider") }
                "code" -> PdlLinkButton(onClick = {
                    if (code.length == 4) {
                        Parental.set(context, code)
                        Parental.cancelWipe(context)
                        onReset()
                    } else {
                        note = "Le code doit avoir 4 chiffres."
                    }
                }) { Text("Enregistrer") }
                else -> when {
                    left < 0L -> PdlLinkButton(onClick = {
                        Parental.requestWipe(context)
                        left = Parental.wipeSeconds(context)
                    }) { Text("Demander la suppression") }
                    left > 0L -> PdlLinkButton(onClick = onClose) { Text("Fermer") }
                    else -> PdlLinkButton(onClick = {
                        Parental.wipeKids(context)
                        onWiped()
                    }) { Text("Supprimer maintenant") }
                }
            }
        },
        dismissButton = {
            if (phase == "wipe" && left >= 0L) {
                PdlLinkButton(onClick = {
                    Parental.cancelWipe(context)
                    left = -1L
                }) { Text("Annuler la demande") }
            } else {
                PdlLinkButton(onClick = onClose) { Text("Annuler") }
            }
        }
    )
}
