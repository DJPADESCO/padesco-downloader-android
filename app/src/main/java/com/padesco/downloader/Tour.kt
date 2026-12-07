package com.padesco.downloader

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateRectAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Tutoriels interactifs : une bulle explicative qui met en lumière un vrai élément de l'interface.
// Chaque tutoriel s'affiche une seule fois (au premier passage sur l'écran), peut être passé,
// terminé, et rejoué depuis Réglages > Tutoriels. Le tutoriel « Nouveautés » présente une fois
// les changements de la version installée.
object Tour {
    class Step(val target: String?, val title: String, val text: String)

    class Def(val id: String, val label: String, val screen: String, val steps: List<Step>)

    val targets = mutableStateMapOf<String, Rect>()
    var active by mutableStateOf<Def?>(null)
    var index by mutableStateOf(0)

    val home = Def(
        "home", "Accueil", "home",
        listOf(
            Step("home.menu", "Menu", "Touche ☰ pour ouvrir le menu : Mes fichiers, PDL Kids et Réglages."),
            Step("home.url", "Coller un lien", "Colle un lien ou écris un titre ici, puis touche « Voir les formats » pour choisir quoi télécharger."),
            Step("home.explorer", "Explorer", "Explorer te permet de chercher et parcourir des sites Internet, avec tes sites favoris."),
            Step("nav.bar", "Navigation", "En bas : Accueil, Téléchargements, Shorts et Jeux. L'onglet actif est mis en avant.")
        )
    )

    val explore = Def(
        "explore", "Explorer", "explore",
        listOf(
            Step("explore.field", "Chercher ou ouvrir", "Écris un mot pour chercher, ou une adresse comme exemple.com pour ouvrir un site."),
            Step("explore.engines", "Moteur de recherche", "Choisis Google, Bing, DuckDuckGo et d'autres. Ton choix est gardé."),
            Step("explore.favs", "Favoris", "Touche un favori pour l'ouvrir. « Modifier » permet d'en retirer, « + » d'ajouter une adresse.")
        )
    )

    val shorts = Def(
        "shorts", "Shorts", "shorts",
        listOf(
            Step("shorts.pager", "Glisse vers le haut", "Fais glisser vers le haut pour la vidéo suivante, vers le bas pour revenir. Touche la vidéo pour la mettre en pause."),
            Step("shorts.actions", "Actions", "Aimer, télécharger, partager et couper le son : tout est sur le côté.")
        )
    )

    val games = Def(
        "games", "Jeux", "games",
        listOf(
            Step("games.search", "Chercher un jeu", "Cherche par nom ou choisis une catégorie."),
            Step("games.list", "Jouer", "Touche un jeu pour jouer tout de suite. Les jeux fournis marchent sans connexion.")
        )
    )

    // Nouveautés de la version : étapes sans élément ciblé, présentées au centre de l'écran.
    val news = Def(
        "news", "Nouveautés de la version", "home",
        listOf(
            Step(null, "Nouvelle navigation", "Une barre flottante avec Accueil, Téléchargements, Shorts et Jeux. Mes fichiers et Réglages sont dans le menu ☰."),
            Step(null, "Explorer", "Cherche et parcours des sites Internet, avec moteurs de recherche et favoris."),
            Step(null, "Shorts et Jeux", "Des vidéos courtes verticales, et des jeux HTML5 jouables directement dans PDL."),
            Step(null, "PDL Kids", "Un espace enfant séparé, avec contrôle parental, disponible dans le menu ☰.")
        )
    )

    val all = listOf(home, explore, shorts, games, news)

    private fun prefs(context: Context) = context.getSharedPreferences("padesco", Context.MODE_PRIVATE)

    private fun done(context: Context): Set<String> =
        (prefs(context).getString("tour_done", "") ?: "").split("|").filter { it.isNotEmpty() }.toSet()

    fun seen(context: Context, id: String): Boolean = id in done(context)

    private fun mark(context: Context, id: String) {
        prefs(context).edit().putString("tour_done", (done(context) + id).joinToString("|")).apply()
    }

    fun start(def: Def) {
        index = 0
        active = def
    }

    // Terminer ou passer : le tutoriel ne se relance plus tout seul, mais reste rejouable.
    fun stop(context: Context) {
        active?.let { mark(context, it.id) }
        if (active?.id == "news") prefs(context).edit().putString("tour_news", BuildConfig.VERSION_NAME).apply()
        active = null
        index = 0
    }

    fun next(context: Context) {
        val def = active ?: return
        if (index + 1 >= def.steps.size) stop(context) else index += 1
    }

    fun previous() {
        if (index > 0) index -= 1
    }

    // Lance le tutoriel de l'écran affiché s'il n'a jamais été vu.
    fun auto(context: Context, screen: String) {
        if (active != null) return
        val def = all.firstOrNull { it.id != "news" && it.screen == screen } ?: return
        if (!seen(context, def.id)) start(def)
    }

    // Nouveautés : une fois par version, jamais sur une première installation.
    fun autoNews(context: Context, freshInstall: Boolean) {
        if (active != null) return
        val saved = prefs(context).getString("tour_news", "") ?: ""
        if (saved == BuildConfig.VERSION_NAME) return
        if (freshInstall) {
            prefs(context).edit().putString("tour_news", BuildConfig.VERSION_NAME).apply()
            return
        }
        start(news)
    }

    fun reset(context: Context) {
        prefs(context).edit().remove("tour_done").remove("tour_news").apply()
    }
}

fun Modifier.tourTarget(key: String): Modifier = this.onGloballyPositioned { Tour.targets[key] = it.boundsInRoot() }

@Composable
fun TourHost() {
    val def = Tour.active ?: return
    val step = def.steps.getOrNull(Tour.index) ?: return
    val context = LocalContext.current
    val rect = step.target?.let { Tour.targets[it] }
    val shown by animateRectAsState(rect ?: Rect(0f, 0f, 0f, 0f), label = "tour")
    BackHandler { Tour.stop(context) }
    BoxWithConstraints(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { } }) {
        val low = rect != null && rect.center.y > constraints.maxHeight / 2f
        Canvas(Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)) {
            drawRect(Color(0xD9050B1F))
            if (rect != null) {
                val margin = 8.dp.toPx()
                val topLeft = Offset(shown.left - margin, shown.top - margin)
                val size = Size(shown.width + margin * 2, shown.height + margin * 2)
                drawRoundRect(Color.Transparent, topLeft, size, CornerRadius(20.dp.toPx()), blendMode = BlendMode.Clear)
                drawRoundRect(Sky, topLeft, size, CornerRadius(20.dp.toPx()), style = Stroke(2.dp.toPx()))
            }
        }
        Column(
            Modifier
                .align(if (rect == null) Alignment.Center else if (low) Alignment.TopCenter else Alignment.BottomCenter)
                .then(if (rect != null && low) Modifier.statusBarsPadding() else Modifier)
                .then(if (rect != null && !low) Modifier.navigationBarsPadding().padding(bottom = 96.dp) else Modifier)
                .padding(16.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(Light)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(step.title, color = Navy, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text(step.text, color = Navy, fontSize = 15.sp)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("${Tour.index + 1} / ${def.steps.size}", color = Grey, fontSize = 13.sp, modifier = Modifier.weight(1f))
                TextButton(onClick = { Tour.stop(context) }) { Text("Passer") }
                if (Tour.index > 0) TextButton(onClick = { Tour.previous() }) { Text("Précédent") }
                Button(onClick = { Tour.next(context) }) { Text(if (Tour.index + 1 >= def.steps.size) "Terminer" else "Suivant") }
            }
        }
    }
}
