package com.example.salleuxtracker.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant

class HttpException(val code: Int, val body: String) : IOException("HTTP $code")

fun interface Transport {
    /** Renvoie le corps de la réponse, ou lève [HttpException]. */
    fun request(method: String, url: String, body: String?): String
}

class GoogleTransport(private val token: String) : Transport {
    override fun request(method: String, url: String, body: String?): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            // HttpURLConnection ne garantit pas PATCH ; Google accepte cet équivalent.
            connection.requestMethod = if (method == "PATCH") "POST" else method
            if (method == "PATCH") connection.setRequestProperty("X-HTTP-Method-Override", method)
            connection.connectTimeout = 15_000
            connection.readTimeout = 60_000
            connection.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            if (code !in 200..299) {
                throw HttpException(code, connection.errorStream?.use { it.readBytes().decodeToString() }.orEmpty())
            }
            return connection.inputStream.use { it.readBytes().decodeToString() }
        } finally {
            connection.disconnect()
        }
    }
}

/** Accès limité aux fichiers créés par l'app (portée drive.file). */
class SheetsApi(private val http: Transport) {
    private suspend fun call(method: String, url: String, body: JSONObject? = null) =
        withContext(Dispatchers.IO) { JSONObject(http.request(method, url, body?.toString()).ifBlank { "{}" }) }

    private fun encode(s: String) = URLEncoder.encode(s, "UTF-8")

    private suspend fun find(marker: String, fields: String): List<JSONObject> {
        val query = encode("appProperties has { key='$marker' and value='1' } and trashed = false")
        val files = call("GET", "$DRIVE?q=$query&orderBy=${encode("modifiedTime desc")}&pageSize=100&fields=${encode("files($fields)")}").optJSONArray("files")
        return List(files?.length() ?: 0) { files!!.getJSONObject(it) }
    }

    /** Dossier des sauvegardes, créé au besoin ; retrouvé même s'il a été renommé ou déplacé. */
    suspend fun folder(): String = find(FOLDER, "id").firstOrNull()?.getString("id") ?: call(
        "POST", "$DRIVE?fields=id",
        JSONObject().put("name", "Salleux tracker").put("mimeType", "application/vnd.google-apps.folder")
            .put("appProperties", JSONObject().put(FOLDER, "1")),
    ).getString("id")

    /** Toutes les sauvegardes de ce compte, même renommées ou déplacées. */
    suspend fun backups(): List<BackupFile> = find(MARKER, "id,modifiedTime,appProperties").map { file ->
        val properties = file.getJSONObject("appProperties")
        val kind = properties.optString("kind")
        if (kind.isEmpty()) BackupFile(file.getString("id"), CopyKind.WEEK, Instant.parse(file.getString("modifiedTime")).toEpochMilli(), legacy = true)
        else BackupFile(file.getString("id"), CopyKind.valueOf(kind), properties.optString("savedAt").toLongOrNull() ?: 0, name = properties.optString("firstName"))
    }

    suspend fun create(name: String, kind: CopyKind, folder: String): String = call(
        "POST", "$DRIVE?fields=id",
        JSONObject().put("name", name).put("mimeType", "application/vnd.google-apps.spreadsheet").put("parents", JSONArray().put(folder))
            .put("appProperties", JSONObject().put(MARKER, "1").put("kind", kind.name)),
    ).getString("id")

    private suspend fun update(id: String, body: JSONObject, query: String = "") = call("PATCH", "$DRIVE/$id?fields=id$query", body)

    /** Date une copie, une fois son contenu écrit, et y note le prénom ; Drive limite une propriété à 124 octets. */
    suspend fun stamp(id: String, savedAt: Long, name: String) {
        val properties = JSONObject().put("savedAt", "$savedAt")
        if (name.isNotBlank()) properties.put("firstName", name.take(35))
        update(id, JSONObject().put("appProperties", properties))
    }

    /** Range dans le dossier un fichier d'avant les archives. */
    suspend fun adopt(id: String, name: String, folder: String) {
        val parents = call("GET", "$DRIVE/$id?fields=parents").optJSONArray("parents")
        val old = List(parents?.length() ?: 0) { parents!!.getString(it) }.filter { it != folder }
        val move = "&addParents=$folder" + if (old.isEmpty()) "" else "&removeParents=${encode(old.joinToString(","))}"
        update(id, JSONObject().put("name", name).put("appProperties", JSONObject().put("kind", CopyKind.WEEK.name)), move)
    }

    /** Récupérable 30 jours dans la corbeille de Drive. */
    suspend fun trash(id: String) { update(id, JSONObject().put("trashed", true)) }

    /** Id et titre des onglets présents. */
    private suspend fun tabs(sheetId: String): List<Pair<Int, String>> {
        val sheets = call("GET", "$SHEETS/$sheetId?fields=sheets.properties(sheetId,title)").getJSONArray("sheets")
        return (0 until sheets.length()).map { sheets.getJSONObject(it).getJSONObject("properties") }.map { it.optInt("sheetId") to it.getString("title") }
    }

    /**
     * Réécrit tous les onglets en une seule requête, que Google applique entièrement ou pas du tout :
     * une coupure réseau ne peut pas laisser une sauvegarde à moitié vide.
     */
    suspend fun write(sheetId: String, data: Map<SheetTab, List<Row>>) {
        val existing = tabs(sheetId)
        val requests = JSONArray()
        data.forEach { (tab, rows) ->
            val grid = JSONObject().put("rowCount", rows.size + 2).put("columnCount", tab.header.size).put("frozenRowCount", 1)
            val properties = JSONObject().put("sheetId", tab.id).put("gridProperties", grid)
            if (existing.any { it.first == tab.id }) {
                requests.put(
                    JSONObject().put(
                        "updateSheetProperties",
                        JSONObject().put("properties", properties)
                            .put("fields", "gridProperties(rowCount,columnCount,frozenRowCount)"),
                    ),
                )
            } else {
                // Un onglet du même nom créé à la main bloquerait l'ajout.
                existing.find { it.second == tab.title }?.let {
                    requests.put(
                        JSONObject().put(
                            "updateSheetProperties",
                            JSONObject().put("properties", JSONObject().put("sheetId", it.first).put("title", "${tab.title} (ancien ${it.first})")).put("fields", "title"),
                        ),
                    )
                }
                requests.put(JSONObject().put("addSheet", JSONObject().put("properties", properties.put("title", tab.title))))
            }
            val cells = JSONArray().put(row(tab.header, bold = true))
            rows.forEach { cells.put(row(it, bold = false)) }
            requests.put(
                JSONObject().put(
                    "updateCells",
                    JSONObject().put("range", JSONObject().put("sheetId", tab.id)).put("rows", cells)
                        .put("fields", "userEnteredValue,userEnteredFormat.textFormat.bold"),
                ),
            )
        }
        // L'onglet des salles, retirées de l'app.
        existing.find { it == 105 to "Salles" }?.let { requests.put(JSONObject().put("deleteSheet", JSONObject().put("sheetId", it.first))) }
        // L'onglet vide créé d'office par Google.
        if (existing.size == 1 && existing.single().first == 0 && existing.single().second !in data.keys.map { it.title }) {
            requests.put(JSONObject().put("deleteSheet", JSONObject().put("sheetId", 0)))
        }
        call("POST", "$SHEETS/$sheetId:batchUpdate", JSONObject().put("requests", requests))
    }

    private fun row(values: Row, bold: Boolean) = JSONObject().put(
        "values",
        JSONArray().apply {
            values.forEach { v ->
                val cell = JSONObject()
                when (v) {
                    null -> Unit
                    is Number -> cell.put("userEnteredValue", JSONObject().put("numberValue", v))
                    else -> cell.put("userEnteredValue", JSONObject().put("stringValue", v.toString()))
                }
                if (bold) cell.put("userEnteredFormat", JSONObject().put("textFormat", JSONObject().put("bold", true)))
                put(cell)
            }
        },
    )

    suspend fun read(sheetId: String): Map<SheetTab, List<Row>> {
        val wanted = SheetTab.entries
        val ranges = wanted.joinToString("&") { "ranges=" + encode("'${it.title}'") }
        val result = call("GET", "$SHEETS/$sheetId/values:batchGet?$ranges&valueRenderOption=UNFORMATTED_VALUE").getJSONArray("valueRanges")
        return wanted.withIndex().associate { (i, tab) ->
            val rows = result.getJSONObject(i).optJSONArray("values") ?: JSONArray()
            val header = rows.optJSONArray(0)
            val valid = header != null && tab.header.indices.all { i ->
                val found = header.optString(i)
                found == tab.header[i] || (found.isEmpty() && i >= tab.header.size - tab.added)
            }
            if (!valid) {
                throw BackupFormatException("Les colonnes de l'onglet « ${tab.title} » ont été modifiées.")
            }
            tab to (1 until rows.length()).map { r ->
                val row = rows.getJSONArray(r)
                List(row.length()) { c -> row.get(c).takeIf { it != JSONObject.NULL } }
            }
        }
    }

    companion object {
        const val MARKER = "salleuxBackup"
        const val FOLDER = "salleuxFolder"
        private const val DRIVE = "https://www.googleapis.com/drive/v3/files"
        private const val SHEETS = "https://sheets.googleapis.com/v4/spreadsheets"
    }
}
