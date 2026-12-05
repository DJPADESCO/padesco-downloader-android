package com.padesco.downloader

import android.content.Context
import android.net.ConnectivityManager

object Errors {
    fun online(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null

    fun explain(context: Context, error: Throwable): String {
        if (!online(context)) return "Pas de connexion Internet. Vérifie tes données ou le Wi-Fi."
        if (error is IllegalStateException && !error.message.isNullOrBlank()) return "Échec : " + error.message
        val text = (error.javaClass.simpleName + " " + (error.message ?: "")).lowercase()
        fun has(vararg words: String) = words.any { it in text }
        return when {
            has("no space", "enospc") -> "Espace insuffisant sur le téléphone. Libère de la place puis réessaie."
            has("unknownhost", "resolve host", "name resolution", "timed out", "timeout", "connection reset", "connection refused", "network is unreachable") ->
                "La connexion est trop faible ou coupée. Réessaie."
            has("unsupported url") -> "Ce site ou ce type de lien n'est pas encore pris en charge."
            has("private", "login", "log in", "sign in", "cookies", "members-only", "age-restricted", "confirm your age") ->
                "Ce contenu est privé ou demande un compte connecté."
            has("country", "geo restrict", "geo-restrict") -> "Ce contenu est bloqué dans ton pays."
            has("429", "too many requests", "rate-limit", "rate limit") -> "Le site reçoit trop de demandes. Attends quelques minutes."
            has("404", "not available", "unavailable", "been removed", "does not exist", "deleted") ->
                "Contenu introuvable : il a peut-être été supprimé."
            has("403", "forbidden") -> "Le site a refusé l'accès. Mets à jour le moteur dans Réglages puis réessaie."
            has("drm") -> "Ce contenu est protégé et ne peut pas être téléchargé."
            else -> "Contenu non pris en charge ou inaccessible. Mets à jour le moteur dans Réglages puis réessaie."
        }
    }
}
