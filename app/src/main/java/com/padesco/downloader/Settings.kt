package com.padesco.downloader

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Section publique « Sources » masquée (tests, « Tout tester », clé Jamendo). Code et intégrations conservés.
private const val SHOW_SOURCES_SETTINGS = false

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, color = InkMain, fontWeight = FontWeight.Bold, fontSize = 18.sp)
        Column(Modifier.fillMaxWidth().shadow(2.dp, RoundedCornerShape(16.dp)).clip(RoundedCornerShape(16.dp)).background(Color.White)) { content() }
    }
}

@Composable
private fun Line(icon: ImageVector, title: String, note: String = "", onClick: (() -> Unit)? = null, end: @Composable () -> Unit = {}) {
    val base = Modifier.fillMaxWidth()
    Row(
        (if (onClick != null) base.clickable { onClick() } else base).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(icon, contentDescription = null, tint = InkMain, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = InkMain)
            if (note.isNotEmpty()) Text(note, color = InkSoft, fontSize = 13.sp)
        }
        end()
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Round(Ic.back, "Retour") { onBack() }
        Text(title, color = InkMain, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SettingsScreen(model: AppModel, running: Boolean, actions: Actions) {
    val context = LocalContext.current
    val stats = Bonus.stats(context)
    var ask by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }
    var lockNote by remember { mutableStateOf("") }
    var kidsNote by remember { mutableStateOf("") }
    var adultAsk by remember { mutableStateOf(false) }
    var adultNote by remember { mutableStateOf("") }
    if (adultAsk) AdultDialog { adultAsk = false }
    var licenses by remember { mutableStateOf(false) }
    if (licenses) {
        AlertDialog(
            onDismissRequest = { licenses = false },
            title = { Text("Licences") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    listOf(
                        "PDL" to "© 2026 Padesco Digital Studio. Logiciel libre sous licence GPL-3.0.",
                        "Illustrations de PDL Kids" to "Fluent Emoji 3D, © Microsoft, licence MIT. Le texte de la licence est inclus dans l'application.",
                        "Mélodies de PDL Kids" to "Mélodies de fond générées par intelligence artificielle.",
                        "Voix de l'assistant" to "Voix générées par synthèse vocale.",
                        "NewPipeExtractor" to "Lecture des liens de vidéos et de musiques. Projet TeamNewPipe, licence GPL-3.0.",
                        "youtubedl-android" to "Moteur de téléchargement. Projet de JunkFood02, d'après yausername, licence GPL-3.0.",
                        "yt-dlp" to "Analyse et téléchargement des liens. Licence Unlicense (domaine public).",
                        "FFmpeg" to "Conversion audio et vidéo. Licence LGPL 2.1 ou plus récente, ou GPL selon les options de compilation.",
                        "aria2" to "Téléchargement en plusieurs parties. Licence GPL-2.0.",
                        "AndroidX Media3, Jetpack Compose et AndroidX" to "Lecteur et interface. Google, licence Apache 2.0.",
                        "Guava et Kotlin Coroutines" to "Outils de programmation. Licence Apache 2.0.",
                        "Android desugar_jdk_libs" to "Compatibilité avec les anciens Android. Licence GPL-2.0 avec exception Classpath."
                    ).forEach { (name, text) ->
                        Column {
                            Text(name, fontWeight = FontWeight.Bold)
                            Text(text, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = { PdlLinkButton(onClick = { licenses = false }) { Text("Fermer") } }
        )
    }
    var contact by remember { mutableStateOf(false) }
    if (contact) {
        AlertDialog(
            onDismissRequest = { contact = false },
            title = { Text("Nous contacter") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Pour toute question, tout problème ou toute suggestion, DJ PADESCO répond par WhatsApp ou par e-mail. Le message envoyé inclut la version de PDL et le modèle de l'appareil afin de faciliter l'assistance.", fontSize = 14.sp)
                    PdlLinkButton(onClick = { Contact.whatsapp(context) }) { Text("WhatsApp : ${Contact.PHONE_SHOWN}") }
                    PdlLinkButton(onClick = { Contact.email(context) }) { Text("E-mail : ${Contact.EMAIL}") }
                }
            },
            confirmButton = { PdlLinkButton(onClick = { contact = false }) { Text("Fermer") } }
        )
    }
    var jamendo by remember { mutableStateOf<String?>(null) }
    jamendo?.let { value ->
        AlertDialog(
            onDismissRequest = { jamendo = null },
            title = { Text("Clé Jamendo (client_id)") },
            text = {
                OutlinedTextField(
                    value = value,
                    onValueChange = { jamendo = it.trim().take(40) },
                    singleLine = true
                )
            },
            confirmButton = {
                PdlLinkButton(onClick = {
                    Extra.jamendoId = value
                    context.getSharedPreferences("padesco", 0).edit().putString("jamendoid", value).apply()
                    jamendo = null
                }) { Text("Enregistrer") }
            },
            dismissButton = { PdlLinkButton(onClick = { jamendo = null }) { Text("Annuler") } }
        )
    }
    var pending by remember { mutableStateOf("") }
    var forgot by remember { mutableStateOf(false) }
    var upgrade by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }

    fun closeAsk() {
        ask = ""
        code = ""
        wrong = false
    }

    fun passed() {
        when (ask) {
            "kidsoff" -> {
                Kids.disable(context)
                if (!Parental.hasRecovery(context)) upgrade = true
            }
            "questions" -> changing = true
            else -> {
                Parental.clear(context)
                model.parental = false
                Kids.disable(context)
            }
        }
        closeAsk()
    }

    if (pending.isNotEmpty()) {
        RecoveryDialog(false, {
            Parental.set(context, pending)
            model.parental = true
            pending = ""
        }) { pending = "" }
    }
    if (upgrade) RecoveryDialog(true, { upgrade = false }) { upgrade = false }
    if (changing) RecoveryDialog(false, { changing = false }) { changing = false }
    if (forgot) {
        ForgotDialog({
            forgot = false
            passed()
        }, {
            forgot = false
            closeAsk()
            model.parental = false
        }) { forgot = false }
    }
    if (ask.isNotEmpty() && !forgot) {
        AlertDialog(
            onDismissRequest = { closeAsk() },
            title = { Text(if (ask == "set") "Choisir un code à 4 chiffres" else "Saisir le code") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = code,
                        onValueChange = {
                            if (it.length <= 4 && it.all { c -> c.isDigit() }) code = it
                            wrong = false
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (wrong) Text(if (lockNote.isNotEmpty()) lockNote else "Code incorrect.", color = InkAlert)
                    if (ask != "set") PdlLinkButton(onClick = { forgot = true }) { Text("Code oublié ?") }
                }
            },
            confirmButton = {
                PdlLinkButton(onClick = {
                    if (code.length == 4) {
                        if (ask == "set") {
                            pending = code
                            closeAsk()
                        } else if (Parental.check(context, code)) {
                            passed()
                        } else {
                            wrong = true
                            val wait = Parental.lockedSeconds(context)
                            lockNote = if (wait > 0L) "Trop de tentatives. Réessayer dans $wait s." else ""
                        }
                    }
                }) { Text(if (ask == "set") "Suivant" else "Valider") }
            },
            dismissButton = { PdlLinkButton(onClick = { closeAsk() }) { Text("Annuler") } }
        )
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        TopBar("Réglages") { model.screen = "me" }
        Section("Téléchargement") {
            Line(Ic.star2, "Mode Pro", "Qualité maximale et options de téléchargement avancées") {
                Switch(checked = model.mode == "pro", onCheckedChange = { actions.mode(if (it) "pro" else "simple") })
            }
            Line(Ic.refresh, "Wi-Fi seulement", "Télécharger uniquement lorsque le Wi-Fi est connecté") {
                Switch(checked = model.wifiOnly, onCheckedChange = {
                    model.wifiOnly = it
                    context.getSharedPreferences("padesco", 0).edit().putBoolean("wifionly", it).apply()
                })
            }
        }
        Section("Notifications") {
            if (BuildConfig.SELF_UPDATE) Line(Ic.refresh, "Nouvelle version", "Une notification unique pour chaque mise à jour") {
                Switch(checked = model.alerts, onCheckedChange = {
                    model.alerts = it
                    context.getSharedPreferences("padesco", 0).edit().putBoolean("updatealerts", it).apply()
                })
            }
            Line(Ic.star, "Nouveautés", "Au maximum une notification par jour") {
                Switch(checked = model.news, onCheckedChange = {
                    model.news = it
                    context.getSharedPreferences("padesco", 0).edit().putBoolean("newsalerts", it).apply()
                })
            }
        }
        Section("Contrôle parental") {
            Line(
                Ic.shield,
                "Code parental",
                if (model.parental) "Activé. Un code est requis pour quitter PDL Kids ou désactiver cette protection." else "Protège PDL Kids par un code à 4 chiffres."
            ) {
                Switch(checked = model.parental, onCheckedChange = { ask = if (it) "set" else "unset" })
            }
            if (model.parental) {
                Line(
                    Ic.lock,
                    "Questions de secours",
                    if (Parental.hasRecovery(context)) "Configurées. Appuyer pour les modifier (code requis)." else "Non configurées. Elles permettent de récupérer l'accès en cas d'oubli du code.",
                    onClick = { ask = "questions" }
                )
            }
            Line(
                Ic.lock,
                "Contenus adultes (18+)",
                if (Adult.enabled) "Activés. Jamais affichés dans PDL Kids ni dans les recommandations."
                else "Désactivés. Les sites et les recherches pour adultes sont bloqués. Ce réglage est aussi disponible dans Explorer."
            ) {
                Switch(checked = Adult.enabled, onCheckedChange = {
                    adultNote = ""
                    if (it) adultAsk = true else Adult.disable(context)
                })
            }
            if (adultNote.isNotEmpty()) Text(adultNote, color = InkAlert, modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp))
        }
        ExtraSettings(model)
        Section("PDL Kids") {
            Line(
                Ic.shield,
                "Mode Kids",
                if (Kids.on) "Activé. Filtrage renforcé, sans navigateur web." else "Espace dédié aux enfants, sans navigateur, avec des contenus et des jeux adaptés. L'accès est libre ; le code parental protège l'espace parent et la sortie."
            ) {
                Switch(checked = Kids.on, onCheckedChange = {
                    if (it) {
                        Kids.enable(context)
                        Playback.close()
                        model.screen = "home"
                    } else {
                        if (Parental.on(context)) ask = "kidsoff" else Kids.disable(context)
                    }
                })
            }
            if (kidsNote.isNotEmpty()) Text(kidsNote, color = InkAlert)
        }
        Section("Lecteur") {
            Line(Ic.pip, "Fenêtre flottante automatique", "La lecture se poursuit dans une petite fenêtre lorsque l'application est quittée (Android 8 et versions ultérieures)") {
                Switch(checked = WatchPrefs.autoPip, onCheckedChange = { WatchPrefs.setAutoPip(context, it) })
            }
            Line(Ic.queue, "Afficher «\u00A0À suivre\u00A0»", "Suggestions affichées sous les vidéos et musiques en ligne") {
                Switch(checked = WatchPrefs.related, onCheckedChange = { WatchPrefs.setRelated(context, it) })
            }
        }
        Section("Sons") {
            Line(Ic.sound, "Voix de l'assistant") { Switch(checked = model.voice, onCheckedChange = actions.voice) }
            Line(Ic.note, "Effets sonores") { Switch(checked = model.effects, onCheckedChange = actions.effects) }
        }
        Section("Affichage") {
            Line(Ic.settings, "Taille du texte", "Le réglage Normal conserve un texte compact, même lorsque la taille de police du téléphone est élevée.")
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("small" to "Petit", "normal" to "Normal", "large" to "Grand").forEach { (value, label) ->
                    FilterChip(
                        selected = TextSize.mode == value,
                        onClick = {
                            TextSize.mode = value
                            context.getSharedPreferences("padesco", 0).edit().putString("textsize", value).apply()
                        },
                        label = { Text(label, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }
        if (SHOW_SOURCES_SETTINGS) Section("Sources") {
            val results = remember { mutableStateMapOf<String, String>() }
            var testing by remember { mutableStateOf("") }
            val scope = rememberCoroutineScope()
            suspend fun runTest(name: String) {
                results[name] = "Test en cours..."
                results[name] = withContext(Dispatchers.IO) { Sources.test(name) }
            }
            Sources.testable.forEach { name ->
                Line(
                    Ic.note,
                    name,
                    results[name] ?: Sources.idle(name),
                    onClick = if (testing.isEmpty()) ({
                        testing = name
                        scope.launch {
                            try {
                                runTest(name)
                            } finally {
                                testing = ""
                            }
                        }
                    }) else null
                )
            }
            Line(
                Ic.refresh,
                "Tout tester",
                if (testing.isEmpty()) "Teste chaque source avec une requête minimale." else "Test en cours...",
                onClick = if (testing.isEmpty()) ({
                    testing = "all"
                    scope.launch {
                        try {
                            Sources.testable.forEach { runTest(it) }
                        } finally {
                            testing = ""
                        }
                    }
                }) else null
            )
            Line(Ic.note, "Clé Jamendo", if (Extra.jamendoId.isEmpty()) "Ajoute ta clé gratuite pour activer la musique libre" else "Activé", onClick = {
                jamendo = Extra.jamendoId
            })
        }
        Section("Maintenance") {
            var cacheNote by remember { mutableStateOf("") }
            Line(
                Ic.refresh,
                "Vider le cache",
                cacheNote.ifEmpty { if (running) "Indisponible pendant un téléchargement." else "Supprime les fichiers temporaires pour libérer de l'espace." },
                onClick = if (running) null else ({
                    cacheNote = "Cache vidé : " + Maintenance.clearCache(context)
                })
            )
            if (Safe.on) {
                Line(
                    Ic.shield,
                    "Quitter le mode sans échec",
                    "Au prochain lancement, PDL démarrera normalement.",
                    onClick = {
                        context.getSharedPreferences("padesco", 0).edit().putInt("crashes", 0).apply()
                        Safe.on = false
                    }
                )
            }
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
            Line(Ic.info, "Guide d'utilisation", onClick = { model.guide = true })
            Line(Ic.share, "Partager PDL", onClick = actions.shareApp)
            Line(Ic.info, "Envoyer un retour", "Contacter DJ PADESCO par WhatsApp ou par e-mail", onClick = { contact = true })
            Line(Ic.shield, "Données et confidentialité", onClick = { model.screen = "privacy" })
            Line(Ic.info, "PDL ${BuildConfig.VERSION_NAME}", "© 2026 PADESCO Digital Studio · GPL-3.0 · Licences open source", onClick = { licenses = true })
        }
        Section("Informations légales") {
            Line(Ic.shield, "Politique de confidentialité", onClick = { model.openWeb("https://dj-padesco-site-officiel.vercel.app/pdl/privacy") })
            Line(Ic.info, "Conditions d'utilisation", onClick = { model.openWeb("https://dj-padesco-site-officiel.vercel.app/pdl/terms") })
            Line(Ic.info, "Mentions légales", onClick = { model.openWeb("https://dj-padesco-site-officiel.vercel.app/pdl/legal") })
            Line(Ic.info, "Droits d'auteur", onClick = { model.openWeb("https://dj-padesco-site-officiel.vercel.app/pdl/copyright") })
        }
        if (stats.isNotEmpty()) Text(stats, color = InkSoft, fontSize = 13.sp)
    }
}

@Composable
fun PrivacyScreen(model: AppModel) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TopBar("Confidentialité") { model.screen = "settings" }
        listOf(
            "Aucun compte requis" to "PDL ne demande ni inscription, ni nom, ni numéro de téléphone.",
            "Ni publicité ni suivi" to "PDL ne contient ni publicité, ni outil de mesure d'audience, ni outil de suivi.",
            "Fichiers" to "Les fichiers téléchargés sont enregistrés sur l'appareil, dans Download/PADESCO Downloader. Les autres vidéos et musiques de l'appareil ne sont lues qu'avec l'autorisation de l'utilisateur et ne sont transmises à aucun serveur.",
            "Connexions" to "Pour fonctionner, PDL se connecte aux services suivants : les sites des liens analysés, YouTube, SoundCloud, Dailymotion, Bandcamp, Internet Archive, PeerTube (via Sepia Search), Wikimedia, les annuaires de podcasts (Apple iTunes) et leurs flux, Audius, NASA, Openverse et Jamendo lors d'une recherche, TMDB, Jikan, iptv-org, Free-TV, le catalogue PDL hébergé sur Vercel, le service de suggestions de YouTube pendant la saisie, les sites ouverts dans PDL, ainsi que GitHub pour les mises à jour de l'application et du moteur, les annonces et l'état des sources. Ces services peuvent recevoir l'adresse IP de l'appareil.",
            "Presse-papiers" to "Le lien copié est lu uniquement sur l'appareil, afin de proposer son analyse.",
            "PDL Kids" to "La liste des contenus validés par les parents, l'âge choisi et les mots bloqués sont conservés sur l'appareil. En mode Kids, PDL se connecte aux sources choisies par le parent et à Project Gutenberg (livres) pour afficher les contenus.",
            "Contact" to "Lorsqu'un message est adressé à DJ PADESCO par WhatsApp ou par e-mail, il transite par l'application correspondante de l'appareil. Il inclut la version de PDL, la version d'Android et le modèle de l'appareil.",
            "Historique" to "Les liens récents sont conservés sur l'appareil et peuvent être effacés à tout moment.",
            "Voix" to "Lorsque la voix de secours est utilisée, elle repose sur le moteur de synthèse vocale de l'appareil.",
            "Responsabilité" to "Ne télécharger que des contenus pour lesquels l'utilisateur dispose des droits ou d'une autorisation.",
            "Crédits" to "This product uses the TMDB API but is not endorsed or certified by TMDB."
        ).forEach { (title, text) ->
            Column {
                Text(title, color = InkMain, fontWeight = FontWeight.Bold)
                Text(text, color = InkSoft, fontSize = 14.sp)
            }
        }
    }
}


@Composable
private fun ExtraSettings(model: AppModel) {
    val context = LocalContext.current
    var engine by remember { mutableStateOf(Explorer.engine(context).id) }
    var note by remember { mutableStateOf("") }

    Section("Fonctionnalités") {
        Line(Ic.compass, "Explorer", "Raccourci sur l'accueil et accès depuis le menu") {
            Switch(checked = Features.explorer, onCheckedChange = { Features.set(context, "explorer", it) })
        }
        Line(Ic.gamepad, "Jeux", "Onglet Jeux dans la barre de navigation") {
            Switch(checked = Features.games, onCheckedChange = { Features.set(context, "games", it) })
        }
        Line(Ic.star, "Suggestions sur l'accueil", "Sélections de vidéos et de musiques (consomme des données mobiles)") {
            Switch(checked = Features.discover, onCheckedChange = { Features.set(context, "discover", it) })
        }
    }
    Section("Explorer") {
        Line(Ic.globe, "Moteur de recherche")
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Explorer.engines.forEach { item ->
                FilterChip(
                    selected = engine == item.id,
                    onClick = {
                        Explorer.setEngine(context, item.id)
                        engine = item.id
                    },
                    label = { Text(item.name, maxLines = 1, softWrap = false) }
                )
            }
        }
        Line(Ic.trash, "Effacer l'historique", "Recherches et adresses récentes d'Explorer", onClick = {
            Explorer.clearHistory(context)
            note = "Historique effacé."
        })
        Line(Ic.refresh, "Rétablir les favoris", "Restaure la liste de favoris par défaut", onClick = {
            Explorer.resetFavorites(context)
            note = "Favoris rétablis."
        })
    }
    Section("Tutoriels") {
        Tour.all.forEach { def ->
            Line(Ic.bulb, if (def.id == "news") "Revoir les nouveautés" else "Revoir : ${def.label}", if (Tour.seen(context, def.id)) "Déjà consulté" else "Non consulté", onClick = {
                model.screen = def.screen
                Tour.start(def)
            })
        }
        Line(Ic.refresh, "Réactiver tous les tutoriels", "Ils s'afficheront de nouveau à la prochaine ouverture de chaque écran", onClick = {
            Tour.reset(context)
            note = "Tutoriels réactivés."
        })
    }
    if (note.isNotEmpty()) Text(note, color = InkSoft)
}
