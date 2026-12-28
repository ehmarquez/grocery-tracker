package com.ehmarquez.grocerytracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DataMergeTest {

    private fun receipt(id: String, store: String = "Costco") = Receipt(
        id = id,
        store = store,
        date = LocalDate.of(2026, 12, 20),
        totalCents = 1000,
        items = listOf(LineItem(rawName = "KS CHKN BRST", productName = "Chicken Breast", lineTotalCents = 1000)),
        imagePaths = listOf("/data/user/0/com.ehmarquez.grocerytracker/files/receipts/a.jpg"),
    )

    @Test
    fun addsNewReceiptsAndSkipsOnesAlreadyPresent() {
        val existing = listOf(receipt("r1"))
        val imported = listOf(receipt("r1", store = "Walmart"), receipt("r2"))
        val result = mergeReceipts(existing, imported)
        assertEquals(1, result.added)
        assertEquals(1, result.skipped)
        assertEquals(2, result.receipts.size)
        // The copy already on this device is kept as-is, local edits win.
        assertEquals("Costco", result.receipts.first { it.id == "r1" }.store)
    }

    @Test
    fun importingSameBackupTwiceDoesNotDuplicate() {
        val imported = listOf(receipt("r1"), receipt("r2"))
        val first = mergeReceipts(emptyList(), imported)
        val second = mergeReceipts(first.receipts, imported)
        assertEquals(2, first.added)
        assertEquals(0, second.added)
        assertEquals(2, second.skipped)
        assertEquals(2, second.receipts.size)
    }

    @Test
    fun importedReceiptsDropPhotoPaths() {
        val result = mergeReceipts(emptyList(), listOf(receipt("r1")))
        assertTrue(result.receipts.single().imagePaths.isEmpty())
    }

    @Test
    fun aliasesMergeByStoreAndRawNameKeepingExisting() {
        val existing = listOf(ProductAlias("COSTCO", "KS CHKN BRST", "Chicken Breast", Categories.MEAT))
        val imported = listOf(
            ProductAlias("COSTCO", "KS CHKN BRST", "Chicken", Categories.MEAT),
            ProductAlias("WALMART", "GV MILK", "Milk", Categories.DAIRY),
        )
        val result = mergeAliases(existing, imported)
        assertEquals(1, result.added)
        assertEquals("Chicken Breast", result.aliases.first().productName)
        assertEquals(2, result.aliases.size)
    }

    @Test
    fun categoriesUnionWithoutDefaultsOrDuplicates() {
        val result = mergeCategories(
            listOf("Pet Supplies"),
            listOf("Pet Supplies", "Garden", Categories.MEAT, "  "),
        )
        assertEquals(1, result.added)
        assertEquals(listOf("Pet Supplies", "Garden"), result.categories)
    }
}
