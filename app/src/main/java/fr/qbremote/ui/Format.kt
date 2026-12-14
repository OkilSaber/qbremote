package fr.qbremote.ui

import fr.qbremote.data.Torrent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val units = listOf("ko", "Mo", "Go", "To")

fun fmtBytes(b: Long): String {
    if (b < 1024) return "$b o"
    var v = b.toDouble()
    var i = -1
    while (v >= 1024 && i < units.size - 1) {
        v /= 1024; i++
    }
    return String.format(Locale.FRANCE, if (v < 10) "%.1f %s" else "%.0f %s", v, units[i])
}

fun fmtSpeed(b: Long) = fmtBytes(b) + "/s"

fun fmtEta(s: Long): String = when {
    s <= 0 || s >= 8_640_000 -> "∞"
    s < 60 -> "$s s"
    s < 3600 -> "${s / 60} min"
    s < 86400 -> "${s / 3600} h ${(s % 3600) / 60} min"
    else -> "${s / 86400} j"
}

fun fmtRatio(r: Double) = String.format(Locale.FRANCE, "%.2f", r)

fun fmtPercent(p: Double) = "${(p * 100).toInt()} %"

fun fmtDate(epochSeconds: Long): String =
    SimpleDateFormat("d MMM yyyy, HH:mm", Locale.FRANCE).format(Date(epochSeconds * 1000))

fun stateLabel(t: Torrent): String = when (t.state) {
    "downloading", "forcedDL" -> "Téléchargement"
    "metaDL", "forcedMetaDL" -> "Récupération des métadonnées"
    "stalledDL" -> "En attente de pairs"
    "uploading", "forcedUP" -> "Partage"
    "stalledUP" -> "Partage (inactif)"
    "queuedDL", "queuedUP" -> "En file d'attente"
    "checkingDL", "checkingUP", "checkingResumeData" -> "Vérification"
    "moving" -> "Déplacement"
    "allocating" -> "Allocation"
    "error" -> "Erreur"
    "missingFiles" -> "Fichiers manquants"
    else -> if (t.isPaused) (if (t.isComplete) "Terminé" else "En pause") else t.state
}
