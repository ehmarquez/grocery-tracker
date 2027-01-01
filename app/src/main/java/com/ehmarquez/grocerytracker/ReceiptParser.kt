package com.ehmarquez.grocerytracker

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Turns OCR text from a receipt into a draft [Receipt] for user review.
 *
 * This is deliberately a draft, never a silent save: OCR misreads digits and
 * receipt layouts vary, so the review screen is part of the design. The
 * parser handles generic receipts plus Costco/Walmart quirks (leading item
 * numbers, coupon/discount lines, weight detail lines, tax-code letters).
 */
object ReceiptParser {

    // Amount at end of line, optionally followed by a tax-code letter and/or
    // a trailing minus (Costco prints discounts as "5.00-" or "3.50- H").
    private val amountAtEnd = Regex(
        """(-?\(?\$?\d{1,3}(?:,\d{3})*\.\d{2}\)?|-?\$?\d+\.\d{2})(?:\s*-\s*[A-Z]?|\s*[A-Z]?\s*-?)\s*$"""
    )
    private val weightDetail = Regex(
        """(\d+(?:\.\d+)?)\s*(kg|g|lb|lbs|l|ml)\s*@\s*\$?(\d+(?:\.\d{1,2})?)\s*(?:/\s*(kg|lb|l))?""",
        RegexOption.IGNORE_CASE,
    )
    private val qtyDetail = Regex(
        """^(\d+(?:\.\d+)?)\s*(?:x|@)\s*\$?(\d+(?:\.\d{1,2})?)\s*$""",
        RegexOption.IGNORE_CASE,
    )
    // Leading store item number, including short Costco numbers ("663 GRAY").
    private val leadingSku = Regex("""^(\d{3,13})\s+(?=[A-Za-z*#])""")

    private val knownStores = listOf(
        "Costco", "Walmart", "Metro", "Loblaws", "No Frills", "FreshCo",
        "Sobeys", "Food Basics", "Real Canadian Superstore", "Zehrs",
        "Fortinos", "T&T Supermarket", "Shoppers Drug Mart", "Canadian Tire",
        "Dollarama", "Giant Tiger", "Farm Boy", "Longo's", "Safeway",
        "Save-On-Foods", "IGA", "Provigo", "Maxi", "Super C", "Adonis",
    )

    private val summaryWords = listOf(
        "SUBTOTAL", "SUB TOTAL", "TOTAL SAVINGS", "YOU SAVED", "BALANCE DUE",
        "AMOUNT DUE", "CHANGE DUE", "CHANGE", "CASH", "DEBIT", "VISA",
        "MASTERCARD", "AMEX", "PAYMENT", "TENDER", "THANK YOU", "MEMBER",
        "POINTS", "ITEMS SOLD", "TOTAL ITEMS", "APPROVED", "AUTH",
        "TRANSACTION", "REGISTER", "CASHIER", "STORE #", "GST/HST #",
        "HST #", "TAX INVOICE", "RECEIPT #", "ORDER #",
        "BOTTOM OF BASKET", "BOB COUNT",
    )

    fun parse(
        rawText: String,
        imagePaths: List<String> = emptyList(),
        aliases: List<ProductAlias> = emptyList(),
        productRules: List<ProductRule> = emptyList(),
    ): Receipt {
        val lines = rawText.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val store = detectStore(lines)
        val date = detectDate(lines) ?: LocalDate.now()

        var subtotal: Long? = null
        var tax: Long? = null
        var total: Long? = null
        val items = mutableListOf<LineItem>()
        var pendingQty: Pair<Double, Long>? = null // quantity to unit price cents
        var pendingWeight: Triple<Double, String, Long>? = null

        for (line in lines) {
            val upper = line.uppercase(Locale.CANADA)

            // Weight / quantity detail lines carry no line total of their own.
            weightDetail.find(line)?.let { match ->
                val qty = match.groupValues[1].toDoubleOrNull()
                val unit = match.groupValues[2].lowercase()
                val unitPrice = parseMoneyToCents(match.groupValues[3])
                if (qty != null && unitPrice != null) {
                    val normalized = normalizeWeight(qty, unit, unitPrice)
                    val last = items.lastOrNull()
                    if (last != null && last.unit == "each" && last.quantity == 1.0) {
                        items[items.lastIndex] = last.copy(
                            quantity = normalized.first,
                            unit = normalized.second,
                            unitPriceCents = normalized.third,
                        )
                    } else {
                        pendingWeight = normalized
                    }
                    return@let
                }
            }
            if (weightDetail.containsMatchIn(line) && amountAtEnd.find(line)?.value?.contains('@') != true &&
                upper.contains("@") && (upper.contains("KG") || upper.contains("LB"))
            ) {
                continue
            }
            qtyDetail.matchEntire(line)?.let { match ->
                val qty = match.groupValues[1].toDoubleOrNull()
                val unitPrice = parseMoneyToCents(match.groupValues[2])
                if (qty != null && unitPrice != null) pendingQty = qty to unitPrice
            }
            if (qtyDetail.matches(line)) continue

            val amountMatch = amountAtEnd.find(line) ?: continue
            // Strip the tax-code letter; a trailing minus means negative.
            val amountText = amountMatch.value.trim()
                .replace(Regex("""(?<=\d)\s*-\s*[A-Z]?$"""), "-")
                .trimEnd { it.isLetter() || it.isWhitespace() }
            val parsedAmount = parseMoneyToCents(amountText) ?: continue
            val amount = if (amountText.endsWith("-")) {
                -kotlin.math.abs(parsedAmount)
            } else {
                parsedAmount
            }
            val namePart = line.substring(0, amountMatch.range.first).trim()
                .trim('-', '*', '#', ' ')
            val nameUpper = namePart.uppercase(Locale.CANADA)

            when {
                nameUpper.contains("SUBTOTAL") || nameUpper.contains("SUB TOTAL") -> subtotal = amount
                isTaxLine(nameUpper) -> tax = (tax ?: 0L) + amount
                isTotalLine(nameUpper) -> total = amount
                summaryWords.any { nameUpper.contains(it) } -> Unit // skip summary/payment lines
                namePart.isBlank() -> Unit
                isDiscountLine(nameUpper) ||
                    // Costco coupon references are just numbers around a
                    // slash ("0000390243 / 137959") with a negative amount.
                    (amount < 0 && namePart.count { it.isLetter() } == 0) -> {
                    // The number after the slash is the discounted item's
                    // product number; linking happens after the full parse
                    // so it works whether the coupon prints before or
                    // after the item. Unlinked discounts stay as rows.
                    val referenced = Regex("""\/\s*(\d{3,13})""").find(namePart)
                        ?.groupValues?.get(1)
                        ?: Regex("""\b(\d{3,13})\b""").findAll(namePart)
                            .map { it.groupValues[1] }
                            .firstOrNull { ref ->
                                items.any {
                                    normalizeProductNumber(it.productNumber) ==
                                        normalizeProductNumber(ref)
                                }
                            }
                        ?: ""
                    items += LineItem(
                        rawName = cleanName(namePart),
                        productName = "Discount",
                        category = Categories.OTHER,
                        lineTotalCents = -kotlin.math.abs(amount),
                        productNumber = referenced,
                    )
                }
                else -> {
                    val rawName = cleanName(namePart)
                    if (rawName.length < 2) continue
                    var item = LineItem(
                        rawName = rawName,
                        productName = canonicalProductName(rawName),
                        category = inferCategory(rawName),
                        lineTotalCents = amount,
                        productNumber = leadingSku.find(namePart)?.groupValues?.get(1) ?: "",
                        grossLineTotalCents = amount,
                        lowConfidence = inferCategory(rawName) == Categories.OTHER ||
                            rawName.count { it.isDigit() } > rawName.count { it.isLetter() },
                        packSize = packSizeOf(rawName)?.first,
                        packUnit = packSizeOf(rawName)?.second ?: "",
                    )
                    pendingQty?.let { (qty, unitPrice) ->
                        item = item.copy(quantity = qty, unit = "each", unitPriceCents = unitPrice)
                    }
                    pendingWeight?.let { (qty, unit, unitPrice) ->
                        item = item.copy(quantity = qty, unit = unit, unitPriceCents = unitPrice)
                    }
                    pendingQty = null
                    pendingWeight = null
                    // Global product rule first, then the store+raw-name
                    // alias, so a store-specific correction wins.
                    items += applyAlias(applyProductRule(item, productRules), store, aliases)
                }
            }
        }

        linkDiscounts(items)

        if (total == null && subtotal != null) total = subtotal + (tax ?: 0L)

        return Receipt(
            store = store,
            date = date,
            subtotalCents = subtotal,
            taxCents = tax,
            totalCents = total,
            items = items,
            imagePaths = imagePaths,
            rawOcrText = rawText,
            source = Receipt.SOURCE_OCR,
        )
    }

    /**
     * Fold each discount that references a product number into that item:
     * gross stays the printed price, discount and final paid are recorded
     * separately. With duplicates, each coupon takes the next matching row
     * not yet discounted. Discounts matching nothing stay as their own
     * negative rows so receipt totals still reconcile.
     */
    private fun linkDiscounts(items: MutableList<LineItem>) {
        val discountIndexes = items.indices.filter {
            items[it].productName == "Discount" && items[it].productNumber.isNotBlank()
        }
        val remove = mutableSetOf<Int>()
        for (index in discountIndexes) {
            val discount = items[index]
            val amount = kotlin.math.abs(discount.lineTotalCents)
            val target = items.indices.firstOrNull { i ->
                i !in remove && i != index &&
                    items[i].productName != "Discount" &&
                    items[i].discountCents == 0L &&
                    normalizeProductNumber(items[i].productNumber) ==
                        normalizeProductNumber(discount.productNumber)
            } ?: continue
            val item = items[target]
            items[target] = item.copy(
                grossLineTotalCents = item.grossCents,
                discountCents = item.discountCents + amount,
                lineTotalCents = item.lineTotalCents - amount,
            )
            remove += index
        }
        items.removeAll(remove.map { items[it] }.toSet())
    }

    fun applyAlias(item: LineItem, store: String, aliases: List<ProductAlias>): LineItem {
        val storeKey = storeChainKey(store)
        val rawKey = normalizeKey(item.rawName)
        val number = normalizeProductNumber(item.productNumber)
        // Chain + product number first: it survives garbled names and
        // wording changes, and matches at every location of the chain.
        val alias = (if (number.isNotBlank() && storeKey.isNotBlank()) {
            aliases.firstOrNull {
                it.storeKey == storeKey &&
                    normalizeProductNumber(it.productNumber) == number
            }
        } else null)
            ?: aliases.firstOrNull { it.rawKey == rawKey && it.storeKey == storeKey }
            ?: aliases.firstOrNull { it.rawKey == rawKey && it.storeKey.isEmpty() }
            ?: return item
        return item.copy(
            productName = alias.productName,
            category = alias.category,
            lowConfidence = false,
        )
    }

    fun applyProductRule(item: LineItem, productRules: List<ProductRule>): LineItem {
        val key = normalizeKey(item.productName)
        val rule = productRules.firstOrNull { it.matchProductKey == key } ?: return item
        return item.copy(
            productName = rule.productName,
            category = rule.category,
            lowConfidence = false,
        )
    }

    fun detectStore(lines: List<String>): String {
        val head = lines.take(12).joinToString("\n").uppercase(Locale.CANADA)
        return knownStores.firstOrNull { head.contains(it.uppercase(Locale.CANADA)) } ?: ""
    }

    fun detectDate(lines: List<String>): LocalDate? {
        val patterns = listOf(
            Regex("""\b(\d{4})-(\d{2})-(\d{2})\b"""),
            Regex("""\b(\d{1,2})/(\d{1,2})/(\d{4})\b"""),
            Regex("""\b(\d{1,2})-(\d{1,2})-(\d{4})\b"""),
        )
        for (line in lines) {
            patterns[0].find(line)?.let { m ->
                runCatching {
                    return LocalDate.of(
                        m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt()
                    )
                }
            }
            for (pattern in patterns.drop(1)) {
                pattern.find(line)?.let { m ->
                    val a = m.groupValues[1].toInt()
                    val b = m.groupValues[2].toInt()
                    val year = m.groupValues[3].toInt()
                    // Canadian receipts are usually MM/DD/YYYY; if the first
                    // value cannot be a month, treat it as DD/MM/YYYY.
                    val (month, day) = if (a > 12 && b <= 12) b to a else a to b
                    runCatching { return LocalDate.of(year, month, day) }
                }
            }
            for (format in listOf("MMM d, yyyy", "MMMM d, yyyy", "d MMM yyyy", "dd MMM yyyy")) {
                val regex = Regex("""\b([A-Za-z]{3,9}\.?\s+\d{1,2},?\s+\d{4}|\d{1,2}\s+[A-Za-z]{3,9}\.?\s+\d{4})\b""")
                regex.find(line)?.let { m ->
                    runCatching {
                        return LocalDate.parse(
                            m.groupValues[1].replace(".", "").replace(",", ""),
                            DateTimeFormatter.ofPattern(format.replace(",", ""), Locale.CANADA),
                        )
                    }
                }
            }
        }
        return null
    }

    private fun isTaxLine(nameUpper: String): Boolean =
        nameUpper == "TAX" || nameUpper.startsWith("HST") || nameUpper.startsWith("GST") ||
            nameUpper.startsWith("PST") || nameUpper.startsWith("QST") ||
            nameUpper.contains("TOTAL TAX") || nameUpper.matches(Regex(""".*\b(HST|GST|PST|QST)\b.*"""))

    private fun isTotalLine(nameUpper: String): Boolean =
        (nameUpper == "TOTAL" || nameUpper.endsWith(" TOTAL") ||
            nameUpper.contains("BALANCE DUE") || nameUpper.contains("AMOUNT DUE") ||
            nameUpper.contains("TOTAL DUE")) &&
            !nameUpper.contains("SAVINGS") && !nameUpper.contains("ITEMS")

    private fun isDiscountLine(nameUpper: String): Boolean =
        listOf("COUPON", "INSTANT SAVINGS", "DISCOUNT", "PROMO", "TPD", "PRICE CUT", "SAVINGS")
            .any { nameUpper.contains(it) } && !nameUpper.contains("TOTAL")

    private fun cleanName(name: String): String =
        name.replace(leadingSku, "")
            .replace(Regex("""^\d{3,13}\s+"""), "")
            .replace(Regex("""^[*#\-]+\s*"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

    /** Convert g/ml to kg/L so unit prices compare across package sizes. */
    private fun normalizeWeight(qty: Double, unit: String, unitPriceCents: Long): Triple<Double, String, Long> =
        when (unit) {
            "g" -> Triple(qty / 1000.0, "kg", unitPriceCents * 1000)
            "ml" -> Triple(qty / 1000.0, "L", unitPriceCents * 1000)
            "lbs" -> Triple(qty, "lb", unitPriceCents)
            "l" -> Triple(qty, "L", unitPriceCents)
            else -> Triple(qty, unit, unitPriceCents)
        }

    private val abbreviations = mapOf(
        "CHKN" to "Chicken", "CHK" to "Chicken", "BRST" to "Breast",
        "BNLS" to "Boneless", "SKNLS" to "Skinless", "GRND" to "Ground",
        "BF" to "Beef", "PK" to "Pork", "VEG" to "Vegetable",
        "ORG" to "Organic", "FRZ" to "Frozen", "WHL" to "Whole",
        "MLK" to "Milk", "CHS" to "Cheese", "YGT" to "Yogurt",
        "BTL" to "Bottle", "PKG" to "Pack", "CT" to "Count",
    )
    private val brandTokens = setOf(
        "KS", "KIRKLAND", "SIGNATURE", "GV", "GREAT", "VALUE", "PC",
        "PRESIDENT'S", "CHOICE", "NO", "NAME", "SELECTION", "COMPLIMENTS",
    )

    fun canonicalProductName(rawName: String): String {
        val tokens = rawName.uppercase(Locale.CANADA)
            .replace(Regex("[^A-Z0-9' ]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it !in brandTokens }
            .filterNot { it.matches(Regex("""\d+(\.\d+)?(KG|G|LB|LBS|L|ML|OZ|CT|PK)?""")) }
        if (tokens.isEmpty()) return rawName.trim()
        return tokens.joinToString(" ") { token ->
            abbreviations[token] ?: token.lowercase().replaceFirstChar { it.uppercase() }
        }
    }

    /** Pack size from a raw name: "EGGS 18CT" -> 18 ct, "MILK 2L" -> 2 L. */
    fun packSizeOf(rawName: String): Pair<Double, String>? {
        val match = Regex("""(\d+(?:\.\d+)?)\s*(CT|PK|KG|G|ML|L)\b""", RegexOption.IGNORE_CASE)
            .find(rawName) ?: return null
        val size = match.groupValues[1].toDoubleOrNull() ?: return null
        if (size <= 0) return null
        return size to match.groupValues[2].lowercase()
    }

    fun inferCategory(rawName: String): String {
        val name = " ${rawName.uppercase(Locale.CANADA)} "
        fun has(vararg words: String) = words.any { name.contains(it) }
        return when {
            has("FROZEN", "ICE CREAM", "FRZ ") -> Categories.FROZEN
            has(
                "CHICKEN", "CHKN", " CHK ", "BEEF", "PORK", "TURKEY", "SALMON", "SHRIMP",
                "FISH", "BACON", "SAUSAGE", "HAM", "STEAK", "GROUND", "GRND",
                "LAMB", "TUNA", "SEAFOOD", "WINGS", "RIBS", "MEAT",
            ) -> Categories.MEAT
            has(
                "APPLE", "BANANA", "LETTUCE", "TOMATO", "POTATO", "ONION",
                "CARROT", "PEPPER", "CUCUMBER", "BROCCOLI", "SPINACH",
                "AVOCADO", "LEMON", "ORANGE", "GRAPE", "BERRY", "BERRIES",
                "MUSHROOM", "CELERY", "CABBAGE", "PEACH", "PEAR", "MELON",
                "CORN", "GARLIC", "GINGER", "HERB", "SALAD", "PRODUCE",
            ) -> Categories.PRODUCE
            has(
                "MILK", "MLK", "CHEESE", "CHS", "YOGURT", "YGT", "EGG",
                "BUTTER", "CREAM", "SOUR CREAM", "COTTAGE",
            ) -> Categories.DAIRY
            has("BREAD", "BAGEL", "MUFFIN", "CROISSANT", "BUN", "CAKE", "PIE", "TORTILLA", "PITA") ->
                Categories.BAKERY
            has(
                "COFFEE", "TEA", "JUICE", "SODA", "COLA", "WATER", "POP",
                "LEMONADE", "KOMBUCHA", "BEER", "WINE",
            ) -> Categories.BEVERAGES
            has(
                "CHIPS", "CHOCOLATE", "CANDY", "COOKIE", "CRACKER", "POPCORN",
                "NUTS", "ALMOND", "CASHEW", "GRANOLA", "SNACK",
            ) -> Categories.SNACKS
            has(
                "PASTA", "RICE", "FLOUR", "SUGAR", "OIL", "SAUCE", "SOUP",
                "CEREAL", "OATS", "BEANS", "LENTIL", "PEANUT BUTTER", "JAM",
                "HONEY", "SPICE", "VINEGAR", "NOODLE", "QUINOA", "PANTRY",
            ) -> Categories.PANTRY
            has(
                "DETERGENT", "PAPER TOWEL", "TOILET PAPER", "CLEANER",
                "DISH SOAP", "GARBAGE", "LAUNDRY", "BLEACH", "NAPKIN",
                "FOIL", "WRAP", "BATTER",
            ) -> Categories.HOUSEHOLD
            has(
                "SHAMPOO", "SOAP", "TOOTHPASTE", "DEODORANT", "LOTION",
                "VITAMIN", "MEDICINE", "TISSUE", "RAZOR",
            ) -> Categories.PERSONAL_CARE
            else -> Categories.OTHER
        }
    }
}
