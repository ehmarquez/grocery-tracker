package com.ehmarquez.grocerytracker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class ReceiptParserTest {

    @Test
    fun parsesCostcoReceiptWithSkuNumbersAndCoupon() {
        val receipt = ReceiptParser.parse(
            """
            COSTCO WHOLESALE
            Windsor
            12/20/2026
            1234567 KS CHKN BRST 24.99
            7654321 ORGANIC BANANAS 6.99
            1112223 PAPER TOWEL 19.99
            INSTANT SAVINGS -5.00
            SUBTOTAL 46.97
            HST 2.60
            TOTAL 49.57
            VISA 49.57
            """.trimIndent()
        )

        assertEquals("Costco", receipt.store)
        assertEquals(LocalDate.of(2026, 12, 20), receipt.date)
        assertEquals(4957L, receipt.totalCents)
        assertEquals(260L, receipt.taxCents)
        assertEquals(4, receipt.items.size)

        val chicken = receipt.items.first { it.productName.contains("Chicken") }
        assertEquals("KS CHKN BRST", chicken.rawName)
        assertEquals("Chicken Breast", chicken.productName)
        assertEquals(Categories.MEAT, chicken.category)
        assertEquals(2499L, chicken.lineTotalCents)
        assertEquals("1234567", chicken.productNumber)
        assertEquals(2499L, chicken.grossCents)
        assertEquals(0L, chicken.discountCents)

        val discount = receipt.items.first { it.productName == "Discount" }
        assertEquals(-500L, discount.lineTotalCents)
        assertEquals(0L, receipt.reconciliationDiffCents)
    }

    @Test
    fun parsesWalmartWeightDetailForUnitPrice() {
        val receipt = ReceiptParser.parse(
            """
            Walmart
            2026-12-21
            CHICKEN BREAST 18.72
            1.440 kg @ 13.00/kg
            WHOLE MILK 4L 6.48
            SUBTOTAL 25.20
            TAX 0.00
            TOTAL 25.20
            """.trimIndent()
        )

        assertEquals("Walmart", receipt.store)
        val chicken = receipt.items.first { it.productName.contains("Chicken") }
        assertEquals(1.44, chicken.quantity, 0.001)
        assertEquals("kg", chicken.unit)
        assertEquals(1300L, chicken.normalizedUnitPriceCents)
        assertEquals(Categories.DAIRY, receipt.items[1].category)
    }

    @Test
    fun lbPurchasesNormalizeToKgForHistory() {
        // $5.91/lb is $13.03/kg; kg and lb history must compare directly.
        val byLb = LineItem(
            productName = "Chicken Breast", quantity = 3.17, unit = "lb",
            unitPriceCents = 591, lineTotalCents = 1872,
        )
        assertEquals("kg", byLb.normalizedUnitLabel)
        assertEquals(1303L, byLb.normalizedUnitPriceCents)
        val byKg = LineItem(
            productName = "Chicken Breast", quantity = 1.44, unit = "kg",
            lineTotalCents = 1872,
        )
        assertEquals(1300L, byKg.normalizedUnitPriceCents)
        // OCR weight line in lb.
        val receipt = ReceiptParser.parse(
            "Walmart\nCHICKEN BREAST 18.72\n3.17 lb @ 5.91/lb\nTOTAL 18.72"
        )
        val chicken = receipt.items.single()
        assertEquals("lb", chicken.unit)
        assertEquals(1303L, chicken.normalizedUnitPriceCents)
        assertEquals("kg", chicken.normalizedUnitLabel)
    }

    @Test
    fun parsesQuantityDetail() {
        val receipt = ReceiptParser.parse(
            """
            Metro
            12/22/2026
            2 @ 3.99
            GREEK YOGURT 7.98
            TOTAL 7.98
            """.trimIndent()
        )
        val yogurt = receipt.items.single()
        assertEquals(2.0, yogurt.quantity, 0.001)
        assertEquals(399L, yogurt.normalizedUnitPriceCents)
        assertEquals(Categories.DAIRY, yogurt.category)
    }

    @Test
    fun rememberedAliasOverridesCanonicalNameAndCategory() {
        val alias = ProductAlias(
            storeKey = normalizeKey("Costco"),
            rawKey = normalizeKey("KS CHKN BRST"),
            productName = "Chicken Breast (Costco pack)",
            category = Categories.MEAT,
        )
        val receipt = ReceiptParser.parse(
            "COSTCO\n1234567 KS CHKN BRST 24.99\nTOTAL 24.99",
            aliases = listOf(alias),
        )
        assertEquals("Chicken Breast (Costco pack)", receipt.items.single().productName)
        assertTrue(!receipt.items.single().lowConfidence)
    }

    @Test
    fun chkAbbreviationIsChickenInMeatCategory() {
        assertEquals("Chicken Thigh", ReceiptParser.canonicalProductName("CHK THIGH"))
        assertEquals(Categories.MEAT, ReceiptParser.inferCategory("CHK THIGH"))
        assertEquals(Categories.MEAT, ReceiptParser.inferCategory("CHKN THIGH"))
    }

    @Test
    fun productRuleAppliesAcrossStoresAndWordings() {
        val rule = ProductRule(
            matchProductKey = normalizeKey("Chicken Breast"),
            productName = "Chicken Breast",
            category = "Poultry",
        )
        val walmart = ReceiptParser.parse(
            "Walmart\nCHICKEN BREAST 18.72\nTOTAL 18.72",
            productRules = listOf(rule),
        )
        assertEquals("Poultry", walmart.items.single().category)
        val costco = ReceiptParser.parse(
            "COSTCO\n1234567 KS CHKN BRST 24.99\nTOTAL 24.99",
            productRules = listOf(rule),
        )
        assertEquals("Chicken Breast", costco.items.single().productName)
        assertEquals("Poultry", costco.items.single().category)
    }

    @Test
    fun storeAliasWinsOverProductRule() {
        val rule = ProductRule(normalizeKey("Chicken Breast"), "Chicken Breast", "Poultry")
        val alias = ProductAlias(
            storeKey = normalizeKey("Costco"),
            rawKey = normalizeKey("KS CHKN BRST"),
            productName = "Chicken Breast (Costco pack)",
            category = Categories.MEAT,
        )
        val receipt = ReceiptParser.parse(
            "COSTCO\n1234567 KS CHKN BRST 24.99\nTOTAL 24.99",
            aliases = listOf(alias),
            productRules = listOf(rule),
        )
        assertEquals("Chicken Breast (Costco pack)", receipt.items.single().productName)
        assertEquals(Categories.MEAT, receipt.items.single().category)
    }

    @Test
    fun parsesRealCostcoReceiptWithTrailingMinusDiscounts() {
        // Transcribed from a real Windsor Costco receipt (member number
        // omitted): SKU numbers, tax-code H, coupon references with
        // trailing-minus discounts, Bottom of Basket markers, duplicates.
        val receipt = ReceiptParser.parse(
            """
            COSTCO WHOLESALE
            Windsor #534
            4094722 WOOLITE DARK 23.99 H
            1704012 WELCH'S 60CT 15.99 H
            1060161 COMPOST BAG 12.89 H
            4788 LAC FREE 2% 5.79
            4788 LAC FREE 2% 5.79
            4788 LAC FREE 2% 5.79
            137959 COFFEE BEANS 23.99
            0000390243 / 137959 5.00-
            Bottom of Basket
            580517 **KS TOWEL** 25.99 H
            1472271 HOYA RAMEN 9.99
            BOB Count 2
            1150701 NUTELLA 18.99
            4094722 WOOLITE DARK 23.99 H
            1739550 SKINNYPOP 7.99 H
            1739550 SKINNYPOP 7.99 H
            57554 BLUEBERRIES 12.99
            0000395892 / 57554 3.00-
            1562 TRILLIUMLEAF 5.99
            0000395542 / 1562 1.50-
            104848 KS LS BACON 23.99
            1975373 KS STRAWPRES 11.99
            1843112 KS FRZ MEDIU 19.99 H
            2417309 POWERWASH 16.49 H
            0000390205 / 2417309 3.50- H
            663 GRAY 5DZN 18.99
            1853751 OXICLEAN MAX 24.99 H
            0000390154 / 1853751 5.00- H
            106707 BRIOCHE BUN 6.99
            106707 BRIOCHE BUN 6.99
            31101 SIDE RIBS 24.30
            SUBTOTAL 344.87
            TAX 22.33
            TOTAL 367.20
            """.trimIndent()
        )

        assertEquals("Costco", receipt.store)
        assertEquals(34487L, receipt.subtotalCents)
        assertEquals(2233L, receipt.taxCents)
        assertEquals(36720L, receipt.totalCents)
        // All five coupons link by product number into their items:
        // 24 items, no separate Discount rows, gross and final both kept.
        assertEquals(24, receipt.items.size)
        assertEquals(0, receipt.items.count { it.productName == "Discount" })
        assertEquals(1800L, receipt.items.sumOf { it.discountCents })
        assertEquals(0L, receipt.reconciliationDiffCents)
        fun byNumber(number: String) = receipt.items.first { it.productNumber == number }
        val coffee = byNumber("137959")
        assertEquals(2399L, coffee.grossCents)
        assertEquals(500L, coffee.discountCents)
        assertEquals(1899L, coffee.finalCents)
        assertEquals(2399L, coffee.normalizedUnitPriceCents)
        assertEquals(1899L, coffee.normalizedFinalUnitPriceCents)
        assertEquals(999L, byNumber("57554").finalCents)
        assertEquals(449L, byNumber("1562").finalCents)
        assertEquals(1299L, byNumber("2417309").finalCents)
        assertEquals(1999L, byNumber("1853751").finalCents)
        // Short Costco numbers are captured too.
        assertEquals("663", receipt.items.first { it.rawName.startsWith("GRAY") }.productNumber)
        assertEquals("4788", receipt.items.first { it.rawName.startsWith("LAC") }.productNumber)
    }

    @Test
    fun unknownItemsAreFlaggedForReview() {
        val receipt = ReceiptParser.parse("Some Store\nMYSTERY THING 9.99\nTOTAL 9.99")
        assertNotNull(receipt.items.singleOrNull())
        assertTrue(receipt.items.single().lowConfidence)
        assertEquals(Categories.OTHER, receipt.items.single().category)
    }

    @Test
    fun productNumberAliasMatchesChainWideButNotAcrossChains() {
        val alias = ProductAlias(
            storeKey = storeChainKey("Costco"),
            rawKey = normalizeKey("KS CHKN BRST"),
            productName = "Chicken Breast",
            category = Categories.MEAT,
            productNumber = "1234567",
        )
        // Garbled name, different Costco location: number still matches.
        val garbled = LineItem(
            rawName = "KS CHKN BR5T", productName = "Ks Chkn Br5t",
            productNumber = "1234567", lineTotalCents = 2499,
        )
        val matched = ReceiptParser.applyAlias(garbled, "Costco Wholesale #999", listOf(alias))
        assertEquals("Chicken Breast", matched.productName)
        assertEquals(Categories.MEAT, matched.category)
        // Same number at Walmart is a different key: no match.
        val walmart = ReceiptParser.applyAlias(garbled, "Walmart", listOf(alias))
        assertEquals("Ks Chkn Br5t", walmart.productName)
    }

    @Test
    fun duplicateItemsEachTakeOneCouponAndUnlinkedStays() {
        val receipt = ReceiptParser.parse(
            """
            COSTCO
            4094722 WOOLITE DARK 23.99 H
            4094722 WOOLITE DARK 23.99 H
            0000390243 / 4094722 5.00-
            0000390244 / 4094722 5.00-
            0000390245 / 9999999 2.00-
            SUBTOTAL 35.98
            TAX 0.00
            TOTAL 35.98
            """.trimIndent()
        )
        val woolite = receipt.items.filter { it.productNumber == "4094722" }
        assertEquals(2, woolite.size)
        assertTrue(woolite.all { it.discountCents == 500L && it.finalCents == 1899L })
        val unlinked = receipt.items.filter { it.productName == "Discount" }
        assertEquals(1, unlinked.size)
        assertEquals(-200L, unlinked.single().lineTotalCents)
        assertEquals(0L, receipt.reconciliationDiffCents)
    }

    @Test
    fun oldItemsWithoutGrossOrDiscountTreatFinalAsRegular() {
        val old = LineItem(productName = "Milk", lineTotalCents = 648)
        assertEquals(648L, old.grossCents)
        assertEquals(648L, old.normalizedUnitPriceCents)
        assertEquals(648L, old.normalizedFinalUnitPriceCents)
    }
}
