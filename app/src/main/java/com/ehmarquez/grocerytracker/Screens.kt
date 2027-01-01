package com.ehmarquez.grocerytracker

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

private val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.CANADA)
private val shortDateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.CANADA)

enum class Period(val label: String) { Week("Week"), Month("Month"), Year("Year"), All("All") }

private fun periodRange(period: Period, today: LocalDate = LocalDate.now()): Pair<LocalDate, LocalDate> =
    when (period) {
        Period.Week -> {
            val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            monday to monday.plusDays(6)
        }
        Period.Month -> YearMonth.from(today).atDay(1) to YearMonth.from(today).atEndOfMonth()
        Period.Year -> LocalDate.of(today.year, 1, 1) to LocalDate.of(today.year, 12, 31)
        Period.All -> LocalDate.of(2000, 1, 1) to today
    }

private fun previousRange(period: Period, range: Pair<LocalDate, LocalDate>): Pair<LocalDate, LocalDate>? =
    when (period) {
        Period.Week -> range.first.minusWeeks(1) to range.second.minusWeeks(1)
        Period.Month -> {
            val prev = YearMonth.from(range.first).minusMonths(1)
            prev.atDay(1) to prev.atEndOfMonth()
        }
        Period.Year -> range.first.minusYears(1) to range.second.minusYears(1)
        Period.All -> null
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    data: GroceryRepository.Data,
    onOpenReceipt: (String) -> Unit,
    onAdd: () -> Unit,
    onOpenCategory: (String) -> Unit = {},
    onOpenStore: (String) -> Unit = {},
    onOpenProduct: (String) -> Unit = {},
) {
    var periodName by rememberSaveable { mutableStateOf(Period.Month.name) }
    var period: Period
        get() = Period.valueOf(periodName)
        set(value) { periodName = value.name }
    // Anchor date inside the viewed period; ‹ › step it, label tap jumps.
    var anchorEpochDay by rememberSaveable { mutableStateOf(LocalDate.now().toEpochDay()) }
    var anchor: LocalDate
        get() = LocalDate.ofEpochDay(anchorEpochDay)
        set(value) { anchorEpochDay = value.toEpochDay() }
    var showPeriodPicker by remember { mutableStateOf(false) }
    val range = periodRange(period, anchor)
    val isCurrentPeriod = periodRange(period) == range
    fun shiftPeriod(steps: Long) {
        anchor = when (period) {
            Period.Week -> anchor.plusWeeks(steps)
            Period.Month -> anchor.plusMonths(steps)
            Period.Year -> anchor.plusYears(steps)
            Period.All -> anchor
        }
    }
    val periodLabel = when (period) {
        Period.Week -> "Week of ${range.first.format(shortDateFormat)}, ${range.first.year}"
        Period.Month -> range.first.format(
            DateTimeFormatter.ofPattern("MMMM yyyy", Locale.CANADA)
        )
        Period.Year -> range.first.year.toString()
        Period.All -> "All recorded spending"
    }
    val receipts = data.receipts.filter { it.date in range.first..range.second }
    val totalSpend = receipts.sumOf { it.spendCents }
    val itemsSpend = receipts.sumOf { it.itemsTotalCents }
    val taxSpend = receipts.sumOf { it.taxCents ?: 0L }
    val prev = previousRange(period, range)
    val prevSpend = prev?.let { p ->
        data.receipts.filter { it.date in p.first..p.second }.sumOf { it.spendCents }
    }
    val changePct = if (prevSpend != null && prevSpend > 0) {
        (totalSpend - prevSpend).toDouble() / prevSpend * 100.0
    } else null

    // Category totals are net of linked discounts (final paid), matching
    // the items total; unlinked discounts reduce Other.
    val categoryTotals = receipts.flatMap { it.items }
        .groupBy { it.category }
        .mapValues { (_, items) -> items.sumOf { it.finalCents } }
        .entries.filter { it.value != 0L }.sortedByDescending { it.value }
    val storeTotals = receipts
        .groupBy { it.store.ifBlank { "Unknown store" } }
        .mapValues { (_, rs) -> rs.sumOf { it.spendCents } }
        .entries.sortedByDescending { it.value }
    val topProducts = receipts.flatMap { it.items }
        .filter { it.finalCents > 0 && it.productName != "Discount" }
        .groupBy { it.productName }
        .mapValues { (_, items) -> items.sumOf { it.finalCents } }
        .entries.sortedByDescending { it.value }
        .take(5)

    if (showPeriodPicker) {
        var pickerYear by remember { mutableStateOf(anchor.year) }
        AlertDialog(
            onDismissRequest = { showPeriodPicker = false },
            title = { Text("Jump to period") },
            text = {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        IconButton(onClick = { pickerYear-- }) { Text("‹") }
                        Text(
                            pickerYear.toString(),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { pickerYear++ },
                            enabled = pickerYear < LocalDate.now().year,
                        ) { Text("›") }
                    }
                    (1..12).chunked(3).forEach { months ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            months.forEach { month ->
                                val ym = YearMonth.of(pickerYear, month)
                                FilterChip(
                                    selected = ym == YearMonth.from(anchor),
                                    enabled = !ym.isAfter(YearMonth.now()),
                                    onClick = {
                                        anchor = ym.atDay(1)
                                        showPeriodPicker = false
                                    },
                                    label = {
                                        Text(ym.month.name.take(3).lowercase()
                                            .replaceFirstChar { it.uppercase() })
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                    TextButton(onClick = {
                        anchor = LocalDate.now(); showPeriodPicker = false
                    }) { Text("Back to current ${period.label.lowercase()}") }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPeriodPicker = false }) { Text("Close") }
            },
        )
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Period.entries.forEach { option ->
                    FilterChip(
                        selected = period == option,
                        onClick = { period = option },
                        label = { Text(option.label) },
                    )
                }
            }
            if (period != Period.All) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    IconButton(onClick = { shiftPeriod(-1) }) {
                        Text("‹", style = MaterialTheme.typography.headlineMedium)
                    }
                    Column(
                        modifier = Modifier.weight(1f)
                            .clickable { showPeriodPicker = true },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            periodLabel,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Text(
                            "${range.first.format(dateFormat)} – " +
                                "${range.second.format(dateFormat)} · tap to jump",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    IconButton(
                        onClick = { shiftPeriod(1) },
                        enabled = !isCurrentPeriod,
                    ) {
                        Text("›", style = MaterialTheme.typography.headlineMedium)
                    }
                }
            } else {
                Text(
                    periodLabel,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }

        if (data.receipts.isEmpty()) {
            item { EmptyState("No receipts yet", "Scan a Costco or Walmart receipt, or add an item manually, and your spending breakdown will appear here.", onAdd) }
        } else if (receipts.isEmpty()) {
            item {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "No receipts in this ${period.label.lowercase()}. Try a wider period.",
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryCard("Spent", formatMoney(totalSpend), Modifier.weight(1f))
                    SummaryCard("Trips", receipts.size.toString(), Modifier.weight(1f))
                    SummaryCard(
                        "Avg trip",
                        formatMoney(if (receipts.isEmpty()) 0 else totalSpend / receipts.size),
                        Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    buildString {
                        append("Items ${formatMoney(itemsSpend)} · tax ${formatMoney(taxSpend)}")
                        if (changePct != null) {
                            append(" · ${if (changePct >= 0) "+" else ""}${"%.0f".format(changePct)}% vs previous ${period.label.lowercase()}")
                        }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }

            item {
                SectionTitle("Spending over time")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        BarChart(bucketize(receipts, period, range))
                    }
                }
            }

            if (categoryTotals.isNotEmpty()) {
                item {
                    SectionTitle("By category")
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val max = categoryTotals.maxOf { it.value }.coerceAtLeast(1)
                            categoryTotals.forEach { (category, cents) ->
                                BreakdownRow(category, cents, itemsSpend.coerceAtLeast(1), max) { onOpenCategory(category) }
                            }
                        }
                    }
                }
            }

            if (storeTotals.isNotEmpty()) {
                item {
                    SectionTitle("By store")
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val max = storeTotals.maxOf { it.value }.coerceAtLeast(1)
                            storeTotals.forEach { (store, cents) ->
                                BreakdownRow(store, cents, totalSpend.coerceAtLeast(1), max) { onOpenStore(store) }
                            }
                        }
                    }
                }
            }

            val increases = priceIncreases(data)
            if (increases.isNotEmpty()) {
                item {
                    SectionTitle("Recent price increases")
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            increases.forEach { (product, pct, latest, unit) ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { onOpenProduct(product) }) {
                                    Icon(Icons.Filled.TrendingUp, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.size(8.dp))
                                    Text(product, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("+${"%.0f".format(pct)}% · ${formatMoney(latest)}/$unit")
                                }
                            }
                        }
                    }
                }
            }

            if (topProducts.isNotEmpty()) {
                item {
                    SectionTitle("Top products")
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            topProducts.forEach { (product, cents) ->
                                Row(modifier = Modifier.clickable { onOpenProduct(product) }) {
                                    Text(product, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(formatMoney(cents), fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }

            item { SectionTitle("Recent receipts") }
            items(receipts.sortedByDescending { it.date }.take(5), key = { it.id }) { receipt ->
                ReceiptRow(receipt) { onOpenReceipt(receipt.id) }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private data class Bucket(val label: String, val cents: Long)

private fun bucketize(
    receipts: List<Receipt>,
    period: Period,
    range: Pair<LocalDate, LocalDate>,
): List<Bucket> = when (period) {
    Period.Week -> (0..6).map { offset ->
        val day = range.first.plusDays(offset.toLong())
        Bucket(
            day.dayOfWeek.name.take(2).lowercase().replaceFirstChar { it.uppercase() },
            receipts.filter { it.date == day }.sumOf { it.spendCents },
        )
    }
    Period.Month -> {
        val weeks = mutableListOf<Bucket>()
        var start = range.first
        var index = 1
        while (!start.isAfter(range.second)) {
            val end = minOf(start.plusDays(6), range.second)
            weeks += Bucket(
                "W$index",
                receipts.filter { it.date in start..end }.sumOf { it.spendCents },
            )
            start = end.plusDays(1)
            index++
        }
        weeks
    }
    Period.Year, Period.All -> {
        val year = if (period == Period.Year) range.first.year else LocalDate.now().year
        (1..12).map { month ->
            Bucket(
                YearMonth.of(year, month).month.name.take(3).lowercase().replaceFirstChar { it.uppercase() },
                receipts.filter { it.date.year == year && it.date.monthValue == month }
                    .sumOf { it.spendCents },
            )
        }
    }
}

@Composable
private fun BarChart(buckets: List<Bucket>) {
    val max = buckets.maxOfOrNull { it.cents }?.coerceAtLeast(1) ?: 1
    val barColor = MaterialTheme.colorScheme.primary
    val emptyColor = MaterialTheme.colorScheme.surfaceVariant
    Column {
        Canvas(modifier = Modifier.fillMaxWidth().height(140.dp)) {
            if (buckets.isEmpty()) return@Canvas
            val slot = size.width / buckets.size
            val barWidth = slot * 0.62f
            buckets.forEachIndexed { index, bucket ->
                val fraction = bucket.cents.toFloat() / max.toFloat()
                val barHeight = (size.height * fraction).coerceAtLeast(3f)
                drawRoundRect(
                    color = if (bucket.cents > 0) barColor else emptyColor,
                    topLeft = Offset(index * slot + (slot - barWidth) / 2f, size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(6f, 6f),
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
            buckets.forEach { bucket ->
                Text(
                    bucket.label,
                    modifier = Modifier.weight(1f),
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                )
            }
        }
        val peak = buckets.maxByOrNull { it.cents }
        if (peak != null && peak.cents > 0) {
            Text(
                "Peak: ${peak.label} · ${formatMoney(peak.cents)}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 6.dp),
            )
        }
    }
}

@Composable
private fun BreakdownRow(label: String, cents: Long, total: Long, max: Long, onClick: () -> Unit = {}) {
    Column(modifier = Modifier.clickable { onClick() }) {
        Row {
            Text(label, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                "${formatMoney(cents)} · ${"%.0f".format(cents.toDouble() / total * 100)}%",
                fontWeight = FontWeight.SemiBold,
            )
        }
        Spacer(Modifier.height(4.dp))
        Box(
            modifier = Modifier.fillMaxWidth().height(8.dp)
                .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(4.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth((cents.toFloat() / max.toFloat()).coerceIn(0f, 1f))
                    .height(8.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(4.dp))
            )
        }
    }
}

@Composable
private fun SummaryCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(modifier = modifier) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelMedium)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 8.dp),
    )
}

@Composable
fun EmptyState(title: String, body: String, onAdd: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            Button(onClick = onAdd) { Text("Add a receipt") }
        }
    }
}

@Composable
fun ReceiptRow(receipt: Receipt, onClick: () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    receipt.store.ifBlank { "Unknown store" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "${receipt.date.format(dateFormat)} · ${receipt.items.size} items" +
                        if (receipt.source == Receipt.SOURCE_OCR) " · scanned" else " · manual",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(formatMoney(receipt.spendCents), fontWeight = FontWeight.Bold)
        }
    }
}

enum class ReceiptSort(val label: String) {
    Date("Date"), Total("Total"), Store("Store"), Items("Item count")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptsScreen(
    data: GroceryRepository.Data,
    onOpenReceipt: (String) -> Unit,
    onAdd: () -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var sortName by rememberSaveable { mutableStateOf(ReceiptSort.Date.name) }
    var sort: ReceiptSort
        get() = ReceiptSort.valueOf(sortName)
        set(value) { sortName = value.name }
    var storeFilter by rememberSaveable { mutableStateOf<String?>(null) }
    val stores = data.receipts.map { it.store.ifBlank { "Unknown store" } }.distinct().sorted()

    val filtered = data.receipts.filter { receipt ->
        (storeFilter == null || receipt.store.ifBlank { "Unknown store" } == storeFilter) &&
            (query.isBlank() ||
                receipt.store.contains(query, ignoreCase = true) ||
                receipt.items.any {
                    it.productName.contains(query, ignoreCase = true) ||
                        it.rawName.contains(query, ignoreCase = true) ||
                        it.productNumber.contains(query, ignoreCase = true) ||
                        it.category.contains(query, ignoreCase = true)
                })
    }
    val sorted = when (sort) {
        ReceiptSort.Date -> filtered.sortedByDescending { it.date }
        ReceiptSort.Total -> filtered.sortedByDescending { it.spendCents }
        ReceiptSort.Store -> filtered.sortedWith(compareBy({ it.store.lowercase() }, { -it.date.toEpochDay() }))
        ReceiptSort.Items -> filtered.sortedByDescending { it.items.size }
    }

    if (showManage) {
        val allProducts = data.receipts.flatMap { it.items }
            .map { it.productName }.filter { it.isNotBlank() && it != "Discount" }
            .distinct().sorted()
        var selected by remember { mutableStateOf(setOf<String>()) }
        var targetName by remember { mutableStateOf("") }
        var targetCategory by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showManage = false },
            title = { Text("Merge / rename products") },
            text = {
                Column {
                    Text(
                        "Select products to merge into one name. " +
                            "Purchases, corrections and rules are rewritten.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    LazyColumn(modifier = Modifier.height(220.dp)) {
                        items(allProducts) { name ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = name in selected,
                                    onCheckedChange = { checked ->
                                        selected = if (checked) selected + name else selected - name
                                        if (targetName.isBlank() && checked) targetName = name
                                    },
                                )
                                Text(name)
                            }
                        }
                    }
                    OutlinedTextField(
                        value = targetName, onValueChange = { targetName = it },
                        label = { Text("Merged product name") }, singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = targetCategory == null,
                            onClick = { targetCategory = null },
                            label = { Text("Keep categories") },
                        )
                        Categories.defaults.forEach { category ->
                            FilterChip(
                                selected = targetCategory == category,
                                onClick = { targetCategory = category },
                                label = { Text(category) },
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = selected.isNotEmpty() && targetName.isNotBlank(),
                    onClick = {
                        onManageProducts(selected, targetName.trim(), targetCategory)
                        showManage = false
                    },
                ) { Text("Merge ${selected.size} product(s)") }
            },
            dismissButton = {
                TextButton(onClick = { showManage = false }) { Text("Cancel") }
            },
        )
    }
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search store, product, or category") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = storeFilter == null, onClick = { storeFilter = null }, label = { Text("All stores") })
                stores.forEach { store ->
                    FilterChip(
                        selected = storeFilter == store,
                        onClick = { storeFilter = if (storeFilter == store) null else store },
                        label = { Text(store) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sort:", style = MaterialTheme.typography.labelMedium)
                ReceiptSort.entries.forEach { option ->
                    FilterChip(
                        selected = sort == option,
                        onClick = { sort = option },
                        label = { Text(option.label) },
                    )
                }
            }
        }
        if (data.receipts.isEmpty()) {
            item { EmptyState("No receipts yet", "Scan or import a receipt photo to start tracking item prices.", onAdd) }
        } else if (sorted.isEmpty()) {
            item { Text("No receipts match that search.", modifier = Modifier.padding(vertical = 16.dp)) }
        } else {
            items(sorted, key = { it.id }) { receipt ->
                ReceiptRow(receipt) { onOpenReceipt(receipt.id) }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
fun ReceiptDetailScreen(
    receipt: Receipt,
    onBack: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onOpenProduct: (String) -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    var showRaw by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    viewerIndex?.let { ReceiptPhotoViewer(receipt.imagePaths, it) { viewerIndex = null } }
    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        receipt.store.ifBlank { "Unknown store" },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(receipt.date.format(dateFormat), style = MaterialTheme.typography.bodyMedium)
                }
                IconButton(onClick = onEdit) { Icon(Icons.Filled.Edit, contentDescription = "Edit receipt") }
                IconButton(onClick = { confirmDelete = true }) {
                    Icon(Icons.Filled.Delete, contentDescription = "Delete receipt")
                }
            }
            if (confirmDelete) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Delete this receipt and its photos?", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = onDelete) { Text("Delete") }
                            OutlinedButton(onClick = { confirmDelete = false }) { Text("Cancel") }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SummaryCard("Total", formatMoney(receipt.spendCents), Modifier.weight(1f))
                SummaryCard("Items", formatMoney(receipt.itemsTotalCents), Modifier.weight(1f))
                SummaryCard("Tax", formatMoney(receipt.taxCents ?: 0), Modifier.weight(1f))
            }
            receipt.reconciliationDiffCents?.let { diff ->
                if (diff != 0L) {
                    Text(
                        "Items + tax differ from the printed total by ${formatMoney(diff)}.",
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        if (receipt.imagePaths.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    receipt.imagePaths.forEachIndexed { idx, path ->
                        ReceiptThumbnail(path, Modifier.size(180.dp)) { viewerIndex = idx }
                    }
                }
            }
        }
        item { SectionTitle("Items") }
        items(receipt.items, key = { it.id }) { item ->
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpenProduct(item.productName) }
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.productName, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            buildString {
                                append(item.category)
                                if (item.productNumber.isNotBlank()) {
                                    append(" · #${item.productNumber}")
                                }
                                if (item.rawName.isNotBlank() && item.rawName != item.productName) {
                                    append(" · “${item.rawName}”")
                                }
                                append(" · ${trimQty(item.quantity)} ${item.unit}")
                                item.normalizedUnitPriceCents?.let {
                                    append(" · regular ${formatMoney(it)}/${item.normalizedUnitLabel}")
                                }
                                if (item.discountCents != 0L) {
                                    append(
                                        " · ${formatMoney(item.grossCents)} − " +
                                            "${formatMoney(item.discountCents)} discount"
                                    )
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(formatMoney(item.finalCents), fontWeight = FontWeight.Bold)
                }
            }
        }
        if (receipt.rawOcrText.isNotBlank()) {
            item {
                TextButton(onClick = { showRaw = !showRaw }) {
                    Text(if (showRaw) "Hide raw OCR text" else "Show raw OCR text")
                }
                if (showRaw) Text(receipt.rawOcrText, style = MaterialTheme.typography.bodySmall)
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

data class ProductObservation(
    val receipt: Receipt,
    val item: LineItem,
)

fun observationsFor(data: GroceryRepository.Data, productName: String): List<ProductObservation> =
    data.receipts.flatMap { receipt ->
        receipt.items
            .filter { it.productName.equals(productName, ignoreCase = true) }
            .map { ProductObservation(receipt, it) }
    }.sortedBy { it.receipt.date }

private data class PriceIncrease(val product: String, val pct: Double, val latestCents: Long, val unit: String)

private fun priceIncreases(data: GroceryRepository.Data): List<PriceIncrease> {
    val products = data.receipts.flatMap { it.items }.map { it.productName }.distinct()
    return products.mapNotNull { product ->
        val observations = observationsFor(data, product)
            .filter { it.item.normalizedUnitPriceCents != null && it.item.grossCents > 0 }
        if (observations.size < 2) return@mapNotNull null
        val latest = observations.last()
        val previous = observations.dropLast(1)
            .lastOrNull { it.item.normalizedUnitLabel == latest.item.normalizedUnitLabel }
            ?: return@mapNotNull null
        val latestPrice = latest.item.normalizedUnitPriceCents!!
        val prevPrice = previous.item.normalizedUnitPriceCents!!
        if (prevPrice <= 0 || latestPrice <= prevPrice) return@mapNotNull null
        PriceIncrease(
            product = product,
            pct = (latestPrice - prevPrice).toDouble() / prevPrice * 100.0,
            latestCents = latestPrice,
            unit = latest.item.normalizedUnitLabel,
        )
    }.sortedByDescending { it.pct }.take(5)
}

enum class ItemSort(val label: String) {
    Spend("Total spend"), Name("Name"), Recent("Most recent"),
    LatestPrice("Latest unit price"), PriceChange("Price change"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ItemsScreen(
    data: GroceryRepository.Data,
    onOpenProduct: (String) -> Unit,
    onManageProducts: (Set<String>, String, String?) -> Unit = { _, _, _ -> },
    initialCategory: String? = null,
    initialStore: String? = null,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var sortName by rememberSaveable { mutableStateOf(ItemSort.Spend.name) }
    var sort: ItemSort
        get() = ItemSort.valueOf(sortName)
        set(value) { sortName = value.name }
    var categoryFilter by rememberSaveable { mutableStateOf(initialCategory) }
    var storeFilter by rememberSaveable { mutableStateOf(initialStore) }
    var showManage by remember { mutableStateOf(false) }

    val categories = data.receipts.flatMap { it.items }.map { it.category }.distinct().sorted()
    val stores = data.receipts.map { it.store.ifBlank { "Unknown store" } }.distinct().sorted()

    data class ProductSummary(
        val name: String,
        val category: String,
        val totalCents: Long,
        val purchases: Int,
        val lastDate: LocalDate,
        val latestUnitPrice: Long?,
        val unitLabel: String,
        val changePct: Double?,
    )

    val summaries = data.receipts.flatMap { receipt ->
        receipt.items.map { receipt to it }
    }.filter { (receipt, item) ->
        item.productName != "Discount" &&
            (categoryFilter == null || item.category == categoryFilter) &&
            (storeFilter == null || receipt.store.ifBlank { "Unknown store" } == storeFilter) &&
            (query.isBlank() ||
                item.productName.contains(query, ignoreCase = true) ||
                item.rawName.contains(query, ignoreCase = true) ||
                item.productNumber.contains(query, ignoreCase = true) ||
                item.category.contains(query, ignoreCase = true) ||
                receipt.store.contains(query, ignoreCase = true))
    }.groupBy { (_, item) -> item.productName }
        .map { (name, pairs) ->
            val sortedPairs = pairs.sortedBy { it.first.date }
            val latest = sortedPairs.last().second
            val latestPrice = latest.normalizedUnitPriceCents
            val previousPrice = sortedPairs.dropLast(1)
                .lastOrNull { it.second.normalizedUnitLabel == latest.normalizedUnitLabel }
                ?.second?.normalizedUnitPriceCents
            ProductSummary(
                name = name,
                category = latest.category,
                totalCents = pairs.sumOf { it.second.finalCents },
                purchases = pairs.size,
                lastDate = sortedPairs.last().first.date,
                latestUnitPrice = latestPrice,
                unitLabel = latest.normalizedUnitLabel,
                changePct = if (latestPrice != null && previousPrice != null && previousPrice > 0) {
                    (latestPrice - previousPrice).toDouble() / previousPrice * 100.0
                } else null,
            )
        }

    val sorted = when (sort) {
        ItemSort.Spend -> summaries.sortedByDescending { it.totalCents }
        ItemSort.Name -> summaries.sortedBy { it.name.lowercase() }
        ItemSort.Recent -> summaries.sortedByDescending { it.lastDate }
        ItemSort.LatestPrice -> summaries.sortedByDescending { it.latestUnitPrice ?: Long.MIN_VALUE }
        ItemSort.PriceChange -> summaries.sortedByDescending { it.changePct ?: Double.NEGATIVE_INFINITY }
    }

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                label = { Text("Search items — try “chicken”") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = { showManage = true }) {
                Text("Merge / rename products")
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = categoryFilter == null, onClick = { categoryFilter = null }, label = { Text("All categories") })
                categories.forEach { category ->
                    FilterChip(
                        selected = categoryFilter == category,
                        onClick = { categoryFilter = if (categoryFilter == category) null else category },
                        label = { Text(category) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterChip(selected = storeFilter == null, onClick = { storeFilter = null }, label = { Text("All stores") })
                stores.forEach { store ->
                    FilterChip(
                        selected = storeFilter == store,
                        onClick = { storeFilter = if (storeFilter == store) null else store },
                        label = { Text(store) },
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Sort:", style = MaterialTheme.typography.labelMedium)
                ItemSort.entries.forEach { option ->
                    FilterChip(selected = sort == option, onClick = { sort = option }, label = { Text(option.label) })
                }
            }
        }
        if (sorted.isEmpty()) {
            item {
                Text(
                    if (data.receipts.isEmpty()) "No items yet. Add a receipt first."
                    else "No items match that search and filters.",
                    modifier = Modifier.padding(vertical = 16.dp),
                )
            }
        } else {
            items(sorted, key = { it.name }) { summary ->
                Card(
                    modifier = Modifier.fillMaxWidth().clickable { onOpenProduct(summary.name) }
                ) {
                    Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(summary.name, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                buildString {
                                    append("${summary.category} · ${summary.purchases} purchase")
                                    if (summary.purchases != 1) append("s")
                                    append(" · last ${summary.lastDate.format(shortDateFormat)}")
                                    summary.latestUnitPrice?.let {
                                        append(" · ${formatMoney(it)}/${summary.unitLabel}")
                                    }
                                    summary.changePct?.let {
                                        append(" · ${if (it >= 0) "+" else ""}${"%.0f".format(it)}%")
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(formatMoney(summary.totalCents), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

/** Which price series product history shows. Regular is the default. */
enum class PriceBasis(val label: String) { Regular("Regular price"), Sale("Sale price") }

fun LineItem.unitPriceFor(basis: PriceBasis): Long? = when (basis) {
    PriceBasis.Regular -> normalizedUnitPriceCents
    PriceBasis.Sale -> normalizedFinalUnitPriceCents
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductDetailScreen(
    data: GroceryRepository.Data,
    productName: String,
    onBack: () -> Unit,
    onOpenReceipt: (String) -> Unit,
) {
    var basis by remember(productName) { mutableStateOf(PriceBasis.Regular) }
    val observations = observationsFor(data, productName)
    val priced = observations.filter {
        it.item.unitPriceFor(basis) != null && it.item.grossCents > 0
    }
    val latest = priced.lastOrNull()
    val sameUnit = if (latest == null) emptyList() else priced.filter {
        it.item.normalizedUnitLabel == latest.item.normalizedUnitLabel
    }
    val prices = sameUnit.mapNotNull { it.item.unitPriceFor(basis) }
    val best = sameUnit.minByOrNull { it.item.unitPriceFor(basis) ?: Long.MAX_VALUE }

    LazyColumn(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column {
                    Text(productName, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "${observations.size} purchase${if (observations.size == 1) "" else "s"} · " +
                            formatMoney(observations.sumOf { it.item.finalCents }) + " paid" +
                            if (observations.any { it.item.discountCents != 0L }) {
                                " (${formatMoney(observations.sumOf { it.item.grossCents })} regular)"
                            } else "",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PriceBasis.entries.forEach { option ->
                    FilterChip(
                        selected = basis == option,
                        onClick = { basis = option },
                        label = { Text(option.label) },
                    )
                }
            }
            if (latest != null && prices.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SummaryCard(
                        "Latest",
                        "${formatMoney(latest.item.unitPriceFor(basis)!!)}/${latest.item.normalizedUnitLabel}",
                        Modifier.weight(1f),
                    )
                    SummaryCard(
                        "Lowest",
                        "${formatMoney(prices.min())}/${latest.item.normalizedUnitLabel}",
                        Modifier.weight(1f),
                    )
                    SummaryCard(
                        "Average",
                        "${formatMoney(prices.sum() / prices.size)}/${latest.item.normalizedUnitLabel}",
                        Modifier.weight(1f),
                    )
                }
                best?.let {
                    Text(
                        "Best ${basis.label.lowercase()} so far: ${it.receipt.store} on ${it.receipt.date.format(dateFormat)}.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }
        if (sameUnit.size >= 2) {
            item {
                SectionTitle("${basis.label} history")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        PriceLineChart(sameUnit, basis)
                    }
                }
            }
        }
        if (sameUnit.isNotEmpty()) {
            item {
                SectionTitle("By store (${basis.label.lowercase()})")
                Card(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        val byStore = sameUnit.groupBy {
                            it.receipt.store.ifBlank { "Unknown store" }
                        }.map { (store, obs) ->
                            val sortedObs = obs.sortedBy { it.receipt.date }
                            val storePrices = obs.mapNotNull { it.item.unitPriceFor(basis) }
                            Triple(store, sortedObs.last(), storePrices)
                        }.sortedBy { it.second.item.unitPriceFor(basis) ?: Long.MAX_VALUE }
                        byStore.forEachIndexed { idx, (store, lastObs, storePrices) ->
                            Row {
                                Text(
                                    store + if (idx == 0) " ★" else "",
                                    modifier = Modifier.weight(1f),
                                    fontWeight = if (idx == 0) FontWeight.Bold else FontWeight.Normal,
                                )
                                Text(
                                    "last ${formatMoney(lastObs.item.unitPriceFor(basis) ?: 0)}/" +
                                        "${lastObs.item.normalizedUnitLabel} " +
                                        "(${lastObs.receipt.date.format(shortDateFormat)}) · " +
                                        "low ${formatMoney(storePrices.min())} · " +
                                        "avg ${formatMoney(storePrices.sum() / storePrices.size)} · " +
                                        "${storePrices.size}×",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                }
            }
        }
        item { SectionTitle("Purchases") }
        items(observations.sortedByDescending { it.receipt.date }, key = { it.item.id }) { observation ->
            val item = observation.item
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onOpenReceipt(observation.receipt.id) }
            ) {
                Row(modifier = Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "${observation.receipt.store.ifBlank { "Unknown store" }} · ${observation.receipt.date.format(dateFormat)}",
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            buildString {
                                append("${trimQty(item.quantity)} ${item.unit}")
                                item.unitPriceFor(basis)?.let {
                                    append(" · ${formatMoney(it)}/${item.normalizedUnitLabel}")
                                }
                                if (item.discountCents != 0L) {
                                    append(
                                        " · ${formatMoney(item.grossCents)} − " +
                                            "${formatMoney(item.discountCents)} = " +
                                            formatMoney(item.finalCents)
                                    )
                                }
                                if (item.productNumber.isNotBlank()) {
                                    append(" · #${item.productNumber}")
                                }
                                if (item.rawName.isNotBlank() && item.rawName != item.productName) {
                                    append(" · “${item.rawName}”")
                                }
                            },
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Text(formatMoney(item.finalCents), fontWeight = FontWeight.Bold)
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

@Composable
private fun PriceLineChart(observations: List<ProductObservation>, basis: PriceBasis) {
    val prices = observations.map { (it.item.unitPriceFor(basis) ?: 0L).toFloat() }
    val min = prices.min()
    val max = prices.max()
    val range = (max - min).coerceAtLeast(1f)
    val lineColor = MaterialTheme.colorScheme.primary
    Column {
        Canvas(modifier = Modifier.fillMaxWidth().height(140.dp)) {
            val padX = 12f
            val padY = 14f
            val width = size.width - padX * 2
            val height = size.height - padY * 2
            val points = prices.mapIndexed { index, price ->
                Offset(
                    x = padX + if (prices.size == 1) width / 2 else width * index / (prices.size - 1),
                    y = padY + height * (1f - (price - min) / range),
                )
            }
            val path = Path().apply {
                points.forEachIndexed { index, point ->
                    if (index == 0) moveTo(point.x, point.y) else lineTo(point.x, point.y)
                }
            }
            drawPath(path, color = lineColor, style = Stroke(width = 4f))
            points.forEach { point -> drawCircle(color = lineColor, radius = 6f, center = point) }
        }
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                observations.first().receipt.date.format(shortDateFormat),
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.labelSmall,
            )
            Text(
                observations.last().receipt.date.format(shortDateFormat),
                style = MaterialTheme.typography.labelSmall,
            )
        }
    }
}

fun trimQty(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else "%.3f".format(value).trimEnd('0').trimEnd('.')
