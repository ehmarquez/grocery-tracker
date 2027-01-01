package com.ehmarquez.grocerytracker

import java.time.LocalDate
import java.util.UUID

/** All money is stored as integer cents to avoid floating-point drift. */
data class LineItem(
    val id: String = UUID.randomUUID().toString(),
    val rawName: String = "",
    val productName: String = "",
    val category: String = Categories.OTHER,
    val quantity: Double = 1.0,
    val unit: String = "each",
    val unitPriceCents: Long? = null,
    /** Final amount paid for this line: gross minus any linked discount. */
    val lineTotalCents: Long = 0,
    val lowConfidence: Boolean = false,
    /** Store-chain product/item number as printed, e.g. Costco "4094722". */
    val productNumber: String = "",
    /** Printed (regular) line total before discounts; null on old data. */
    val grossLineTotalCents: Long? = null,
    /** Discount linked to this item, as a positive amount. */
    val discountCents: Long = 0,
    /** Pack size for packaged goods, e.g. 18 ct eggs, 2 L milk, 500 g cheese. */
    val packSize: Double? = null,
    val packUnit: String = "",
) {
    /** Regular-price line total. Old items have no discount, so gross = final. */
    val grossCents: Long get() = grossLineTotalCents ?: (lineTotalCents + discountCents)

    /** Final paid line total (same value as [lineTotalCents], named for clarity). */
    val finalCents: Long get() = lineTotalCents

    /**
     * Price per kg / L / each, when it can be derived honestly. Weight is
     * always normalized to kg (lb purchases convert at [LB_PER_KG]) so kg
     * and lb history for a product form one comparable series.
     * [unitPriceCents], when set, is the price per one [unit] as entered.
     */
    /**
     * Regular (gross) unit price, normalized to kg/L/each. This is the
     * default history series; [normalizedFinalUnitPriceCents] is the sale
     * series. [unitPriceCents], when set, is the gross price per [unit].
     */
    val normalizedUnitPriceCents: Long?
        get() {
            val perUnit = unitPriceCents?.toDouble()
                ?: if (quantity > 0.0) grossCents / quantity else return null
            return normalizedPrice(perUnit)
        }

    /** Final paid (sale) unit price, normalized the same way. */
    val normalizedFinalUnitPriceCents: Long?
        get() = if (quantity > 0.0) normalizedPrice(finalCents / quantity) else null

    private fun normalizedPrice(perUnit: Double): Long {
        val normalized = when {
            unit.lowercase() in listOf("lb", "lbs") -> perUnit * LB_PER_KG
            unit.lowercase() in listOf("g", "ml") -> perUnit * 1000.0
            // Packaged goods sold by the each: divide by pack contents so
            // 12ct vs 18ct eggs and 2L vs 4L milk compare honestly.
            packSize != null && packSize > 0 -> when (packUnit.lowercase()) {
                "g" -> perUnit / packSize * 100.0
                "kg" -> perUnit / packSize
                "ml" -> perUnit / packSize * 1000.0
                "l" -> perUnit / packSize
                else -> perUnit / packSize
            }
            else -> perUnit
        }
        return Math.round(normalized)
    }

    val normalizedUnitLabel: String
        get() = when {
            unit.lowercase() in listOf("kg", "g", "lb", "lbs") -> "kg"
            unit.lowercase() in listOf("l", "ml") -> "L"
            packSize != null && packSize > 0 -> when (packUnit.lowercase()) {
                "g" -> "100g"
                "kg" -> "kg"
                "ml", "l" -> "L"
                else -> "each"
            }
            else -> "each"
        }

    companion object {
        const val LB_PER_KG = 2.2046226218
    }
}

data class Receipt(
    val id: String = UUID.randomUUID().toString(),
    val store: String = "",
    val date: LocalDate = LocalDate.now(),
    val subtotalCents: Long? = null,
    val taxCents: Long? = null,
    val totalCents: Long? = null,
    val items: List<LineItem> = emptyList(),
    val imagePaths: List<String> = emptyList(),
    val rawOcrText: String = "",
    val source: String = SOURCE_MANUAL,
    val createdAtMillis: Long = System.currentTimeMillis(),
) {
    val itemsTotalCents: Long get() = items.sumOf { it.lineTotalCents }

    /** Best available spend figure: printed total, else items + tax. */
    val spendCents: Long
        get() = totalCents ?: (itemsTotalCents + (taxCents ?: 0L))

    /**
     * Difference between the printed total and items + tax.
     * Null when the receipt total is unknown.
     */
    val reconciliationDiffCents: Long?
        get() = totalCents?.let { it - (itemsTotalCents + (taxCents ?: 0L)) }

    companion object {
        const val SOURCE_MANUAL = "manual"
        const val SOURCE_OCR = "ocr"
    }
}

/** A remembered correction: this raw receipt name means this product/category. */
data class ProductAlias(
    val storeKey: String,
    val rawKey: String,
    val productName: String,
    val category: String,
    /** Chain product number this correction also matches on, when known. */
    val productNumber: String = "",
)

/**
 * A global correction keyed by normalized product name: any future item read
 * in as [matchProductKey] (any store, any receipt wording) becomes
 * [productName] in [category].
 */
data class ProductRule(
    val matchProductKey: String,
    val productName: String,
    val category: String,
)

/** One manual override from the review screen, with its chosen scope. */
data class ProductOverride(
    val originalProductName: String,
    val productName: String,
    val category: String,
    val applyToExisting: Boolean,
    val applyToFuture: Boolean,
)

object Categories {
    const val MEAT = "Meat"
    const val PRODUCE = "Produce"
    const val DAIRY = "Dairy & Eggs"
    const val BAKERY = "Bakery"
    const val PANTRY = "Pantry"
    const val FROZEN = "Frozen"
    const val BEVERAGES = "Beverages"
    const val SNACKS = "Snacks"
    const val HOUSEHOLD = "Household"
    const val PERSONAL_CARE = "Personal Care"
    const val OTHER = "Other"

    val defaults = listOf(
        MEAT, PRODUCE, DAIRY, BAKERY, PANTRY, FROZEN,
        BEVERAGES, SNACKS, HOUSEHOLD, PERSONAL_CARE, OTHER,
    )
}

fun normalizeKey(value: String): String =
    value.uppercase().replace(Regex("[^A-Z0-9]+"), " ").trim().replace(Regex("\\s+"), " ")

fun formatMoney(cents: Long): String {
    val sign = if (cents < 0) "-" else ""
    val abs = kotlin.math.abs(cents)
    return "%s$%d.%02d".format(sign, abs / 100, abs % 100)
}

fun parseMoneyToCents(text: String): Long? {
    val cleaned = text.trim().replace("$", "").replace(",", "")
    if (cleaned.isEmpty()) return null
    val negative = cleaned.startsWith("(") && cleaned.endsWith(")") || cleaned.startsWith("-")
    val numeric = cleaned.trim('(', ')', '-', '+')
    val value = numeric.toDoubleOrNull() ?: return null
    val cents = Math.round(value * 100.0)
    return if (negative) -cents else cents
}

fun centsToInput(cents: Long?): String =
    cents?.let { "%.2f".format(it / 100.0) } ?: ""

/** Product numbers compare without leading zeros: "0663" is "663". */
fun normalizeProductNumber(value: String): String =
    value.trim().uppercase().trimStart('0').ifBlank { if (value.isBlank()) "" else "0" }

/**
 * Chain-level store key: every Costco location shares "COSTCO", so product
 * numbers match chain-wide but never across chains. Unknown stores key on
 * their full normalized name.
 */
fun storeChainKey(store: String): String {
    val upper = store.uppercase()
    val chains = listOf(
        "COSTCO", "WALMART", "METRO", "LOBLAWS", "NO FRILLS", "FRESHCO",
        "SOBEYS", "FOOD BASICS", "REAL CANADIAN SUPERSTORE", "ZEHRS",
        "FORTINOS", "SHOPPERS DRUG MART", "CANADIAN TIRE", "DOLLARAMA",
        "GIANT TIGER", "FARM BOY", "SAFEWAY", "SAVE-ON-FOODS", "IGA",
        "PROVIGO", "MAXI", "SUPER C", "ADONIS",
    )
    return chains.firstOrNull { upper.contains(it) } ?: normalizeKey(store)
}
