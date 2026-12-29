package com.example.salleuxtracker.backup

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

class HttpException(val code: Int, val body: String) : IOException("HTTP $code")

fun interface Transport {
    /** Renvoie le corps de la réponse, ou lève [HttpException]. */
    fun request(method: String, url: String, body: String?): String
}

class GoogleTransport(private val token: String) : Transport {
    override fun request(method: String, url: String, body: String?): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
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

    /** Id de la sauvegarde la plus récente de ce compte, même si le fichier a été renommé. */
    suspend fun findBackup(): String? {
        val query = encode("appProperties has { key='$MARKER' and value='1' } and trashed = false")
        val files = call("GET", "$DRIVE?q=$query&orderBy=${encode("modifiedTime desc")}&pageSize=1&fields=files(id)").optJSONArray("files")
        return files?.optJSONObject(0)?.getString("id")
    }

    suspend fun create(): String = call(
        "POST", "$DRIVE?fields=id",
        JSONObject().put("name", "Salleux tracker").put("mimeType", "application/vnd.google-apps.spreadsheet")
            .put("appProperties", JSONObject().put(MARKER, "1")),
    ).getString("id")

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
        private const val DRIVE = "https://www.googleapis.com/drive/v3/files"
        private const val SHEETS = "https://sheets.googleapis.com/v4/spreadsheets"
    }
}
