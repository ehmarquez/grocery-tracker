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
    val knownKeys = existing.map { it.storeKey to it.rawKey }.toMutableSet()
    val merged = existing.toMutableList()
    var added = 0
    for (alias in imported) {
        if (alias.storeKey.isBlank() || alias.rawKey.isBlank() || alias.productName.isBlank()) continue
        val key = alias.storeKey to alias.rawKey
        if (key in knownKeys) continue
        knownKeys += key
        merged += alias
        added++
    }
    return AliasMergeResult(merged, added)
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
