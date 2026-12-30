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
    fun overrideRewritesExistingItemsWithSameProduct() {
        val old = receipt("r1").copy(
            items = listOf(
                LineItem(rawName = "KS CHKN BRST", productName = "Chicken Breast", category = Categories.MEAT, lineTotalCents = 1000),
                LineItem(rawName = "MILK", productName = "Milk", category = Categories.DAIRY, lineTotalCents = 500),
            ),
        )
        val current = receipt("r2")
        val override = ProductOverride(
            originalProductName = "Chicken Breast",
            productName = "Chicken Breast",
            category = "Poultry",
            applyToExisting = true,
            applyToFuture = true,
        )
        val result = applyOverrideToExisting(listOf(old, current), override, excludeReceiptId = "r2")
        assertEquals(1, result.updatedItems)
        assertEquals("Poultry", result.receipts[0].items[0].category)
        assertEquals(Categories.DAIRY, result.receipts[0].items[1].category)
        // The receipt being saved is excluded.
        assertEquals(Categories.OTHER, result.receipts[1].items[0].category)
    }

    @Test
    fun productRulesMergeByMatchKeyKeepingExisting() {
        val existing = listOf(ProductRule("CHICKEN BREAST", "Chicken Breast", "Poultry"))
        val imported = listOf(
            ProductRule("CHICKEN BREAST", "Chicken Breast", Categories.MEAT),
            ProductRule("MILK", "Milk", Categories.DAIRY),
        )
        val result = mergeProductRules(existing, imported)
        assertEquals(1, result.added)
        assertEquals("Poultry", result.rules.first().category)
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
    @Test
    fun aliasesWithDifferentProductNumbersBothMerge() {
        val existing = listOf(
            ProductAlias("COSTCO", "WOOLITE DARK", "Woolite Dark", Categories.HOUSEHOLD, "4094722")
        )
        val imported = listOf(
            ProductAlias("COSTCO", "WOOLITE DARK", "Woolite", Categories.HOUSEHOLD, "4094722"),
            ProductAlias("COSTCO", "WOOLITE DARK", "Woolite Dark 2", Categories.HOUSEHOLD, "5555555"),
        )
        val result = mergeAliases(existing, imported)
        assertEquals(1, result.added)
        assertEquals(2, result.aliases.size)
    }

    @Test
    fun duplicateMergeSumsQuantityGrossDiscountAndFinal() {
        val target = LineItem(
            rawName = "WOOLITE DARK", productName = "Woolite Dark",
            category = Categories.HOUSEHOLD, quantity = 1.0, unit = "each",
            unitPriceCents = 2399, lineTotalCents = 1899,
            productNumber = "4094722", grossLineTotalCents = 2399, discountCents = 500,
        )
        val duplicate = target.copy(lineTotalCents = 2399, discountCents = 0)
        val merged = mergeDuplicateItems(target, duplicate)
        assertEquals(2.0, merged.quantity, 0.0)
        assertEquals(4798L, merged.grossCents)
        assertEquals(500L, merged.discountCents)
        assertEquals(4298L, merged.finalCents)
        assertEquals(2399L, merged.unitPriceCents)
        assertEquals("4094722", merged.productNumber)
    }

    @Test
    fun discountLineMergeKeepsQuantityAndGross() {
        val target = LineItem(
            rawName = "WOOLITE DARK", productName = "Woolite Dark",
            category = Categories.HOUSEHOLD, quantity = 1.0, unit = "each",
            unitPriceCents = 2399, lineTotalCents = 2399,
            productNumber = "4094722", grossLineTotalCents = 2399, discountCents = 0,
        )
        val discountLine = LineItem(
            rawName = "0000390243 / 4094722", productName = "Discount",
            category = Categories.OTHER, quantity = 1.0, unit = "each",
            unitPriceCents = -500, lineTotalCents = -500,
            productNumber = "4094722", grossLineTotalCents = -500, discountCents = 0,
        )
        val merged = mergeDuplicateItems(target, discountLine)
        assertEquals(1.0, merged.quantity, 0.0)
        assertEquals(2399L, merged.grossCents)
        assertEquals(500L, merged.discountCents)
        assertEquals(1899L, merged.finalCents)
        assertEquals(2399L, merged.unitPriceCents)
    }
}
