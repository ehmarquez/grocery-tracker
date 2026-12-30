package com.ehmarquez.grocerytracker

import java.util.UUID

/**
 * Merge rules for importing a JSON backup from another device.
 *
 * Receipts are matched by ID: a receipt already on this device is kept
 * exactly as it is (local edits win), and only genuinely new receipts are
 * added, so importing the same backup twice never duplicates anything.
 * Imported receipts lose their image paths because the backup contains
 * receipt data, not the photo files themselves.
 */
data class ReceiptMergeResult(
    val receipts: List<Receipt>,
    val added: Int,
    val skipped: Int,
)

data class AliasMergeResult(
    val aliases: List<ProductAlias>,
    val added: Int,
)

data class CategoryMergeResult(
    val categories: List<String>,
    val added: Int,
)

fun mergeReceipts(existing: List<Receipt>, imported: List<Receipt>): ReceiptMergeResult {
    val knownIds = existing.map { it.id }.toMutableSet()
    val merged = existing.toMutableList()
    var added = 0
    var skipped = 0
    for (receipt in imported) {
        val id = receipt.id.ifBlank { UUID.randomUUID().toString() }
        if (id in knownIds) {
            skipped++
            continue
        }
        knownIds += id
        merged += receipt.copy(
            id = id,
            imagePaths = emptyList(),
            items = receipt.items.map { item ->
                if (item.id.isBlank()) item.copy(id = UUID.randomUUID().toString()) else item
            },
        )
        added++
    }
    return ReceiptMergeResult(merged, added, skipped)
}

fun mergeAliases(existing: List<ProductAlias>, imported: List<ProductAlias>): AliasMergeResult {
    fun keyOf(alias: ProductAlias) =
        Triple(alias.storeKey, alias.rawKey, normalizeProductNumber(alias.productNumber))
    val knownKeys = existing.map { keyOf(it) }.toMutableSet()
    val merged = existing.toMutableList()
    var added = 0
    for (alias in imported) {
        if (alias.storeKey.isBlank() || alias.productName.isBlank()) continue
        if (alias.rawKey.isBlank() && alias.productNumber.isBlank()) continue
        val key = keyOf(alias)
        if (key in knownKeys) continue
        knownKeys += key
        merged += alias
        added++
    }
    return AliasMergeResult(merged, added)
}

data class ProductRuleMergeResult(
    val rules: List<ProductRule>,
    val added: Int,
)

fun mergeProductRules(existing: List<ProductRule>, imported: List<ProductRule>): ProductRuleMergeResult {
    val knownKeys = existing.map { it.matchProductKey }.toMutableSet()
    val merged = existing.toMutableList()
    var added = 0
    for (rule in imported) {
        if (rule.matchProductKey.isBlank() || rule.productName.isBlank()) continue
        if (rule.matchProductKey in knownKeys) continue
        knownKeys += rule.matchProductKey
        merged += rule
        added++
    }
    return ProductRuleMergeResult(merged, added)
}

data class ExistingOverrideResult(
    val receipts: List<Receipt>,
    val updatedItems: Int,
)

/**
 * Rewrite already-saved items that are the same product as an override —
 * matching either the product name before the override or the new one — to
 * the override's product name and category. The receipt being saved
 * ([excludeReceiptId]) is left alone; it already carries the edit.
 */
fun applyOverrideToExisting(
    receipts: List<Receipt>,
    override: ProductOverride,
    excludeReceiptId: String,
): ExistingOverrideResult {
    val matchKeys = setOf(
        normalizeKey(override.originalProductName),
        normalizeKey(override.productName),
    ).filter { it.isNotBlank() }.toSet()
    if (matchKeys.isEmpty()) return ExistingOverrideResult(receipts, 0)
    var updated = 0
    val result = receipts.map { receipt ->
        if (receipt.id == excludeReceiptId) return@map receipt
        receipt.copy(
            items = receipt.items.map { item ->
                if (normalizeKey(item.productName) in matchKeys &&
                    (item.productName != override.productName || item.category != override.category)
                ) {
                    updated++
                    item.copy(productName = override.productName, category = override.category)
                } else item
            },
        )
    }
    return ExistingOverrideResult(result, updated)
}

fun mergeCategories(existing: List<String>, imported: List<String>): CategoryMergeResult {
    val merged = existing.toMutableList()
    var added = 0
    for (category in imported) {
        val name = category.trim()
        if (name.isBlank() || name in Categories.defaults || name in merged) continue
        merged += name
        added++
    }
    return CategoryMergeResult(merged, added)
}

/**
 * Merge a duplicate receipt line into the earlier line for the same product.
 * The target keeps its identity (raw/product name, category, product number,
 * unit); quantity, gross, discount, and final paid all sum, and the regular
 * unit price becomes gross / quantity (the blended average when the two
 * lines were priced differently).
 */
fun mergeDuplicateItems(target: LineItem, duplicate: LineItem): LineItem {
    // A discount line merging into its product is not another unit bought:
    // quantity and gross stay, only the discount (and final) change.
    val duplicateIsDiscount = duplicate.productName.equals("Discount", ignoreCase = true) ||
        duplicate.finalCents < 0 || duplicate.grossCents < 0
    if (duplicateIsDiscount) {
        val amount = if (duplicate.finalCents < 0) -duplicate.finalCents
            else duplicate.discountCents
        val discount = target.discountCents + amount
        return target.copy(
            lineTotalCents = target.grossCents - discount,
            lowConfidence = target.lowConfidence || duplicate.lowConfidence,
            discountCents = discount,
        )
    }
    val quantity = target.quantity + duplicate.quantity
    val gross = target.grossCents + duplicate.grossCents
    val discount = target.discountCents + duplicate.discountCents
    val final = target.finalCents + duplicate.finalCents
    return target.copy(
        quantity = quantity,
        unitPriceCents = if (quantity > 0.0) Math.round(gross / quantity) else null,
        lineTotalCents = final,
        lowConfidence = target.lowConfidence || duplicate.lowConfidence,
        grossLineTotalCents = gross,
        discountCents = discount,
    )
}
