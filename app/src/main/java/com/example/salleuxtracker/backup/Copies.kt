package com.example.salleuxtracker.backup

import java.time.Instant
import java.time.ZoneId

/** WEEK : une seule copie, rafraîchie chaque semaine. ARCHIVE : copies figées, une toutes les deux semaines. */
enum class CopyKind { WEEK, ARCHIVE }

/** [savedAt] vaut 0 tant que l'écriture n'est pas allée au bout. [legacy] : fichier d'avant le dossier de sauvegardes. [name] : prénom de l'utilisateur. */
data class BackupFile(val id: String, val kind: CopyKind, val savedAt: Long, val legacy: Boolean = false, val name: String = "")

data class Copies(val folderId: String, val weekId: String, val weekAt: Long, val archiveAt: Long)

private const val DAY_MS = 24 * 3600 * 1000L
internal const val WEEK_MS = 7 * DAY_MS
internal const val ARCHIVE_MS = 14 * DAY_MS
private const val ARCHIVES_KEPT = 2

/** Une date dans le futur vient d'une horloge déréglée : on refait la copie. */
internal fun due(last: Long, period: Long, now: Long) = now - last !in 0 until period

/**
 * Met à jour ce qui est trop ancien, et la copie de la semaine dans tous les cas si [force]. Les archives sont
 * écrites depuis le téléphone, jamais depuis l'autre copie : une copie abîmée ne peut pas les contaminer.
 */
suspend fun SheetsApi.refresh(data: Map<SheetTab, List<Row>>, now: Long, weekId: String?, force: Boolean, name: String = ""): Copies {
    val folder = folder()
    val files = backups()

    val archives = files.filter { it.kind == CopyKind.ARCHIVE }
    var complete = archives.filter { it.savedAt > 0 }.sortedByDescending { it.savedAt }
    if (due(complete.firstOrNull()?.savedAt ?: 0, ARCHIVE_MS, now)) {
        val day = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
        // Un fichier resté vide après une coupure est réutilisé.
        val id = archives.find { it.savedAt == 0L }?.id ?: create("Archive du $day", CopyKind.ARCHIVE, folder)
        write(id, data)
        stamp(id, now, name)
        complete = listOf(BackupFile(id, CopyKind.ARCHIVE, now)) + complete
    }
    // Seulement une fois la nouvelle archive complète.
    complete.drop(ARCHIVES_KEPT).forEach { trash(it.id) }

    val weeks = files.filter { it.kind == CopyKind.WEEK }
    val week = weeks.find { it.id == weekId } ?: weeks.maxByOrNull { it.savedAt }
        ?: BackupFile(create(WEEK_NAME, CopyKind.WEEK, folder), CopyKind.WEEK, 0)
    if (week.legacy) adopt(week.id, WEEK_NAME, folder)
    val stale = force || week.legacy || due(week.savedAt, WEEK_MS, now)
    if (stale) {
        write(week.id, data)
        stamp(week.id, now, name)
    }
    return Copies(folder, week.id, if (stale) now else week.savedAt, complete.first().savedAt)
}

private const val WEEK_NAME = "Sauvegarde de la semaine"
