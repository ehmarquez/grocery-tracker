package com.ehmarquez.grocerytracker

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import java.time.LocalDate

/**
 * Local-first storage: one JSON document in the app's private files dir.
 * No account, no server, no network. Receipt images are copied into
 * files/receipts/ so they survive the source photo being deleted.
 *
 * The format is intentionally plain JSON so export/backup is the same file,
 * and a future move to Room/SQLite can import it without loss.
 */
class GroceryRepository(private val context: Context) {

    private val dataFile = File(context.filesDir, "grocery-data.json")
    val receiptsDir: File = File(context.filesDir, "receipts").apply { mkdirs() }

    data class Data(
        val receipts: List<Receipt> = emptyList(),
        val aliases: List<ProductAlias> = emptyList(),
        val customCategories: List<String> = emptyList(),
        val productRules: List<ProductRule> = emptyList(),
        val trashedReceipts: List<Receipt> = emptyList(),
    )

    var lastLoadWasCorrupt: Boolean = false
        private set

    fun load(): Data {
        if (!dataFile.exists()) return Data()
        return runCatching { decode(JSONObject(dataFile.readText())) }.getOrElse {
            // Preserve the corrupt file for recovery instead of silently
            // presenting an empty database that the next save overwrites.
            lastLoadWasCorrupt = true
            runCatching {
                dataFile.copyTo(
                    File(dataFile.parentFile, "grocery-data.corrupt-${System.currentTimeMillis()}.json"),
                    overwrite = false,
                )
            }
            Data()
        }
    }

    /** Zip backup: JSON data plus receipt photo files. */
    fun exportZip(data: Data): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("grocery-tracker-backup.json"))
            zip.write(exportJson(data).toByteArray())
            zip.closeEntry()
            val seen = mutableSetOf<String>()
            (data.receipts + data.trashedReceipts).forEach { receipt ->
                receipt.imagePaths.forEach { path ->
                    val file = File(path)
                    if (file.exists() && seen.add(file.name)) {
                        zip.putNextEntry(ZipEntry("receipts/${file.name}"))
                        zip.write(file.readBytes())
                        zip.closeEntry()
                    }
                }
            }
        }
        return out.toByteArray()
    }

    fun parseImportZip(bytes: ByteArray): Data {
        var json: String? = null
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                val content = zip.readBytes()
                when {
                    entry.name.endsWith(".json") -> json = content.toString(Charsets.UTF_8)
                    entry.name.startsWith("receipts/") -> {
                        val target = File(receiptsDir, File(entry.name).name)
                        if (!target.exists()) target.writeBytes(content)
                    }
                }
                entry = zip.nextEntry
            }
        }
        val text = json ?: throw IllegalArgumentException(
            "That zip does not contain a Grocery Tracker backup."
        )
        val decoded = decode(JSONObject(text))
        // Remap photo paths to this device's receipts dir by file name.
        fun remap(receipt: Receipt) = receipt.copy(
            imagePaths = receipt.imagePaths.mapNotNull { path ->
                File(receiptsDir, File(path).name).takeIf { it.exists() }?.absolutePath
            }
        )
        return decoded.copy(
            receipts = decoded.receipts.map { remap(it) },
            trashedReceipts = decoded.trashedReceipts.map { remap(it) },
        )
    }

    fun save(data: Data) {
        runCatching {
            if (dataFile.exists()) {
                dataFile.copyTo(
                    File(dataFile.parentFile, "grocery-data.backup.json"), overwrite = true,
                )
            }
        }
        val tmp = File(dataFile.parentFile, "grocery-data.json.tmp")
        tmp.writeText(encode(data).toString(2))
        tmp.renameTo(dataFile)
    }

    fun exportJson(data: Data): String = encode(data).toString(2)

    private val draftFile = File(context.filesDir, "draft-receipt.json")
    fun saveDraft(receipt: Receipt, isNew: Boolean) {
        runCatching {
            val root = JSONObject()
            root.put("isNew", isNew)
            root.put("receipt", encodeReceipt(receipt))
            draftFile.writeText(root.toString())
        }
    }
    fun loadDraft(): Pair<Receipt, Boolean>? {
        if (!draftFile.exists()) return null
        return runCatching {
            val root = JSONObject(draftFile.readText())
            val wrapper = JSONObject()
            wrapper.put("receipts", JSONArray().put(root.getJSONObject("receipt")))
            decode(wrapper).receipts.firstOrNull()?.let { it to root.optBoolean("isNew", true) }
        }.getOrNull()
    }
    fun clearDraft() { runCatching { draftFile.delete() } }

    /**
     * Parse a JSON backup exported by this app (possibly on another device).
     * Throws IllegalArgumentException with a user-readable message when the
     * file is not a Grocery Tracker backup or is from a newer format.
     * Receipt photo paths are dropped: the backup holds data, not photos.
     */
    fun parseImport(text: String): Data {
        val root = runCatching { JSONObject(text) }.getOrElse {
            throw IllegalArgumentException("That file is not a Grocery Tracker JSON backup.")
        }
        if (!root.has("receipts")) {
            throw IllegalArgumentException("That file is not a Grocery Tracker JSON backup.")
        }
        val version = root.optInt("version", 1)
        if (version > 1) {
            throw IllegalArgumentException(
                "That backup uses format version $version, which is newer than this app understands. Update the app first."
            )
        }
        val decoded = decode(root)
        return decoded.copy(
            receipts = decoded.receipts.map { it.copy(imagePaths = emptyList()) },
        )
    }

    fun exportCsv(data: Data): String {
        val sb = StringBuilder()
        sb.appendLine("date,store,product,raw_name,product_number,category,quantity,unit,regular_unit_price_cad,sale_unit_price_cad,unit_price_per,gross_total_cad,discount_cad,final_total_cad,receipt_total_cad,source")
        for (receipt in data.receipts.sortedBy { it.date }) {
            for (item in receipt.items) {
                sb.appendLine(
                    listOf(
                        receipt.date.toString(),
                        csv(receipt.store),
                        csv(item.productName),
                        csv(item.rawName),
                        csv(item.productNumber),
                        csv(item.category),
                        trimNumber(item.quantity),
                        csv(item.unit),
                        item.normalizedUnitPriceCents?.let { "%.2f".format(it / 100.0) } ?: "",
                        item.normalizedFinalUnitPriceCents?.let { "%.2f".format(it / 100.0) } ?: "",
                        item.normalizedUnitLabel,
                        "%.2f".format(item.grossCents / 100.0),
                        "%.2f".format(item.discountCents / 100.0),
                        "%.2f".format(item.finalCents / 100.0),
                        receipt.totalCents?.let { "%.2f".format(it / 100.0) } ?: "",
                        receipt.source,
                    ).joinToString(",")
                )
            }
        }
        return sb.toString()
    }

    private fun csv(value: String): String =
        if (value.contains(',') || value.contains('"') || value.contains('\n')) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else value

    private fun trimNumber(value: Double): String =
        if (value == value.toLong().toDouble()) value.toLong().toString()
        else "%.3f".format(value).trimEnd('0').trimEnd('.')

    private fun encode(data: Data): JSONObject {
        val root = JSONObject()
        root.put("version", 1)
        root.put("receipts", JSONArray().apply {
            data.receipts.forEach { put(encodeReceipt(it)) }
        })
        root.put("aliases", JSONArray().apply {
            data.aliases.forEach {
                put(JSONObject().apply {
                    put("storeKey", it.storeKey)
                    put("rawKey", it.rawKey)
                    put("productName", it.productName)
                    put("category", it.category)
                    put("productNumber", it.productNumber)
                })
            }
        })
        root.put("customCategories", JSONArray(data.customCategories))
        root.put("trashedReceipts", JSONArray().apply {
            data.trashedReceipts.forEach { put(encodeReceipt(it)) }
        })
        root.put("productRules", JSONArray().apply {
            data.productRules.forEach {
                put(JSONObject().apply {
                    put("matchProductKey", it.matchProductKey)
                    put("productName", it.productName)
                    put("category", it.category)
                })
            }
        })
        return root
    }

    private fun encodeReceipt(receipt: Receipt): JSONObject = JSONObject().apply {
        put("id", receipt.id)
        put("store", receipt.store)
        put("date", receipt.date.toString())
        receipt.subtotalCents?.let { put("subtotalCents", it) }
        receipt.taxCents?.let { put("taxCents", it) }
        receipt.totalCents?.let { put("totalCents", it) }
        put("source", receipt.source)
        put("createdAtMillis", receipt.createdAtMillis)
        put("rawOcrText", receipt.rawOcrText)
        put("imagePaths", JSONArray(receipt.imagePaths))
        put("items", JSONArray().apply {
            receipt.items.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("rawName", item.rawName)
                    put("productName", item.productName)
                    put("category", item.category)
                    put("quantity", item.quantity)
                    put("unit", item.unit)
                    item.unitPriceCents?.let { put("unitPriceCents", it) }
                    put("lineTotalCents", item.lineTotalCents)
                    put("lowConfidence", item.lowConfidence)
                    put("productNumber", item.productNumber)
                    put("grossLineTotalCents", item.grossCents)
                    put("discountCents", item.discountCents)
                    item.packSize?.let { put("packSize", it) }
                    put("packUnit", item.packUnit)
                })
            }
        })
    }

    private fun decode(root: JSONObject): Data {
        val receipts = mutableListOf<Receipt>()
        val receiptsJson = root.optJSONArray("receipts") ?: JSONArray()
        for (i in 0 until receiptsJson.length()) {
            val r = receiptsJson.getJSONObject(i)
            val items = mutableListOf<LineItem>()
            val itemsJson = r.optJSONArray("items") ?: JSONArray()
            for (j in 0 until itemsJson.length()) {
                val item = itemsJson.getJSONObject(j)
                items += LineItem(
                    id = item.optString("id"),
                    rawName = item.optString("rawName"),
                    productName = item.optString("productName"),
                    category = item.optString("category", Categories.OTHER),
                    quantity = item.optDouble("quantity", 1.0),
                    unit = item.optString("unit", "each"),
                    unitPriceCents = if (item.has("unitPriceCents")) item.getLong("unitPriceCents") else null,
                    lineTotalCents = item.optLong("lineTotalCents"),
                    lowConfidence = item.optBoolean("lowConfidence"),
                    productNumber = item.optString("productNumber"),
                    grossLineTotalCents = if (item.has("grossLineTotalCents")) {
                        item.getLong("grossLineTotalCents")
                    } else null,
                    discountCents = item.optLong("discountCents"),
                    packSize = if (item.has("packSize")) item.optDouble("packSize") else null,
                    packUnit = item.optString("packUnit"),
                )
            }
            val images = mutableListOf<String>()
            val imagesJson = r.optJSONArray("imagePaths") ?: JSONArray()
            for (j in 0 until imagesJson.length()) images += imagesJson.getString(j)
            receipts += Receipt(
                id = r.optString("id"),
                store = r.optString("store"),
                date = runCatching { LocalDate.parse(r.optString("date")) }.getOrElse { LocalDate.now() },
                subtotalCents = if (r.has("subtotalCents")) r.getLong("subtotalCents") else null,
                taxCents = if (r.has("taxCents")) r.getLong("taxCents") else null,
                totalCents = if (r.has("totalCents")) r.getLong("totalCents") else null,
                items = items,
                imagePaths = images,
                rawOcrText = r.optString("rawOcrText"),
                source = r.optString("source", Receipt.SOURCE_MANUAL),
                createdAtMillis = r.optLong("createdAtMillis"),
            )
        }
        val aliases = mutableListOf<ProductAlias>()
        val aliasesJson = root.optJSONArray("aliases") ?: JSONArray()
        for (i in 0 until aliasesJson.length()) {
            val a = aliasesJson.getJSONObject(i)
            aliases += ProductAlias(
                storeKey = a.optString("storeKey"),
                rawKey = a.optString("rawKey"),
                productName = a.optString("productName"),
                category = a.optString("category", Categories.OTHER),
                productNumber = a.optString("productNumber"),
            )
        }
        val custom = mutableListOf<String>()
        val customJson = root.optJSONArray("customCategories") ?: JSONArray()
        for (i in 0 until customJson.length()) custom += customJson.getString(i)
        val rules = mutableListOf<ProductRule>()
        val rulesJson = root.optJSONArray("productRules") ?: JSONArray()
        for (i in 0 until rulesJson.length()) {
            val r = rulesJson.getJSONObject(i)
            rules += ProductRule(
                matchProductKey = r.optString("matchProductKey"),
                productName = r.optString("productName"),
                category = r.optString("category", Categories.OTHER),
            )
        }
        val trashedJson = root.optJSONArray("trashedReceipts")
        val trashed = if (trashedJson != null && trashedJson.length() > 0) {
            val wrapper = JSONObject()
            wrapper.put("receipts", trashedJson)
            decode(wrapper).receipts
        } else emptyList()
        return Data(receipts, aliases, custom, rules, trashed)
    }
}
