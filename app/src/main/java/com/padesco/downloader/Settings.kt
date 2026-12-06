package com.padesco.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Text(title, color = Color.White, fontWeight = FontWeight.Bold)
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(NavyLight)) { content() }
}

@Composable
private fun Line(icon: ImageVector, title: String, note: String = "", onClick: (() -> Unit)? = null, end: @Composable () -> Unit = {}) {
    val base = Modifier.fillMaxWidth()
    Row(
        (if (onClick != null) base.clickable { onClick() } else base).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Color.White)
            if (note.isNotEmpty()) Text(note, color = Sky, fontSize = 13.sp)
        }
        end()
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Round(Ic.back, "Retour") { onBack() }
        Text(title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SettingsScreen(model: AppModel, running: Boolean, actions: Actions) {
    val stats = Bonus.stats(LocalContext.current)
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TopBar("Réglages") { model.screen = "home" }
        Section("Téléchargement") {
            Line(Ic.parts, "Plusieurs parties", "Plus rapide selon le site") {
                Switch(checked = model.parts, onCheckedChange = actions.parts, enabled = !running)
            }
            Line(Ic.star2, "Mode Pro", "Haute qualité et options avancées") {
                Switch(checked = model.mode == "pro", onCheckedChange = { actions.mode(if (it) "pro" else "simple") })
            }
        }
        Section("Sons") {
            Line(Ic.sound, "Voix assistant") { Switch(checked = model.voice, onCheckedChange = actions.voice) }
            Line(Ic.note, "Effets sonores") { Switch(checked = model.effects, onCheckedChange = actions.effects) }
        }
        Section("Application") {
            if (BuildConfig.SELF_UPDATE) {
                Line(
                    Ic.download,
                    "Vérifier les mises à jour",
                    model.updateNote.ifEmpty { "Version ${BuildConfig.VERSION_NAME}" },
                    onClick = actions.checkUpdate
                )
                UpdateCard(model, running, actions)
            }
            Line(Ic.info, "Comment ça marche", onClick = { model.guide = true })
            Line(Ic.share, "Partager PDL", onClick = actions.shareApp)
            Line(Ic.shield, "Confidentialité", onClick = { model.screen = "privacy" })
            Line(Ic.info, "PDL ${BuildConfig.VERSION_NAME}", "© 2026 Padesco Digital Studio · GPL-3.0")
        }
        Section("Informations légales") {
            Line(Ic.shield, "Politique de confidentialité", onClick = { model.openWeb("https://dj-padesco-site-officiel.vercel.app/pdl/privacy") })
            Line(Ic.info, "Conditions d'utilisation", onClick = { model.openWeb("https://dj-padesco-site-officiel.vercel.app/pdl/terms") })
            Line(Ic.info, "Mentions légales", onClick = { model.openWeb("https://dj-padesco-site-officiel.vercel.app/pdl/legal") })
            Line(Ic.info, "Droits d'auteur", onClick = { model.openWeb("https://dj-padesco-site-officiel.vercel.app/pdl/copyright") })
        }
        if (stats.isNotEmpty()) Text(stats, color = Sky, fontSize = 13.sp)
    }
}

@Composable
fun PrivacyScreen(model: AppModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        TopBar("Confidentialité") { model.screen = "settings" }
        listOf(
            "Pas de compte" to "PDL ne demande ni inscription, ni nom, ni numéro.",
            "Pas de publicité ni de suivi" to "L'application ne contient ni régie publicitaire ni outil de statistiques.",
            "Tes fichiers" to "Ils restent sur ton téléphone, dans Download/PADESCO Downloader. Tes autres vidéos et musiques ne sont lues que si tu l'autorises, et ne sont envoyées nulle part.",
            "Connexions" to "PDL contacte les sites des liens que tu analyses, YouTube, SoundCloud, Dailymotion, Bandcamp, Internet Archive, PeerTube (par Sepia Search) et Wikimedia quand tu fais une recherche, les sites que tu ouvres dans PDL, et GitHub pour les mises à jour de l'application et du moteur. Ces services voient ton adresse IP.",
            "Presse-papiers" to "Le lien copié est lu sur ton téléphone pour te proposer de l'analyser.",
            "Historique" to "Les liens récents sont gardés sur ton téléphone. Tu peux les effacer.",
            "Voix" to "Si la voix de secours est utilisée, elle passe par le moteur vocal de ton téléphone.",
            "Responsabilité" to "Télécharge seulement les contenus que tu as le droit de télécharger."
        ).forEach { (title, text) ->
            Column {
                Text(title, color = Color.White, fontWeight = FontWeight.Bold)
                Text(text, color = Sky, fontSize = 14.sp)
            }
        }
    }
}
