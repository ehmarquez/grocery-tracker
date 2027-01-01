package com.ehmarquez.grocerytracker

import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.ShoppingBasket
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import androidx.core.content.FileProvider
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = GroceryRepository(this)
        setContent {
            GroceryTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    GroceryApp(repository)
                }
            }
        }
    }
}

@Composable
private fun GroceryTheme(content: @Composable () -> Unit) {
    val green = Color(0xFF2E7D32)
    val scheme = if (isSystemInDarkTheme()) {
        darkColorScheme(primary = Color(0xFF81C784), secondary = Color(0xFFA5D6A7))
    } else {
        lightColorScheme(primary = green, secondary = Color(0xFF558B2F))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

enum class Tab(val label: String) {
    Dashboard("Dashboard"), Receipts("Receipts"), Items("Items"), Add("Add")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroceryApp(repository: GroceryRepository) {
    val context = LocalContext.current
    var data by remember { mutableStateOf(repository.load()) }
    var tab by remember { mutableStateOf(Tab.Dashboard) }
    var draft by remember { mutableStateOf<Receipt?>(null) }
    var draftIsNew by remember { mutableStateOf(true) }
    var selectedReceiptId by remember { mutableStateOf<String?>(null) }
    var selectedProduct by remember { mutableStateOf<String?>(null) }
    var busyMessage by remember { mutableStateOf<String?>(null) }
    var banner by remember { mutableStateOf<String?>(null) }
    var pendingCameraFile by remember { mutableStateOf<File?>(null) }
    var pendingExport by remember { mutableStateOf<String?>(null) }
    var pendingExportBytes by remember { mutableStateOf<ByteArray?>(null) }
    val prefs = remember { context.getSharedPreferences("grocery-tracker", 0) }
    var lastBackupMillis by remember {
        mutableStateOf(prefs.getLong("lastBackupMillis", 0L))
    }
    var pendingImport by remember { mutableStateOf<GroceryRepository.Data?>(null) }
    var savedDraft by remember { mutableStateOf(repository.loadDraft()) }
    LaunchedEffect(Unit) {
        if (repository.lastLoadWasCorrupt) {
            banner = "Your saved data could not be read and was preserved as a " +
                "corrupt-copy file. Import a backup to restore."
        }
    }
    var itemsPreset by remember { mutableStateOf<Pair<String?, String?>?>(null) }

    // Android back gesture/button navigates within the app instead of
    // exiting: close the draft first, then detail screens, then back to
    // Dashboard. On Dashboard with nothing open, back exits as usual.
    BackHandler(
        enabled = draft != null || selectedReceiptId != null ||
            selectedProduct != null || tab != Tab.Dashboard
    ) {
        when {
            draft != null -> { draft = null; banner = null }
            selectedReceiptId != null -> selectedReceiptId = null
            selectedProduct != null -> selectedProduct = null
            else -> tab = Tab.Dashboard
        }
    }

    fun persist(newData: GroceryRepository.Data) {
        data = newData
        repository.save(newData)
    }

    fun startOcr(files: List<File>) {
        if (files.isEmpty()) return
        busyMessage = "Reading receipt…"
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val texts = mutableListOf<String>()

        fun finish(error: String?) {
            recognizer.close()
            busyMessage = null
            val combined = texts.joinToString("\n")
            draftIsNew = true
            draft = if (combined.isBlank()) {
                banner = error ?: "No text could be read. Enter the items manually; the photo is attached."
                Receipt(
                    imagePaths = files.map { it.absolutePath },
                    rawOcrText = combined,
                    source = Receipt.SOURCE_OCR,
                    items = listOf(LineItem()),
                )
            } else {
                val parsed = ReceiptParser.parse(
                    combined, files.map { it.absolutePath }, data.aliases, data.productRules,
                )
                banner = if (parsed.items.isEmpty()) {
                    "Receipt text was read, but no priced items were detected. Add them below."
                } else {
                    "Review the scanned items before saving. Highlighted rows need a check."
                }
                if (parsed.items.isEmpty()) parsed.copy(items = listOf(LineItem())) else parsed
            }
        }

        fun process(index: Int) {
            if (index >= files.size) {
                finish(null)
                return
            }
            val image = runCatching {
                InputImage.fromFilePath(context, Uri.fromFile(files[index]))
            }.getOrElse {
                finish("That image could not be opened for OCR.")
                return
            }
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    // Plain OCR text loses column alignment (item names and
                    // prices arrive as separate blocks), so rebuild rows
                    // from fragment positions; fall back to plain text if
                    // ML Kit gave no bounding boxes.
                    val fragments = result.textBlocks.flatMap { block ->
                        block.lines.mapNotNull { line ->
                            line.boundingBox?.let { box ->
                                OcrFragment(line.text, box.left, box.top, box.right, box.bottom)
                            }
                        }
                    }
                    texts += OcrLayout.reconstruct(fragments).ifBlank { result.text }
                    process(index + 1)
                }
                .addOnFailureListener { e ->
                    finish("OCR failed: ${e.message ?: "unknown error"}")
                }
        }
        process(0)
    }

    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        val file = pendingCameraFile
        pendingCameraFile = null
        if (success && file != null && file.exists() && file.length() > 0) {
            startOcr(listOf(file))
        } else {
            file?.delete()
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        busyMessage = "Importing receipt images…"
        val files = uris.mapNotNull { uri ->
            runCatching {
                val out = File(repository.receiptsDir, "receipt_${System.currentTimeMillis()}_${(0..99999).random()}.jpg")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    out.outputStream().use { output -> input.copyTo(output) }
                } ?: return@runCatching null
                out
            }.getOrNull()
        }
        busyMessage = null
        if (files.isEmpty()) banner = "Those images could not be imported." else startOcr(files)
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("*/*")
    ) { uri ->
        val content = pendingExport
        val bytes = pendingExportBytes
        pendingExport = null; pendingExportBytes = null
        if (uri != null && (content != null || bytes != null)) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use {
                    it.write(bytes ?: content!!.toByteArray())
                }
                banner = "Export saved."
            }.onFailure { banner = "Export failed: ${it.message}" }
        }
    }

    val jsonImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            val bytes = context.contentResolver.openInputStream(uri)?.use {
                it.readBytes()
            } ?: throw IllegalArgumentException("That file could not be read.")
            pendingImport = if (bytes.size > 2 && bytes[0] == 'P'.code.toByte() &&
                bytes[1] == 'K'.code.toByte()
            ) {
                repository.parseImportZip(bytes)
            } else {
                repository.parseImport(bytes.toString(Charsets.UTF_8))
            }
        }.onFailure { e ->
            banner = "Import failed: ${e.message ?: "that file could not be read."}"
        }
    }

    fun saveReceipt(receipt: Receipt, overrides: List<ProductOverride> = emptyList()) {
        var receipts = if (data.receipts.any { it.id == receipt.id }) {
            data.receipts.map { if (it.id == receipt.id) receipt else it }
        } else {
            data.receipts + receipt
        }
        // Learn corrections: raw receipt name -> chosen product/category.
        var aliases = data.aliases
        for (item in receipt.items) {
            if (item.rawName.isBlank() || item.productName.isBlank()) continue
            val alias = ProductAlias(
                storeKey = storeChainKey(receipt.store),
                rawKey = normalizeKey(item.rawName),
                productName = item.productName,
                category = item.category,
                productNumber = item.productNumber,
            )
            aliases = aliases.filterNot {
                it.storeKey == alias.storeKey && (it.rawKey == alias.rawKey ||
                    (alias.productNumber.isNotBlank() &&
                        normalizeProductNumber(it.productNumber) ==
                        normalizeProductNumber(alias.productNumber)))
            } + alias
        }
        // Scoped overrides chosen in the review screen.
        var rules = data.productRules
        var updatedExisting = 0
        for (override in overrides) {
            if (override.applyToExisting) {
                val result = applyOverrideToExisting(receipts, override, receipt.id)
                receipts = result.receipts
                updatedExisting += result.updatedItems
                // Keep remembered corrections pointing at the new name/category.
                val matchKeys = setOf(
                    normalizeKey(override.originalProductName),
                    normalizeKey(override.productName),
                )
                aliases = aliases.map { alias ->
                    if (normalizeKey(alias.productName) in matchKeys) {
                        alias.copy(productName = override.productName, category = override.category)
                    } else alias
                }
            }
            if (override.applyToFuture) {
                // Match future items read in under either the old or the new
                // product name, from any store or receipt wording.
                val matchKeys = setOf(
                    normalizeKey(override.originalProductName),
                    normalizeKey(override.productName),
                ).filter { it.isNotBlank() }
                rules = rules.filterNot { it.matchProductKey in matchKeys } +
                    matchKeys.map { key ->
                        ProductRule(key, override.productName, override.category)
                    }
            }
        }
        val custom = (data.customCategories + receipt.items.map { it.category })
            .filter { it.isNotBlank() && it !in Categories.defaults }
            .distinct()
        persist(
            data.copy(
                receipts = receipts,
                aliases = aliases,
                customCategories = custom,
                productRules = rules,
            )
        )
        draft = null
        repository.clearDraft(); savedDraft = null
        selectedReceiptId = receipt.id
        tab = Tab.Receipts
        banner = if (updatedExisting > 0) {
            "Receipt saved. Override also applied to $updatedExisting existing item(s)."
        } else {
            "Receipt saved."
        }
    }

    val currentDraft = draft
    if (currentDraft != null) {
        key(currentDraft.id, currentDraft.createdAtMillis, draftIsNew) {
            ReceiptReviewScreen(
                draft = currentDraft,
                isNew = draftIsNew,
                categories = (Categories.defaults + data.customCategories).distinct(),
                knownStores = data.receipts.map { it.store }.filter { it.isNotBlank() }.distinct().sorted(),
                knownProducts = data.receipts.flatMap { it.items }.map { it.productName }
                    .filter { it.isNotBlank() }.distinct().sorted(),
                banner = banner,
                onCancel = { draft = null; banner = null; repository.clearDraft(); savedDraft = null },
                onAutosave = { receipt -> repository.saveDraft(receipt, draftIsNew) },
                existingReceipts = data.receipts,
                onSave = { receipt, overrides -> saveReceipt(receipt, overrides) },
            )
        }
        return
    }

    pendingImport?.let { imported ->
        val receiptMerge = mergeReceipts(data.receipts, imported.receipts)
        val aliasMerge = mergeAliases(data.aliases, imported.aliases)
        val categoryMerge = mergeCategories(data.customCategories, imported.customCategories)
        val ruleMerge = mergeProductRules(data.productRules, imported.productRules)
        AlertDialog(
            onDismissRequest = { pendingImport = null },
            title = { Text("Import backup?") },
            text = {
                Text(
                    "This backup has ${imported.receipts.size} receipt(s). " +
                        "${receiptMerge.added} are new and will be added; " +
                        "${receiptMerge.skipped} are already on this device and will be kept as they are. " +
                        "${aliasMerge.added} remembered name correction(s), " +
                        "${ruleMerge.added} product rule(s), and " +
                        "${categoryMerge.added} custom category(ies) will be added. " +
                        "Receipt photos are not part of the backup, so imported receipts will not have photos."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    persist(
                        GroceryRepository.Data(
                            receipts = receiptMerge.receipts,
                            aliases = aliasMerge.aliases,
                            customCategories = categoryMerge.categories,
                            productRules = ruleMerge.rules,
                        )
                    )
                    pendingImport = null
                    banner = "Import complete: ${receiptMerge.added} receipt(s) added, " +
                        "${receiptMerge.skipped} already here."
                }) { Text("Merge") }
            },
            dismissButton = {
                TextButton(onClick = { pendingImport = null }) { Text("Cancel") }
            },
        )
    }

    Scaffold(
        bottomBar = {
            NavigationBar {
                Tab.entries.forEach { item ->
                    NavigationBarItem(
                        selected = tab == item,
                        onClick = {
                            tab = item
                            if (item != Tab.Receipts) selectedReceiptId = null
                            if (item != Tab.Items) selectedProduct = null
                        },
                        icon = {
                            Icon(
                                when (item) {
                                    Tab.Dashboard -> Icons.Filled.Dashboard
                                    Tab.Receipts -> Icons.Filled.ReceiptLong
                                    Tab.Items -> Icons.Filled.ShoppingBasket
                                    Tab.Add -> Icons.Filled.CameraAlt
                                },
                                contentDescription = item.label,
                            )
                        },
                        label = { Text(item.label) },
                    )
                }
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Grocery Tracker", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("Receipt prices, by item and store", style = MaterialTheme.typography.bodySmall)
                }
                IconButton(onClick = {
                    pendingExport = repository.exportCsv(data)
                    exportLauncher.launch("grocery-tracker.csv")
                }) {
                    Icon(Icons.Filled.FileDownload, contentDescription = "Export CSV")
                }
            }

            if (savedDraft != null && draft == null) {
                val (savedReceipt, savedIsNew) = savedDraft!!
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Resume unfinished receipt?", fontWeight = FontWeight.Bold)
                        Text(
                            "${savedReceipt.store.ifBlank { "Unknown store" }} · " +
                                "${savedReceipt.items.size} item(s) · ${savedReceipt.date}",
                            style = MaterialTheme.typography.bodySmall,
                        )
                        Row {
                            TextButton(onClick = {
                                draftIsNew = savedIsNew; draft = savedReceipt; savedDraft = null
                            }) { Text("Resume") }
                            TextButton(onClick = {
                                repository.clearDraft(); savedDraft = null
                            }) { Text("Discard") }
                        }
                    }
                }
            }
            banner?.let { message ->
                Card(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(message, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        TextButton(onClick = { banner = null }) { Text("Dismiss") }
                    }
                }
            }

            if (busyMessage != null) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator()
                    Spacer(Modifier.size(12.dp))
                    Text(busyMessage!!)
                }
            } else {
                when (tab) {
                    Tab.Dashboard -> DashboardScreen(
                        data = data,
                        onOpenReceipt = { selectedReceiptId = it; tab = Tab.Receipts },
                        onAdd = { tab = Tab.Add },
                        onOpenCategory = { itemsPreset = it to null; tab = Tab.Items },
                        onOpenStore = { itemsPreset = null to it; tab = Tab.Items },
                        onOpenProduct = { selectedProduct = it; tab = Tab.Items },
                    )
                    Tab.Receipts -> {
                        val selected = data.receipts.firstOrNull { it.id == selectedReceiptId }
                        if (selected != null) {
                            ReceiptDetailScreen(
                                receipt = selected,
                                onBack = { selectedReceiptId = null },
                                onEdit = { draftIsNew = false; draft = selected; banner = null },
                                onDelete = {
                                    persist(data.copy(
                                        receipts = data.receipts.filterNot { it.id == selected.id },
                                        trashedReceipts = data.trashedReceipts + selected,
                                    ))
                                    selectedReceiptId = null
                                    banner = "Receipt moved to trash (Add tab to restore)."
                                },
                                onOpenProduct = { selectedProduct = it; tab = Tab.Items },
                            )
                        } else {
                            ReceiptsScreen(
                                data = data,
                                onOpenReceipt = { selectedReceiptId = it },
                                onAdd = { tab = Tab.Add },
                            )
                        }
                    }
                    Tab.Items -> {
                        val product = selectedProduct
                        if (product != null) {
                            ProductDetailScreen(
                                data = data,
                                productName = product,
                                onBack = { selectedProduct = null },
                                onOpenReceipt = { selectedReceiptId = it; tab = Tab.Receipts },
                            )
                        } else {
                            key(itemsPreset) {
                            ItemsScreen(
                                data = data,
                                initialCategory = itemsPreset?.first,
                                initialStore = itemsPreset?.second,
                                onOpenProduct = { selectedProduct = it },
                                onManageProducts = { sources, target, category ->
                                    persist(data.copy(
                                        receipts = data.receipts.map { receipt ->
                                            receipt.copy(items = receipt.items.map { item ->
                                                if (item.productName in sources) {
                                                    item.copy(
                                                        productName = target,
                                                        category = category ?: item.category,
                                                    )
                                                } else item
                                            })
                                        },
                                        aliases = data.aliases.map { alias ->
                                            if (alias.productName in sources) {
                                                alias.copy(
                                                    productName = target,
                                                    category = category ?: alias.category,
                                                )
                                            } else alias
                                        },
                                        productRules = data.productRules.map { rule ->
                                            if (rule.productName in sources) {
                                                rule.copy(
                                                    productName = target,
                                                    category = category ?: rule.category,
                                                )
                                            } else rule
                                        },
                                    ))
                                    banner = "Products merged into $target."
                                },
                            )
                            }
                        }
                    }
                    Tab.Add -> AddScreen(
                        trashedReceipts = data.trashedReceipts,
                        onRestoreReceipt = { receipt ->
                            persist(data.copy(
                                receipts = data.receipts + receipt,
                                trashedReceipts = data.trashedReceipts.filterNot { it.id == receipt.id },
                            ))
                            banner = "Receipt restored."
                        },
                        onDeleteForever = { receipt ->
                            receipt.imagePaths.forEach { runCatching { File(it).delete() } }
                            persist(data.copy(
                                trashedReceipts = data.trashedReceipts.filterNot { it.id == receipt.id }
                            ))
                        },
                        onScan = {
                            val file = File(repository.receiptsDir, "receipt_${System.currentTimeMillis()}.jpg")
                            pendingCameraFile = file
                            val uri = FileProvider.getUriForFile(
                                context, "${context.packageName}.fileprovider", file
                            )
                            cameraLauncher.launch(uri)
                        },
                        onImport = { importLauncher.launch(arrayOf("image/*")) },
                        onManualReceipt = {
                            draftIsNew = true
                            banner = null
                            draft = Receipt(items = listOf(LineItem(), LineItem(), LineItem()))
                        },
                        onQuickItem = {
                            draftIsNew = true
                            banner = null
                            draft = Receipt(items = listOf(LineItem()))
                        },
                        lastBackupMillis = lastBackupMillis,
                        onExportZip = {
                            pendingExportBytes = repository.exportZip(data)
                            lastBackupMillis = System.currentTimeMillis()
                            prefs.edit().putLong("lastBackupMillis", lastBackupMillis).apply()
                            exportLauncher.launch("grocery-tracker-backup.zip")
                        },
                        onExportJson = {
                            pendingExport = repository.exportJson(data)
                            exportLauncher.launch("grocery-tracker-backup.json")
                        },
                        onImportJson = { jsonImportLauncher.launch(arrayOf("*/*")) },
                    )
                }
            }
        }
    }
}

@Composable
fun AddScreen(
    trashedReceipts: List<Receipt> = emptyList(),
    onRestoreReceipt: (Receipt) -> Unit = {},
    onDeleteForever: (Receipt) -> Unit = {},
    onScan: () -> Unit,
    onImport: () -> Unit,
    onManualReceipt: () -> Unit,
    onQuickItem: () -> Unit,
    lastBackupMillis: Long = 0L,
    onExportZip: () -> Unit = {},
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
) {
    LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item {
            Text("Add a receipt", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "OCR runs on this phone. You review and correct every scanned item before it is saved, " +
                    "and corrections are remembered for the next receipt from that store.",
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        item { AddOption("Scan receipt photo", "Use the camera for one receipt page.", Icons.Filled.CameraAlt, onScan) }
        item { AddOption("Import receipt images", "Pick one or more photos — useful for long Costco receipts.", Icons.Filled.PhotoLibrary, onImport) }
        item { AddOption("Manual receipt", "Type the store, date, and each item yourself.", Icons.Filled.EditNote, onManualReceipt) }
        item { AddOption("Quick single item", "Record one purchase, such as chicken at Walmart.", Icons.Filled.Add, onQuickItem) }
        item {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onExportJson, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.FileDownload, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Export JSON backup")
            }
            Spacer(Modifier.height(8.dp))
            Button(onClick = onExportZip, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.FileDownload, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Back up now (data + photos)")
            }
            Text(
                when {
                    lastBackupMillis == 0L -> "No backup yet — photos are only on this phone."
                    System.currentTimeMillis() - lastBackupMillis > 30L * 24 * 3600 * 1000 ->
                        "Last backup: ${(System.currentTimeMillis() - lastBackupMillis) / (24L * 3600 * 1000)} days ago — time for a new one."
                    else -> "Last backup: ${java.time.Instant.ofEpochMilli(lastBackupMillis).atZone(java.time.ZoneId.systemDefault()).toLocalDate()}"
                },
                style = MaterialTheme.typography.bodySmall,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onImportJson, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.FileUpload, contentDescription = null)
                Spacer(Modifier.size(8.dp))
                Text("Import backup (JSON or zip, merge)")
            }
            Text(
                "Data is stored only on this phone. Export CSV from the top bar, or move data " +
                    "between devices with a JSON backup: export here, import on the other device. " +
                    "Import merges by receipt, so importing the same backup twice adds nothing. " +
                    "Receipt photos stay on the device that scanned them.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (trashedReceipts.isNotEmpty()) {
            item {
                Text("Trash", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                trashedReceipts.forEach { receipt ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${receipt.store} · ${receipt.date} · ${receipt.items.size} items",
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = { onRestoreReceipt(receipt) }) { Text("Restore") }
                        TextButton(onClick = { onDeleteForever(receipt) }) { Text("Delete forever") }
                    }
                }
            }
        }
    }
}

@Composable
private fun AddOption(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(32.dp))
            Spacer(Modifier.size(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

private class ItemDraft(
    val id: String,
    rawName: String,
    productName: String,
    category: String,
    quantity: String,
    unit: String,
    grossTotal: String,
    lowConfidence: Boolean,
    unitPrice: String = "",
    productNumber: String = "",
    discount: String = "",
    finalTotal: String = grossTotal,
    originalProductName: String = productName,
) {
    val originalProductName: String = originalProductName
    var lowConfidence by mutableStateOf(lowConfidence)
    var rawName by mutableStateOf(rawName)
    var productName by mutableStateOf(productName)
    var productNumber by mutableStateOf(productNumber)
    var category by mutableStateOf(category)
    var applyToExisting by mutableStateOf(false)
    var applyToFuture by mutableStateOf(false)
    var quantity by mutableStateOf(quantity)
    var unit by mutableStateOf(unit)
    /** Regular (printed) line total before any discount. */
    var grossTotal by mutableStateOf(grossTotal)
    /** Linked discount amount; final = gross - discount. */
    var discount by mutableStateOf(discount)
    /** Final amount paid for the line. */
    var finalTotal by mutableStateOf(finalTotal)
    /** Gross price per one [unit] (e.g. $/lb or $/kg), synced with gross total. */
    var unitPrice by mutableStateOf(unitPrice)
    var packSize by mutableStateOf("")
    var packUnit by mutableStateOf("")

    /** Exact copy for merge-undo snapshots. */
    fun copyDraft(): ItemDraft = ItemDraft(
        id = id,
        rawName = rawName,
        productName = productName,
        category = category,
        quantity = quantity,
        unit = unit,
        grossTotal = grossTotal,
        lowConfidence = lowConfidence,
        unitPrice = unitPrice,
        productNumber = productNumber,
        discount = discount,
        finalTotal = finalTotal,
        originalProductName = originalProductName,
    ).also {
        it.packSize = packSize; it.packUnit = packUnit
        it.applyToExisting = applyToExisting
        it.applyToFuture = applyToFuture
    }

    /** Field fingerprint, to detect edits after a merge. */
    fun signature(): String = listOf(
        rawName, productName, productNumber, category, quantity, unit,
        unitPrice, grossTotal, discount, finalTotal,
        applyToExisting.toString(), applyToFuture.toString(),
    ).joinToString("|")

    /** Recompute final from gross and discount after either changes. */
    fun syncFinal() {
        val gross = parseMoneyToCents(grossTotal) ?: return
        val disc = parseMoneyToCents(discount) ?: 0L
        finalTotal = centsToInput(gross - disc)
    }
}

private fun trimNumberInput(value: Double): String =
    if (value == value.toLong().toDouble()) value.toLong().toString()
    else "%.3f".format(value).trimEnd('0').trimEnd('.')

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptReviewScreen(
    draft: Receipt,
    isNew: Boolean,
    categories: List<String>,
    knownStores: List<String>,
    knownProducts: List<String>,
    banner: String?,
    onCancel: () -> Unit,
    onAutosave: (Receipt) -> Unit = {},
    existingReceipts: List<Receipt> = emptyList(),
    onSave: (Receipt, List<ProductOverride>) -> Unit,
) {
    var store by remember { mutableStateOf(draft.store) }
    var dateText by remember { mutableStateOf(draft.date.toString()) }
    var subtotalText by remember { mutableStateOf(centsToInput(draft.subtotalCents)) }
    var taxText by remember { mutableStateOf(centsToInput(draft.taxCents)) }
    var totalText by remember { mutableStateOf(centsToInput(draft.totalCents)) }
    var showRaw by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showDiscardConfirm by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val items = remember {
        mutableStateListOf<ItemDraft>().apply {
            draft.items.forEach { item ->
                add(
                    ItemDraft(
                        id = item.id,
                        rawName = item.rawName,
                        productName = item.productName,
                        category = item.category,
                        quantity = if (item.quantity == item.quantity.toLong().toDouble()) {
                            item.quantity.toLong().toString()
                        } else item.quantity.toString(),
                        unit = item.unit,
                        grossTotal = centsToInput(item.grossCents),
                        lowConfidence = item.lowConfidence,
                        unitPrice = centsToInput(
                            item.unitPriceCents
                                ?: if (item.quantity > 0) {
                                    Math.round(item.grossCents / item.quantity)
                                } else null
                        ),
                        productNumber = item.productNumber,
                        discount = if (item.discountCents != 0L) {
                            centsToInput(item.discountCents)
                        } else "",
                        finalTotal = centsToInput(item.finalCents),
                    ).also {
                        it.packSize = item.packSize?.let { size ->
                            if (size == size.toLong().toDouble()) size.toLong().toString()
                            else size.toString()
                        } ?: ""
                        it.packUnit = item.packUnit
                    }
                )
            }
            if (isEmpty()) add(ItemDraft(java.util.UUID.randomUUID().toString(), "", "", Categories.OTHER, "1", "each", "", false))
        }
    }
    val itemsTotal = items.sumOf { parseMoneyToCents(it.finalTotal) ?: 0L }
    val tax = parseMoneyToCents(taxText) ?: 0L
    val total = parseMoneyToCents(totalText)
    val diff = total?.let { it - (itemsTotal + tax) }
    // Autosave the in-progress draft so back/process death loses nothing.
    SideEffect {
        onAutosave(
            draft.copy(
                store = store,
                date = runCatching { LocalDate.parse(dateText.trim()) }
                    .getOrElse { draft.date },
                subtotalCents = parseMoneyToCents(subtotalText),
                taxCents = parseMoneyToCents(taxText),
                totalCents = total,
                items = items.map { item ->
                    LineItem(
                        id = item.id, rawName = item.rawName,
                        productName = item.productName, category = item.category,
                        quantity = item.quantity.toDoubleOrNull() ?: 1.0,
                        unit = item.unit,
                        unitPriceCents = parseMoneyToCents(item.unitPrice),
                        lineTotalCents = parseMoneyToCents(item.finalTotal) ?: 0L,
                        lowConfidence = item.lowConfidence,
                        productNumber = item.productNumber,
                        grossLineTotalCents = parseMoneyToCents(item.grossTotal),
                        discountCents = parseMoneyToCents(item.discount) ?: 0L,
                        packSize = item.packSize.toDoubleOrNull(),
                        packUnit = item.packUnit.trim().lowercase(),
                    )
                },
            )
        )
    }
    BackHandler { showDiscardConfirm = true }
    if (showDiscardConfirm) {
        AlertDialog(
            onDismissRequest = { showDiscardConfirm = false },
            title = { Text("Discard this draft?") },
            text = { Text("Your edits are autosaved. Discarding removes the saved draft.") },
            confirmButton = {
                TextButton(onClick = { showDiscardConfirm = false; onCancel() }) {
                    Text("Discard")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDiscardConfirm = false }) { Text("Keep editing") }
            },
        )
    }

    // Duplicate-line merging: same product number + same unit. Nothing
    // merges automatically; the later row offers a merge into the earliest
    // matching row, with a preview, extra confirmation when the rows differ,
    // and an undo snapshot. "Keep separate" dismisses that row's offer.
    val dismissedDuplicates = remember { mutableStateListOf<String>() }
    var mergeUndoSnapshot by remember { mutableStateOf<List<ItemDraft>?>(null) }
    var mergeUndoLabel by remember { mutableStateOf("") }
    var mergeUndoTargetId by remember { mutableStateOf<String?>(null) }
    var mergeUndoTargetSignature by remember { mutableStateOf<String?>(null) }
    var pendingMerge by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pendingUndoConfirm by remember { mutableStateOf(false) }
    // Photo viewing: pinned strip starts ON; tap opens full-screen viewer.
    var photoPinned by remember { mutableStateOf(true) }
    var stripHeightDp by remember { mutableStateOf(150f) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    // Collapsible item cards: flagged rows start expanded.
    val expandedIds = remember {
        mutableStateListOf<String>().apply {
            addAll(items.filter { it.lowConfidence }.map { it.id })
        }
    }
    var saveIssues by remember { mutableStateOf<List<Int>?>(null) }
    var duplicateWarning by remember { mutableStateOf<Receipt?>(null) }
    var deletedItem by remember { mutableStateOf<Pair<Int, ItemDraft>?>(null) }
    fun doSave() {
        val date = runCatching { LocalDate.parse(dateText.trim()) }.getOrNull()
        val parsedPairs = items.mapNotNull { item ->
            val discount = parseMoneyToCents(item.discount) ?: 0L
            val gross = parseMoneyToCents(item.grossTotal)
                ?: parseMoneyToCents(item.finalTotal)?.plus(discount)
                ?: return@mapNotNull null
            val final = parseMoneyToCents(item.finalTotal) ?: (gross - discount)
            val raw = item.rawName.trim()
            val product = item.productName.trim().ifBlank {
                if (raw.isBlank()) return@mapNotNull null
                ReceiptParser.canonicalProductName(raw)
            }
            val lineItem = LineItem(
                id = item.id, rawName = raw.ifBlank { product },
                productName = product,
                category = item.category.ifBlank { Categories.OTHER },
                quantity = item.quantity.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0,
                unit = item.unit,
                unitPriceCents = parseMoneyToCents(item.unitPrice),
                lineTotalCents = final, lowConfidence = false,
                productNumber = item.productNumber.trim(),
                grossLineTotalCents = gross, discountCents = gross - final,
                                packSize = item.packSize.toDoubleOrNull(),
                                packUnit = item.packUnit.trim().lowercase(),
            )
            val override = if (item.applyToExisting || item.applyToFuture) {
                ProductOverride(item.originalProductName, product, lineItem.category,
                    item.applyToExisting, item.applyToFuture)
            } else null
            lineItem to override
        }
        val parsedItems = parsedPairs.map { it.first }
        when {
            date == null -> error = "Enter the date as yyyy-mm-dd."
            parsedItems.isEmpty() ->
                error = "Add at least one item with a name and a gross or final total."
            else -> onSave(
                draft.copy(
                    store = store.trim().ifBlank { "Unknown store" }, date = date,
                    subtotalCents = parseMoneyToCents(subtotalText),
                    taxCents = parseMoneyToCents(taxText),
                    totalCents = total ?: (parsedItems.sumOf { it.lineTotalCents } + tax),
                    items = parsedItems,
                ),
                parsedPairs.mapNotNull { it.second },
            )
        }
    }

    fun draftGross(item: ItemDraft): Long? =
        parseMoneyToCents(item.grossTotal)
            ?: parseMoneyToCents(item.finalTotal)?.plus(parseMoneyToCents(item.discount) ?: 0L)
    fun draftFinal(item: ItemDraft): Long? =
        parseMoneyToCents(item.finalTotal)
            ?: draftGross(item)?.minus(parseMoneyToCents(item.discount) ?: 0L)
    fun draftUnitPrice(item: ItemDraft): Long? {
        parseMoneyToCents(item.unitPrice)?.let { return it }
        val qty = item.quantity.toDoubleOrNull() ?: return null
        val gross = draftGross(item) ?: return null
        return if (qty > 0) Math.round(gross / qty) else null
    }
    fun duplicateTargetIndex(index: Int): Int? {
        val item = items[index]
        val number = normalizeProductNumber(item.productNumber)
        if (number.isBlank()) return null
        if ((item.quantity.toDoubleOrNull() ?: 0.0) <= 0.0) return null
        if (draftGross(item) == null || draftFinal(item) == null) return null
        return items.indices.firstOrNull { i ->
            i < index &&
                normalizeProductNumber(items[i].productNumber) == number &&
                items[i].unit == item.unit &&
                (items[i].quantity.toDoubleOrNull() ?: 0.0) > 0.0 &&
                draftGross(items[i]) != null && draftFinal(items[i]) != null
        }
    }
    fun isDiscountDraft(item: ItemDraft): Boolean =
        item.productName.trim().equals("Discount", ignoreCase = true) ||
            (draftFinal(item) ?: 0L) < 0L || (draftGross(item) ?: 0L) < 0L
    fun discountAmount(item: ItemDraft): Long {
        val final = draftFinal(item) ?: 0L
        return if (final < 0L) -final
            else ((draftGross(item) ?: 0L) - final).coerceAtLeast(0L)
    }
    fun mergeDifferences(target: ItemDraft, duplicate: ItemDraft): List<String> {
        // A discount line has no product/category/price of its own to differ.
        if (isDiscountDraft(duplicate)) return emptyList()
        val differences = mutableListOf<String>()
        if (!target.productName.trim().equals(duplicate.productName.trim(), ignoreCase = true)) {
            differences += "product name (\"${target.productName}\" vs \"${duplicate.productName}\")"
        }
        if (target.category != duplicate.category) {
            differences += "category (${target.category} vs ${duplicate.category})"
        }
        val targetPrice = draftUnitPrice(target)
        val duplicatePrice = draftUnitPrice(duplicate)
        if (targetPrice != null && duplicatePrice != null && targetPrice != duplicatePrice) {
            differences += "regular unit price (${formatMoney(targetPrice)} vs " +
                "${formatMoney(duplicatePrice)} per ${target.unit}; merged price is the average)"
        }
        return differences
    }
    fun performMerge(targetId: String, duplicateId: String) {
        val targetIndex = items.indexOfFirst { it.id == targetId }
        val duplicateIndex = items.indexOfFirst { it.id == duplicateId }
        if (targetIndex < 0 || duplicateIndex < 0 || targetIndex == duplicateIndex) return
        val target = items[targetIndex]
        val duplicate = items[duplicateIndex]
        val targetQty = target.quantity.toDoubleOrNull() ?: return
        val duplicateQty = duplicate.quantity.toDoubleOrNull() ?: return
        val targetGross = draftGross(target) ?: return
        val duplicateGross = draftGross(duplicate) ?: return
        val targetFinal = draftFinal(target) ?: return
        val duplicateFinal = draftFinal(duplicate) ?: return
        mergeUndoSnapshot = items.map { it.copyDraft() }
        // Discount line: not another unit — qty/gross/unit price stay,
        // only the target discount (and final) update.
        val discountMerge = isDiscountDraft(duplicate)
        val mergedQty = if (discountMerge) targetQty else targetQty + duplicateQty
        val mergedGross = if (discountMerge) targetGross else targetGross + duplicateGross
        val mergedFinal = if (discountMerge) {
            targetGross - ((targetGross - targetFinal) + discountAmount(duplicate))
        } else targetFinal + duplicateFinal
        val mergedDiscount = mergedGross - mergedFinal
        target.quantity = trimNumberInput(mergedQty)
        target.grossTotal = centsToInput(mergedGross)
        target.discount = if (mergedDiscount != 0L) centsToInput(mergedDiscount) else ""
        target.finalTotal = centsToInput(mergedFinal)
        target.unitPrice = if (mergedQty > 0) {
            centsToInput(Math.round(mergedGross / mergedQty))
        } else ""
        target.lowConfidence = target.lowConfidence || duplicate.lowConfidence
        target.applyToExisting = target.applyToExisting || duplicate.applyToExisting
        target.applyToFuture = target.applyToFuture || duplicate.applyToFuture
        items.removeAt(duplicateIndex)
        mergeUndoLabel = "Merged duplicate into Item ${targetIndex + 1} " +
            "(${target.productName.ifBlank { target.rawName }}): qty ${trimNumberInput(mergedQty)}, " +
            "final ${formatMoney(mergedFinal)}."
        mergeUndoTargetId = target.id
        mergeUndoTargetSignature = target.signature()
        pendingMerge = null
    }
    fun performUndoMerge() {
        val snapshot = mergeUndoSnapshot ?: return
        items.clear()
        items.addAll(snapshot)
        mergeUndoSnapshot = null
        mergeUndoLabel = ""
        mergeUndoTargetId = null
        mergeUndoTargetSignature = null
        pendingUndoConfirm = false
    }

    fun attemptSave() {
        val incomplete = items.indices.filter { i ->
            val item = items[i]
            (item.rawName.isBlank() && item.productName.isBlank()) ||
                (parseMoneyToCents(item.grossTotal) == null &&
                    parseMoneyToCents(item.finalTotal) == null)
        }
        if (incomplete.isNotEmpty()) { saveIssues = incomplete; return }
        val duplicate = existingReceipts.firstOrNull { other ->
            other.id != draft.id &&
                storeChainKey(other.store) == storeChainKey(store) &&
                other.date.toString() == dateText.trim() &&
                total != null && other.totalCents == total
        }
        if (duplicate != null) duplicateWarning = duplicate else doSave()
    }
    saveIssues?.let { issues ->
        AlertDialog(
            onDismissRequest = { saveIssues = null },
            title = { Text("${issues.size} incomplete row(s)") },
            text = {
                Text(
                    issues.joinToString("\n") { i ->
                        val item = items.getOrNull(i)
                        "Item ${i + 1}: " + when {
                            item == null -> "missing"
                            item.rawName.isBlank() && item.productName.isBlank() -> "no name"
                            else -> "no price"
                        }
                    } + "\n\nIncomplete rows would be dropped on save."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val first = issues.first()
                    if (items[first].id !in expandedIds) expandedIds.add(items[first].id)
                    saveIssues = null
                    scope.launch { listState.animateScrollToItem((if (!photoPinned && draft.imagePaths.isNotEmpty()) 4 else 3) + first) }
                }) { Text("Jump to Item ${issues.first() + 1}") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        issues.sortedDescending().forEach { items.removeAt(it) }
                        saveIssues = null; doSave()
                    }) { Text("Remove rows & save") }
                    TextButton(onClick = { saveIssues = null; doSave() }) {
                        Text("Save anyway")
                    }
                }
            },
        )
    }
    duplicateWarning?.let { dup ->
        AlertDialog(
            onDismissRequest = { duplicateWarning = null },
            title = { Text("Possible duplicate receipt") },
            text = {
                Text(
                    "This looks like the ${dup.store} receipt from ${dup.date} " +
                        "(${dup.totalCents?.let { formatMoney(it) } ?: ""}, " +
                        "${dup.items.size} items) already saved."
                )
            },
            confirmButton = {
                TextButton(onClick = { duplicateWarning = null; doSave() }) {
                    Text("Save anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = { duplicateWarning = null }) { Text("Keep editing") }
            },
        )
    }
    deletedItem?.let { (deletedIndex, deleted) ->
        AlertDialog(
            onDismissRequest = { deletedItem = null },
            title = { Text("Item deleted") },
            text = { Text("Item ${deletedIndex + 1} (${deleted.productName.ifBlank { deleted.rawName }}) was removed.") },
            confirmButton = {
                TextButton(onClick = {
                    items.add(deletedIndex.coerceAtMost(items.size), deleted)
                    deletedItem = null
                }) { Text("Undo") }
            },
            dismissButton = {
                TextButton(onClick = { deletedItem = null }) { Text("Keep deleted") }
            },
        )
    }
    pendingMerge?.let { (targetId, duplicateId) ->
        val target = items.firstOrNull { it.id == targetId }
        val duplicate = items.firstOrNull { it.id == duplicateId }
        if (target != null && duplicate != null) {
            val targetQty = target.quantity.toDoubleOrNull() ?: 0.0
            val duplicateQty = duplicate.quantity.toDoubleOrNull() ?: 0.0
            val targetGross = draftGross(target) ?: 0L
            val duplicateGross = draftGross(duplicate) ?: 0L
            val targetFinal = draftFinal(target) ?: 0L
            val duplicateFinal = draftFinal(duplicate) ?: 0L
            val targetDiscount = targetGross - targetFinal
            val duplicateDiscount = duplicateGross - duplicateFinal
            val targetPrice = draftUnitPrice(target)
            val duplicatePrice = draftUnitPrice(duplicate)
            val nameDiffers = !target.productName.trim()
                .equals(duplicate.productName.trim(), ignoreCase = true)
            val categoryDiffers = target.category != duplicate.category
            val priceDiffers = targetPrice != null && duplicatePrice != null &&
                targetPrice != duplicatePrice
            AlertDialog(
                onDismissRequest = { pendingMerge = null },
                title = { Text("Merge duplicate lines?") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Same product #${target.productNumber} · earlier row is kept",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        MergeDiffRow("Product") {
                            MergeValue(target.productName.ifBlank { target.rawName }, nameDiffers)
                            if (nameDiffers) {
                                Text(" ← ")
                                MergeValue(
                                    duplicate.productName.ifBlank { duplicate.rawName }, true
                                )
                            }
                        }
                        MergeDiffRow("Category") {
                            MergeValue(target.category, categoryDiffers)
                            if (categoryDiffers) {
                                Text(" ← ")
                                MergeValue(duplicate.category, true)
                            }
                        }
                        MergeDiffRow("Unit price") {
                            if (priceDiffers) {
                                MergeValue(
                                    "${formatMoney(targetPrice!!)}/${target.unit}", true
                                )
                                Text(" ← ")
                                MergeValue(
                                    "${formatMoney(duplicatePrice!!)}/${duplicate.unit}", true
                                )
                            } else {
                                Text(
                                    (targetPrice?.let { "${formatMoney(it)}/${target.unit}" }
                                        ?: "—") + " · same"
                                )
                            }
                        }
                        MergeDiffRow("Quantity") {
                            Text(
                                "${trimNumberInput(targetQty)} + " +
                                    "${trimNumberInput(duplicateQty)} → " +
                                    "${trimNumberInput(targetQty + duplicateQty)} ${target.unit}",
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        MergeDiffRow("Gross") {
                            Text(
                                "${formatMoney(targetGross)} + ${formatMoney(duplicateGross)}" +
                                    " → ${formatMoney(targetGross + duplicateGross)}"
                            )
                        }
                        if (targetDiscount != 0L || duplicateDiscount != 0L) {
                            MergeDiffRow("Discount") {
                                Text(
                                    "${formatMoney(targetDiscount)} + " +
                                        "${formatMoney(duplicateDiscount)} → " +
                                        formatMoney(targetDiscount + duplicateDiscount)
                                )
                            }
                        }
                        MergeDiffRow("Final paid") {
                            Text(
                                "${formatMoney(targetFinal)} + ${formatMoney(duplicateFinal)}" +
                                    " → ${formatMoney(targetFinal + duplicateFinal)}",
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "Merged row keeps the values on the left. " +
                                "Undo can restore both rows before saving.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { performMerge(targetId, duplicateId) }) { Text("Merge") }
                },
                dismissButton = {
                    TextButton(onClick = { pendingMerge = null }) { Text("Keep separate") }
                },
            )
        }
    }
    if (pendingUndoConfirm) {
        AlertDialog(
            onDismissRequest = { pendingUndoConfirm = false },
            title = { Text("Undo merge?") },
            text = {
                Text(
                    "You edited the merged row after merging. Undo restores both original " +
                        "rows and also reverts that edit."
                )
            },
            confirmButton = {
                TextButton(onClick = { performUndoMerge() }) { Text("Undo merge") }
            },
            dismissButton = {
                TextButton(onClick = { pendingUndoConfirm = false }) { Text("Keep merged") }
            },
        )
    }

    if (showDatePicker) {
        val initialMillis = runCatching {
            LocalDate.parse(dateText.trim()).atStartOfDay(ZoneOffset.UTC)
                .toInstant().toEpochMilli()
        }.getOrNull()
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    datePickerState.selectedDateMillis?.let { millis ->
                        dateText = Instant.ofEpochMilli(millis)
                            .atZone(ZoneOffset.UTC).toLocalDate().toString()
                    }
                    showDatePicker = false
                }) { Text("OK") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("Cancel") }
            },
        ) { DatePicker(state = datePickerState) }
    }
    viewerIndex?.let { start ->
        ReceiptPhotoViewer(draft.imagePaths, start) { viewerIndex = null }
    }
    // LazyColumn indices for jump chips.
    val photoRowIndex = if (!photoPinned && draft.imagePaths.isNotEmpty()) 1 else -1
    val storeIndex = if (photoRowIndex >= 0) 2 else 1
    val itemsHeaderIndex = storeIndex + 1
    val firstItemIndex = itemsHeaderIndex + 1
    Scaffold(
        bottomBar = {
            Surface(shadowElevation = 8.dp) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        when {
                            total == null -> "Items ${formatMoney(itemsTotal)} + tax ${formatMoney(tax)}"
                            diff == 0L -> "= ${formatMoney(total)} ✓ reconciles"
                            else -> "Off by ${formatMoney(diff!!)}"
                        },
                        color = if (diff != null && diff != 0L)
                            MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { attemptSave() }) {
                        Icon(Icons.Filled.Save, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text("Save receipt")
                    }
                }
            }
        }
    ) { padding ->
      Column(modifier = Modifier.fillMaxSize().padding(padding)) {
        if (photoPinned && draft.imagePaths.isNotEmpty()) {
            Box(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                    .height(stripHeightDp.dp)
            ) {
                PinnedPhotoStrip(draft.imagePaths.first()) { viewerIndex = 0 }
                IconButton(
                    onClick = { viewerIndex = 0 },
                    modifier = Modifier.align(Alignment.TopEnd)
                        .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f), RoundedCornerShape(8.dp)),
                ) { Icon(Icons.Filled.Fullscreen, contentDescription = "View photo full-screen") }
            }
            Box(
                modifier = Modifier.fillMaxWidth().height(18.dp)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { _, drag ->
                            stripHeightDp = (stripHeightDp + drag / density)
                                .coerceIn(80f, 380f)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(width = 48.dp, height = 4.dp)
                        .background(MaterialTheme.colorScheme.outline, RoundedCornerShape(2.dp))
                )
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 12.dp)) {
                    IconButton(onClick = { showDiscardConfirm = true }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                    Text(
                        if (isNew) "Review receipt" else "Edit receipt",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f),
                    )
                    if (draft.imagePaths.isNotEmpty()) {
                        FilterChip(
                            selected = photoPinned,
                            onClick = { photoPinned = !photoPinned },
                            label = { Text(if (photoPinned) "Photo pinned" else "Photo off") },
                        )
                    }
                }
                // Jump chips: sections and flagged rows without scrolling.
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(vertical = 6.dp),
                ) {
                    item {
                        FilterChip(selected = false, onClick = {
                            scope.launch { listState.animateScrollToItem(storeIndex) }
                        }, label = { Text("Store & totals") })
                    }
                    itemsIndexed(items) { idx, it ->
                        if (it.lowConfidence) {
                            FilterChip(selected = false, onClick = {
                                if (it.id !in expandedIds) expandedIds.add(it.id)
                                scope.launch {
                                    listState.animateScrollToItem(firstItemIndex + idx)
                                }
                            }, label = { Text("⚠ Item ${idx + 1}") })
                        }
                    }
                    item {
                        FilterChip(selected = false, onClick = {
                            scope.launch { listState.animateScrollToItem(itemsHeaderIndex) }
                        }, label = { Text("Items 1–${items.size}") })
                    }
                    if (draft.imagePaths.isNotEmpty()) {
                        item {
                            FilterChip(selected = false, onClick = { viewerIndex = 0 },
                                label = { Text("Photo") })
                        }
                    }
                }
                banner?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                error?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }

            if (!photoPinned && draft.imagePaths.isNotEmpty()) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        draft.imagePaths.forEachIndexed { idx, path ->
                            ReceiptThumbnail(path, Modifier.size(96.dp)) { viewerIndex = idx }
                        }
                    }
                }
            }

            item {
                SuggestionField("Store", store, knownStores) { store = it }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(modifier = Modifier.weight(1f)) {
                        OutlinedTextField(
                            value = dateText,
                            onValueChange = { },
                            readOnly = true,
                            label = { Text("Date") },
                            trailingIcon = {
                                Icon(Icons.Filled.CalendarMonth, contentDescription = "Pick date")
                            },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                        )
                        Box(
                            modifier = Modifier.matchParentSize()
                                .clickable { showDatePicker = true }
                        )
                    }
                    MoneyField(totalText, { totalText = it }, "Receipt total $", Modifier.weight(1f))
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    MoneyField(subtotalText, { subtotalText = it }, "Subtotal $", Modifier.weight(1f))
                    MoneyField(taxText, { taxText = it }, "Tax $", Modifier.weight(1f))
                }
                Card(
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (diff == null || diff == 0L) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else MaterialTheme.colorScheme.errorContainer
                    ),
                ) {
                    Text(
                        when {
                            total == null -> "Items total ${formatMoney(itemsTotal)} + tax ${formatMoney(tax)}. Add the receipt total to check the scan."
                            diff == 0L -> "Reconciled: items ${formatMoney(itemsTotal)} + tax ${formatMoney(tax)} = ${formatMoney(total)}."
                            else -> "Does not reconcile: items + tax is ${formatMoney(itemsTotal + tax)}, receipt total is ${formatMoney(total)} (difference ${formatMoney(diff!!)}). Check for a missed or misread line."
                        },
                        modifier = Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            item {
                Text("Items", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "Product is the normalized name used for price history — e.g. raw “KS CHKN BRST” becomes “Chicken Breast”. " +
                        "Quantity + unit make $/kg comparisons honest.",
                    style = MaterialTheme.typography.bodySmall,
                )
                if (mergeUndoSnapshot != null) {
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer
                        ),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                        ) {
                            Text(
                                mergeUndoLabel,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f),
                            )
                            TextButton(onClick = {
                                val target = items.firstOrNull { it.id == mergeUndoTargetId }
                                if (target != null && mergeUndoTargetSignature != null &&
                                    target.signature() != mergeUndoTargetSignature
                                ) {
                                    pendingUndoConfirm = true
                                } else {
                                    performUndoMerge()
                                }
                            }) { Text("Undo") }
                        }
                    }
                }
            }

            itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
                run {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = if (item.lowConfidence) {
                            CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
                        } else CardDefaults.cardColors(),
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            val expanded = item.id in expandedIds
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().clickable {
                                    if (expanded) expandedIds.remove(item.id)
                                    else expandedIds.add(item.id)
                                },
                            ) {
                                Text(
                                    "Item ${index + 1} · " +
                                        item.productName.ifBlank { item.rawName } +
                                        (parseMoneyToCents(item.finalTotal)
                                            ?.let { " · ${formatMoney(it)}" } ?: "") +
                                        if (item.lowConfidence) " · check this row" else "",
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(if (expanded) "▾" else "▸")
                                IconButton(onClick = { deletedItem = index to item; items.removeAt(index) }) {
                                    Icon(Icons.Filled.Delete, contentDescription = "Remove item")
                                }
                            }
                            if (expanded) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = item.rawName,
                                    onValueChange = { item.rawName = it },
                                    label = { Text("Receipt name") },
                                    modifier = Modifier.weight(1.6f),
                                    singleLine = true,
                                )
                                OutlinedTextField(
                                    value = item.productNumber,
                                    onValueChange = { item.productNumber = it.trim() },
                                    label = { Text("Product #") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                )
                            }
                            SuggestionField("Product (for price history)", item.productName, knownProducts) {
                                item.productName = it
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Box(modifier = Modifier.weight(1.2f)) {
                                    DropdownField("Category", item.category, categories) {
                                        item.category = it
                                    }
                                }
                                OutlinedTextField(
                                    value = item.quantity,
                                    onValueChange = { value ->
                                        item.quantity = value
                                        val qty = value.toDoubleOrNull()
                                        val price = parseMoneyToCents(item.unitPrice)
                                        if (qty != null && qty > 0 && price != null) {
                                            item.grossTotal = centsToInput(Math.round(qty * price))
                                            item.syncFinal()
                                        }
                                    },
                                    label = { Text("Qty") },
                                    modifier = Modifier.weight(0.7f),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                )
                                Box(modifier = Modifier.weight(0.8f)) {
                                    DropdownField("Unit", item.unit, listOf("each", "kg", "lb", "L")) { newUnit ->
                                        // Switching kg <-> lb converts qty and
                                        // price-per-unit so the gross total holds.
                                        val qty = item.quantity.toDoubleOrNull()
                                        val price = parseMoneyToCents(item.unitPrice)
                                        if (qty != null && price != null) {
                                            when {
                                                item.unit == "kg" && newUnit == "lb" -> {
                                                    item.quantity = trimNumberInput(qty * LineItem.LB_PER_KG)
                                                    item.unitPrice = centsToInput(
                                                        Math.round(price / LineItem.LB_PER_KG)
                                                    )
                                                }
                                                item.unit == "lb" && newUnit == "kg" -> {
                                                    item.quantity = trimNumberInput(qty / LineItem.LB_PER_KG)
                                                    item.unitPrice = centsToInput(
                                                        Math.round(price * LineItem.LB_PER_KG)
                                                    )
                                                }
                                            }
                                        }
                                        item.unit = newUnit
                                    }
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = {
                                    val q = (item.quantity.toDoubleOrNull() ?: 1.0) - 1
                                    if (q > 0) item.quantity = trimNumberInput(q)
                                }) { Text("Qty −") }
                                OutlinedButton(onClick = {
                                    val q = (item.quantity.toDoubleOrNull() ?: 0.0) + 1
                                    item.quantity = trimNumberInput(q)
                                }) { Text("Qty +") }
                            }
                            MoneyField(item.unitPrice, { value ->
                                        item.unitPrice = value
                                        val qty = item.quantity.toDoubleOrNull()
                                        val price = parseMoneyToCents(value)
                                        if (qty != null && qty > 0 && price != null) {
                                            item.grossTotal = centsToInput(Math.round(qty * price))
                                            item.syncFinal()
                                        }
                                    }, "Regular $ / ${item.unit}", Modifier.weight(1f))
                                MoneyField(item.grossTotal, { value ->
                                        item.grossTotal = value
                                        val qty = item.quantity.toDoubleOrNull()
                                        val line = parseMoneyToCents(value)
                                        if (qty != null && qty > 0 && line != null) {
                                            item.unitPrice = centsToInput(Math.round(line / qty))
                                        }
                                        item.syncFinal()
                                    }, "Gross total $", Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                MoneyField(item.discount, { value ->
                                        item.discount = value
                                        item.syncFinal()
                                    }, "Discount $", Modifier.weight(1f))
                                MoneyField(item.finalTotal, { value ->
                                        item.finalTotal = value
                                        val gross = parseMoneyToCents(item.grossTotal)
                                        val final = parseMoneyToCents(value)
                                        if (gross != null && final != null) {
                                            item.discount = centsToInput(gross - final)
                                        }
                                    }, "Final paid $", Modifier.weight(1f))
                            }
                            val qty = item.quantity.toDoubleOrNull()
                            val line = parseMoneyToCents(item.grossTotal)
                            if (qty != null && qty > 0 && line != null && item.unit == "lb") {
                                Text(
                                    "Regular history compares in kg: " +
                                        "${formatMoney(Math.round(line / qty * LineItem.LB_PER_KG))} / kg",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedTextField(
                                    value = item.packSize,
                                    onValueChange = { item.packSize = it },
                                    label = { Text("Pack size") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                )
                                Box(modifier = Modifier.weight(1f)) {
                                    DropdownField(
                                        "Pack unit", item.packUnit.ifBlank { "—" },
                                        listOf("—", "ct", "g", "kg", "ml", "L"),
                                    ) { item.packUnit = if (it == "—") "" else it.lowercase() }
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = item.applyToExisting,
                                    onCheckedChange = { item.applyToExisting = it },
                                )
                                Text(
                                    "Apply product/category to all existing items with this product",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(
                                    checked = item.applyToFuture,
                                    onCheckedChange = { item.applyToFuture = it },
                                )
                                Text(
                                    "Remember for all future items read in as this product (any store)",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            val targetIndex = duplicateTargetIndex(index)
                            val dismissKey = item.id + "|" +
                                normalizeProductNumber(item.productNumber) + "|" + item.unit
                            if (targetIndex != null && dismissKey !in dismissedDuplicates) {
                                val target = items[targetIndex]
                                val discountMerge = isDiscountDraft(item)
                                val mergedQty = (target.quantity.toDoubleOrNull() ?: 0.0) +
                                    if (discountMerge) 0.0
                                    else (item.quantity.toDoubleOrNull() ?: 0.0)
                                val mergedGross = (draftGross(target) ?: 0L) +
                                    if (discountMerge) 0L else (draftGross(item) ?: 0L)
                                val mergedFinal = if (discountMerge) {
                                    (draftGross(target) ?: 0L) -
                                        (((draftGross(target) ?: 0L) - (draftFinal(target) ?: 0L)) +
                                            discountAmount(item))
                                } else (draftFinal(target) ?: 0L) + (draftFinal(item) ?: 0L)
                                val differences = mergeDifferences(target, item)
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.secondaryContainer
                                    ),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            "Same product # ${item.productNumber} as Item ${targetIndex + 1} " +
                                                "(${target.productName.ifBlank { target.rawName }} · ${target.category}). " +
                                                (if (discountMerge) {
                                                    "This line is a discount: merge preview: qty stays " +
                                                        "${target.quantity} ${item.unit}, discount +" +
                                                        "${formatMoney(discountAmount(item))}, "
                                                } else {
                                                    "Merge preview: qty ${target.quantity} → " +
                                                        "${trimNumberInput(mergedQty)} ${item.unit}, "
                                                }) +
                                                "gross ${formatMoney(mergedGross)}, final ${formatMoney(mergedFinal)}." +
                                                if (differences.isNotEmpty()) {
                                                    " Rows differ — review before merging."
                                                } else "",
                                            style = MaterialTheme.typography.bodySmall,
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Button(onClick = {
                                                if (differences.isEmpty()) {
                                                    performMerge(target.id, item.id)
                                                } else {
                                                    pendingMerge = target.id to item.id
                                                }
                                            }) { Text("Merge into Item ${targetIndex + 1}") }
                                            OutlinedButton(onClick = {
                                                dismissedDuplicates.add(dismissKey)
                                            }) { Text("Keep separate") }
                                        }
                                    }
                                }
                            }
                            } // expanded
                        }
                    }
                }
            }

            item {
                OutlinedButton(
                    onClick = {
                        val newItem = ItemDraft(
                            java.util.UUID.randomUUID().toString(), "", "", Categories.OTHER,
                            "1", "each", "", false,
                        )
                        items.add(newItem)
                        expandedIds.add(newItem.id)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Add item")
                }
            }

            if (draft.rawOcrText.isNotBlank()) {
                item {
                    TextButton(onClick = { showRaw = !showRaw }) {
                        Text(if (showRaw) "Hide raw OCR text" else "Show raw OCR text")
                    }
                    if (showRaw) {
                        Text(draft.rawOcrText, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }

        }
      }
    }
}


/** One labelled row in the compact merge-diff list. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MergeDiffRow(label: String, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            label,
            modifier = Modifier.size(width = 84.dp, height = 20.dp),
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(modifier = Modifier.weight(1f)) { content() }
    }
}

/** A merge-diff value; highlighted when it differs from the other row. */
@Composable
private fun MergeValue(value: String, highlighted: Boolean) {
    Text(
        value,
        modifier = if (highlighted) {
            Modifier
                .background(
                    MaterialTheme.colorScheme.tertiaryContainer,
                    RoundedCornerShape(4.dp),
                )
                .padding(horizontal = 5.dp, vertical = 1.dp)
        } else Modifier,
        fontWeight = if (highlighted) FontWeight.SemiBold else FontWeight.Normal,
    )
}

@Composable
/** Money field: tap selects all; typing bare digits 2399 becomes 23.99. */
@Composable
fun MoneyField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
) {
    var tfv by remember { mutableStateOf(TextFieldValue(value)) }
    var focused by remember { mutableStateOf(false) }
    if (!focused && tfv.text != value) tfv = TextFieldValue(value)
    OutlinedTextField(
        value = tfv,
        onValueChange = { new ->
            val raw = new.text
            val converted = if (raw.matches(Regex("\\d{3,}"))) {
                val cents = raw.toLongOrNull()
                if (cents != null) centsToInput(cents) else raw
            } else raw
            tfv = TextFieldValue(converted, TextRange(converted.length))
            onValueChange(converted)
        },
        label = { Text(label) },
        modifier = modifier.onFocusChanged { state ->
            focused = state.isFocused
            if (state.isFocused) tfv = tfv.copy(selection = TextRange(0, tfv.text.length))
        },
        singleLine = true,
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Next,
        ),
    )
}

@Composable
fun SuggestionField(
    label: String,
    value: String,
    suggestions: List<String>,
    onValueChange: (String) -> Unit,
) {
    // Inline scrolling chips, not a dropdown popup: a popup steals focus
    // on every keystroke and closes the keyboard while typing.
    val matches = if (value.isBlank()) emptyList() else suggestions.filter {
        it.contains(value, ignoreCase = true) && !it.equals(value, ignoreCase = true)
    }.take(6)
    Column {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
        )
        if (matches.isNotEmpty()) {
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(matches) { suggestion ->
                    FilterChip(
                        selected = false,
                        onClick = { onValueChange(suggestion) },
                        label = { Text(suggestion) },
                    )
                }
            }
        }
    }
}

@Composable
fun DropdownField(
    label: String,
    value: String,
    options: List<String>,
    onSelect: (String) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        // Label above, value alone in the button: "Category: Dairy & Eggs"
        // on one line overflowed the narrow column and clipped the value.
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall)
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(
                    value.ifBlank { "Select" },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
            }
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                DropdownMenuItem(
                    text = { Text(option) },
                    onClick = { onSelect(option); expanded = false },
                )
            }
        }
    }
}

@Composable
fun ReceiptThumbnail(path: String, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    val bitmap = remember(path) {
        runCatching {
            val options = BitmapFactory.Options().apply { inSampleSize = 4 }
            BitmapFactory.decodeFile(path, options)
        }.getOrNull()
    }
    val clickModifier = if (onClick != null) modifier.clickable { onClick() } else modifier
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Receipt photo",
            modifier = clickModifier,
            contentScale = ContentScale.Crop,
        )
    } else {
        Box(modifier = clickModifier, contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.ReceiptLong, contentDescription = "Receipt photo unavailable")
        }
    }
}

/** Pinned strip photo: drag to pan through the receipt, pinch to zoom,
 *  tap (or the expand button) for full-screen. */
@Composable
fun PinnedPhotoStrip(path: String, onExpand: () -> Unit) {
    val bitmap = remember(path) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(path, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= 1024) sample *= 2
            BitmapFactory.decodeFile(
                path, BitmapFactory.Options().apply { inSampleSize = sample }
            )
        }.getOrNull()
    }
    var scale by remember(path) { mutableStateOf(1f) }
    var offsetX by remember(path) { mutableStateOf(0f) }
    var offsetY by remember(path) { mutableStateOf(0f) }
    val transformState = rememberTransformableState { zoom, pan, _ ->
        scale = (scale * zoom).coerceIn(1f, 5f)
        offsetX += pan.x
        offsetY += pan.y
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "Receipt photo, drag to pan, tap for full-screen",
            contentScale = ContentScale.FillWidth,
            modifier = Modifier.fillMaxSize()
                .graphicsLayer(
                    scaleX = scale, scaleY = scale,
                    translationX = offsetX, translationY = offsetY,
                )
                .transformable(transformState)
                .pointerInput(path) {
                    detectTapGestures(
                        onTap = { onExpand() },
                        onDoubleTap = {
                            scale = 1f; offsetX = 0f; offsetY = 0f
                        },
                    )
                },
        )
    } else {
        ReceiptThumbnail(path, Modifier.fillMaxSize(), onClick = onExpand)
    }
}

/** Full-screen receipt photo: pinch zoom, drag pan, double-tap toggle,
 *  prev/next for multi-photo receipts. Back or ✕ closes. */
@Composable
fun ReceiptPhotoViewer(paths: List<String>, startIndex: Int, onClose: () -> Unit) {
    var index by remember { mutableStateOf(startIndex.coerceIn(0, paths.lastIndex)) }
    BackHandler { onClose() }
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
            val path = paths[index]
            val bitmap = remember(path) {
                runCatching {
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(path, bounds)
                    var sample = 1
                    while (bounds.outWidth / (sample * 2) >= 1024 &&
                        bounds.outHeight / (sample * 2) >= 1024
                    ) sample *= 2
                    BitmapFactory.decodeFile(
                        path, BitmapFactory.Options().apply { inSampleSize = sample }
                    )
                }.getOrNull()
            }
            var scale by remember(path) { mutableStateOf(1f) }
            var offsetX by remember(path) { mutableStateOf(0f) }
            var offsetY by remember(path) { mutableStateOf(0f) }
            val transformState = rememberTransformableState { zoom, pan, _ ->
                scale = (scale * zoom).coerceIn(1f, 6f)
                if (scale > 1f) { offsetX += pan.x; offsetY += pan.y }
                else { offsetX = 0f; offsetY = 0f }
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Receipt photo ${index + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                        .graphicsLayer(
                            scaleX = scale, scaleY = scale,
                            translationX = offsetX, translationY = offsetY,
                        )
                        .transformable(transformState)
                        .pointerInput(path) {
                            detectTapGestures(onDoubleTap = {
                                if (scale > 1f) { scale = 1f; offsetX = 0f; offsetY = 0f }
                                else scale = 2.5f
                            })
                        },
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = Color.White)
                }
                Text(
                    "Photo ${index + 1} of ${paths.size}",
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                if (paths.size > 1) {
                    TextButton(onClick = { if (index > 0) index-- }, enabled = index > 0) {
                        Text("‹ Prev", color = Color.White)
                    }
                    TextButton(
                        onClick = { if (index < paths.lastIndex) index++ },
                        enabled = index < paths.lastIndex,
                    ) { Text("Next ›", color = Color.White) }
                }
            }
        }
    }
}
