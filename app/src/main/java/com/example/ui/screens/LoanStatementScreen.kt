package com.example.ui.screens

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BusinessNoteEntity
import com.example.data.local.ShopSettings
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.EmptyStateView
import com.example.ui.components.SmoothReveal
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.LocalAppStrings
import com.example.util.PrintHelper
import java.util.Calendar
import java.util.TimeZone

enum class LoanTxType {
    GIVEN,
    RETURNED
}

data class ParsedLoanEntry(
    val noteEntity: BusinessNoteEntity,
    val partyName: String,
    val partyKey: String,
    val type: LoanTxType,
    val amount: Double,
    val noteText: String,
    val timestamp: Long
)

data class LoanStatementRow(
    val entry: ParsedLoanEntry,
    val runningBalance: Double
)

data class LoanPartySummary(
    val partyKey: String,
    val displayName: String,
    val totalGiven: Double,
    val totalReturned: Double,
    val netBalance: Double,
    val entryCount: Int,
    val latestTimestamp: Long,
    val isPinned: Boolean,
    val entries: List<ParsedLoanEntry>
)

object LoanNoteCodec {
    const val LOAN_TAG = "টাকা ধার"

    private val GIVEN_PREFIXES = listOf("টাকার পরিমাণ:", "Amount:")
    private val RETURNED_PREFIXES = listOf("ফেরত প্রাপ্তি:", "Returned:")

    fun normalizeKey(name: String): String =
        name.trim().replace(Regex("\\s+"), " ").lowercase()

    fun encode(
        type: LoanTxType,
        amount: Double,
        noteText: String,
        isEnglish: Boolean = false
    ): String {
        val header = when (type) {
            LoanTxType.GIVEN -> if (isEnglish) {
                "Amount: ${BengaliFormat.formatTaka(amount)}"
            } else {
                "টাকার পরিমাণ: ${BengaliFormat.formatTaka(amount)}"
            }
            LoanTxType.RETURNED -> if (isEnglish) {
                "Returned: ${BengaliFormat.formatTaka(amount)}"
            } else {
                "ফেরত প্রাপ্তি: ${BengaliFormat.formatTaka(amount)}"
            }
        }
        val cleanNote = noteText.trim()
        return if (cleanNote.isNotEmpty()) "$header\n$cleanNote" else header
    }

    fun parse(entity: BusinessNoteEntity): ParsedLoanEntry {
        val cleanName = entity.title.trim().ifBlank { "অজানা নাম" }
        val lines = entity.content.lines()
        val firstLine = lines.firstOrNull()?.trim().orEmpty()

        val matchedGiven = GIVEN_PREFIXES.firstOrNull { firstLine.startsWith(it, ignoreCase = true) }
        val matchedReturned = RETURNED_PREFIXES.firstOrNull { firstLine.startsWith(it, ignoreCase = true) }

        val type: LoanTxType
        val amount: Double
        val noteText: String

        when {
            matchedReturned != null -> {
                type = LoanTxType.RETURNED
                amount = BengaliFormat.parseAmount(firstLine.removePrefix(matchedReturned))
                noteText = lines.drop(1).joinToString("\n").trim()
            }
            matchedGiven != null -> {
                type = LoanTxType.GIVEN
                amount = BengaliFormat.parseAmount(firstLine.removePrefix(matchedGiven))
                noteText = lines.drop(1).joinToString("\n").trim()
            }
            else -> {
                type = LoanTxType.GIVEN
                val takaMatch = Regex("৳\\s*([০-৯0-9,.]+)").find(firstLine)
                if (takaMatch != null) {
                    amount = BengaliFormat.parseAmount(takaMatch.groupValues[1])
                    val stripped = firstLine.replace(takaMatch.value, "").trim()
                    noteText = (listOf(stripped) + lines.drop(1))
                        .filter { it.isNotBlank() }
                        .joinToString("\n")
                        .trim()
                } else {
                    val directAmt = BengaliFormat.parseAmount(firstLine)
                    if (directAmt > 0.0 && firstLine.all { it.isDigit() || it in '০'..'৯' || it == ',' || it == '.' || it == '৳' || it == ' ' }) {
                        amount = directAmt
                        noteText = lines.drop(1).joinToString("\n").trim()
                    } else {
                        amount = 0.0
                        noteText = entity.content.trim()
                    }
                }
            }
        }

        return ParsedLoanEntry(
            noteEntity = entity,
            partyName = cleanName,
            partyKey = normalizeKey(cleanName),
            type = type,
            amount = amount.coerceAtLeast(0.0),
            noteText = noteText,
            timestamp = entity.updatedAt
        )
    }

    fun groupParties(notes: List<BusinessNoteEntity>): List<LoanPartySummary> {
        val loanEntries = notes.filter { it.tag == LOAN_TAG }.map { parse(it) }
        return loanEntries
            .groupBy { it.partyKey }
            .map { (key, list) ->
                val sortedDesc = list.sortedWith(
                    compareByDescending<ParsedLoanEntry> { it.timestamp }
                        .thenByDescending { it.noteEntity.id }
                )
                val totalGiven = sortedDesc.filter { it.type == LoanTxType.GIVEN }.sumOf { it.amount }
                val totalReturned = sortedDesc.filter { it.type == LoanTxType.RETURNED }.sumOf { it.amount }
                val displayName = sortedDesc.first().partyName
                LoanPartySummary(
                    partyKey = key,
                    displayName = displayName,
                    totalGiven = totalGiven,
                    totalReturned = totalReturned,
                    netBalance = totalGiven - totalReturned,
                    entryCount = sortedDesc.size,
                    latestTimestamp = sortedDesc.first().timestamp,
                    isPinned = sortedDesc.any { it.noteEntity.isPinned },
                    entries = sortedDesc
                )
            }
            .sortedWith(
                compareByDescending<LoanPartySummary> { it.isPinned }
                    .thenByDescending { it.latestTimestamp }
            )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoanStatementScreen(
    initialPartyName: String,
    notes: List<BusinessNoteEntity>,
    settings: ShopSettings,
    onBack: () -> Unit,
    onAddLoanNote: (title: String, content: String, tag: String, isPinned: Boolean, timestamp: Long) -> Unit,
    onUpdateLoanNote: (note: BusinessNoteEntity, silent: Boolean, customUpdatedAt: Long?) -> Unit,
    onDeleteLoanNote: (Long) -> Unit,
    onShowMessage: (String) -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current
    val context = LocalContext.current

    var activePartyName by remember(initialPartyName) { mutableStateOf(initialPartyName.trim()) }
    val activePartyKey = remember(activePartyName) { LoanNoteCodec.normalizeKey(activePartyName) }

    val partyEntries = remember(notes, activePartyKey) {
        notes.filter { it.tag == LoanNoteCodec.LOAN_TAG }
            .map { LoanNoteCodec.parse(it) }
            .filter { it.partyKey == activePartyKey }
    }

    val displayPartyName = remember(partyEntries, activePartyName) {
        partyEntries.maxByOrNull { it.timestamp }?.partyName ?: activePartyName
    }

    val statementRows = remember(partyEntries) {
        val asc = partyEntries.sortedWith(
            compareBy<ParsedLoanEntry> { it.timestamp }.thenBy { it.noteEntity.id }
        )
        var running = 0.0
        val mapped = asc.map { entry ->
            running += if (entry.type == LoanTxType.GIVEN) entry.amount else -entry.amount
            LoanStatementRow(entry = entry, runningBalance = running)
        }
        mapped.reversed() // Newest at top, matching CustomerLedgerScreen
    }

    val totalGiven = remember(partyEntries) {
        partyEntries.filter { it.type == LoanTxType.GIVEN }.sumOf { it.amount }
    }
    val totalReturned = remember(partyEntries) {
        partyEntries.filter { it.type == LoanTxType.RETURNED }.sumOf { it.amount }
    }
    val netBalance = totalGiven - totalReturned

    var showOverflowMenu by remember { mutableStateOf(false) }
    var showEntryDialog by remember { mutableStateOf(false) }
    var editingEntry by remember { mutableStateOf<ParsedLoanEntry?>(null) }
    var showRenameDialog by remember { mutableStateOf(false) }
    var entryToDelete by remember { mutableStateOf<ParsedLoanEntry?>(null) }

    val pdfRows = remember(statementRows) {
        statementRows.map {
            PrintHelper.LoanPdfRow(
                timestamp = it.entry.timestamp,
                isReturned = it.entry.type == LoanTxType.RETURNED,
                amount = it.entry.amount,
                note = it.entry.noteText,
                runningBalance = it.runningBalance
            )
        }
    }

    val pdfSaverLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { uri ->
        if (uri != null) {
            val ok = PrintHelper.writeLoanStatementPdf(
                context = context,
                outputUri = uri,
                shopName = settings.shopName,
                shopPhone = settings.shopPhone,
                shopAddress = settings.shopAddress,
                partyName = displayPartyName,
                rows = pdfRows,
                totalGiven = totalGiven,
                totalReturned = totalReturned,
                netBalance = netBalance,
                isEnglish = s.isEn
            )
            onShowMessage(
                if (ok) {
                    if (s.isEn) "PDF saved successfully!" else "পিডিএফ সফলভাবে ডাউনলোড হয়েছে!"
                } else {
                    if (s.isEn) "Could not create PDF" else "পিডিএফ তৈরি করা যায়নি"
                }
            )
        }
    }

    fun launchPdf() {
        val safeName = displayPartyName.replace(" ", "_").ifBlank { "Loan" }
        pdfSaverLauncher.launch("${safeName}_ধার_বিবরণ.pdf")
    }

    fun shareStatement() {
        val text = PrintHelper.buildLoanStatementShareText(
            shopName = settings.shopName,
            shopPhone = settings.shopPhone,
            partyName = displayPartyName,
            rows = pdfRows,
            totalGiven = totalGiven,
            totalReturned = totalReturned,
            netBalance = netBalance,
            isEnglish = s.isEn
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
        }
        context.startActivity(
            Intent.createChooser(
                intent,
                if (s.isEn) "Share Loan Statement" else "ধারের বিবরণ শেয়ার করুন"
            )
        )
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = if (s.isEn) "Loan Statement" else "ধারের বিবরণ",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = {
                            editingEntry = null
                            showEntryDialog = true
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("loan_add_entry_btn")
                    ) {
                        Icon(
                            Icons.Filled.Add,
                            contentDescription = if (s.isEn) "New Entry" else "নতুন এন্ট্রি",
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = { launchPdf() },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("loan_pdf_btn")
                    ) {
                        Icon(
                            Icons.Outlined.PictureAsPdf,
                            contentDescription = if (s.isEn) "Download PDF" else "পিডিএফ ডাউনলোড",
                            tint = Color.White
                        )
                    }
                    Box {
                        IconButton(
                            onClick = { showOverflowMenu = true },
                            modifier = Modifier.minimumInteractiveComponentSize()
                        ) {
                            Icon(
                                Icons.Filled.MoreVert,
                                contentDescription = if (s.isEn) "More options" else "আরও অপশন",
                                tint = Color.White
                            )
                        }
                        DropdownMenu(
                            expanded = showOverflowMenu,
                            onDismissRequest = { showOverflowMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (s.isEn) "New Entry" else "নতুন এন্ট্রি যোগ করুন") },
                                leadingIcon = { Icon(Icons.Outlined.AddCard, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    editingEntry = null
                                    showEntryDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (s.isEn) "Rename" else "নাম পরিবর্তন করুন") },
                                leadingIcon = { Icon(Icons.Outlined.Edit, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showRenameDialog = true
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (s.isEn) "Share Statement" else "বিবরণ শেয়ার করুন") },
                                leadingIcon = { Icon(Icons.Outlined.Share, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    shareStatement()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(if (s.isEn) "Download PDF" else "পিডিএফ ডাউনলোড করুন") },
                                leadingIcon = { Icon(Icons.Outlined.PictureAsPdf, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    launchPdf()
                                }
                            )
                        }
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                border = BorderStroke(1.dp, ext.cardBorder)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (s.isEn) "Total" else "মোট",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1.45f)
                    )
                    Text(
                        text = BengaliFormat.formatNumber(totalGiven),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ext.danger,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(0.85f)
                            .padding(end = 3.dp)
                    )
                    Text(
                        text = BengaliFormat.formatNumber(totalReturned),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ext.success,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(0.85f)
                            .padding(end = 3.dp)
                    )
                    Box(
                        modifier = Modifier.weight(0.95f),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        FilledTonalButton(
                            onClick = { launchPdf() },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.height(32.dp)
                        ) {
                            Icon(Icons.Outlined.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("PDF", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // 1. Party Header Card matching Screenshot 2
            SmoothReveal(index = 0) {
                val (balLabel, balColor) = when {
                    netBalance > 0.005 -> {
                        val prefix = if (totalReturned > 0.005) {
                            if (s.isEn) "Due" else "পাওনা"
                        } else {
                            if (s.isEn) "Lent" else "মোট ধার"
                        }
                        "$prefix: ${BengaliFormat.formatTaka(netBalance)}" to ext.danger
                    }
                    netBalance < -0.005 -> {
                        val prefix = if (s.isEn) "Extra Returned" else "অতিরিক্ত ফেরত"
                        "$prefix: ${BengaliFormat.formatTaka(-netBalance)}" to ext.success
                    }
                    else -> {
                        (if (s.isEn) "Settled: ৳ 0" else "পরিশোধিত: ৳ ০") to ext.success
                    }
                }
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = displayPartyName,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (s.isEn) {
                                    "${partyEntries.size} entries"
                                } else {
                                    "মোট ${BengaliFormat.toBengaliDigits(partyEntries.size)}টি লেনদেন"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = ext.mutedText
                            )
                        }
                        Column(
                            horizontalAlignment = Alignment.End,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = balLabel,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = balColor
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(
                                    onClick = { showRenameDialog = true },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Edit,
                                        contentDescription = if (s.isEn) "Rename" else "নাম এডিট",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { shareStatement() },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Outlined.Share,
                                        contentDescription = if (s.isEn) "Share" else "শেয়ার করুন",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = ext.cardBorder)

            // 2. Quick Action Strip: নতুন এন্ট্রি | স্টেটমেন্ট শেয়ার
            Surface(color = MaterialTheme.colorScheme.surface) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clickable {
                                editingEntry = null
                                showEntryDialog = true
                            }
                            .padding(vertical = 8.dp, horizontal = 6.dp)
                            .testTag("loan_strip_add_btn"),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.AddCard,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (s.isEn) "New Entry" else "নতুন এন্ট্রি দিন",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }

                    VerticalDivider(color = ext.cardBorder)

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .minimumInteractiveComponentSize()
                            .clickable { shareStatement() }
                            .padding(vertical = 8.dp, horizontal = 6.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Sms,
                            contentDescription = null,
                            tint = ext.mutedText,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (s.isEn) "Share Report" else "হিসাব পাঠান",
                            style = MaterialTheme.typography.labelLarge,
                            color = ext.mutedText,
                            maxLines = 1
                        )
                    }
                }
            }

            HorizontalDivider(color = ext.cardBorder)

            // 3. 4-Column Statement Table Header matching Screenshot 2
            Surface(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (s.isEn) "Date & Note\n(Tap to edit)" else "তারিখ ও নোট\n(ট্যাপে এডিট)",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = ext.mutedText,
                        modifier = Modifier
                            .weight(1.45f)
                            .padding(horizontal = 4.dp, vertical = 5.dp)
                    )
                    VerticalDivider(color = ext.cardBorder)
                    Text(
                        text = if (s.isEn) "Money\nLent" else "ধার\nদিলাম",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ext.danger,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(0.85f)
                            .padding(horizontal = 4.dp, vertical = 5.dp)
                    )
                    VerticalDivider(color = ext.cardBorder)
                    Text(
                        text = if (s.isEn) "Money\nReturned" else "ফেরত\nপেলাম",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = ext.success,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(0.85f)
                            .padding(horizontal = 4.dp, vertical = 5.dp)
                    )
                    VerticalDivider(color = ext.cardBorder)
                    Text(
                        text = if (s.isEn) "Balance" else "ব্যালেন্স",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .weight(0.95f)
                            .padding(horizontal = 4.dp, vertical = 5.dp)
                    )
                }
            }
            HorizontalDivider(color = ext.cardBorder)

            // 4. Statement Table Rows (Tapping any row opens full Edit/Delete)
            if (statementRows.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    EmptyStateView(
                        icon = Icons.Outlined.ReceiptLong,
                        title = if (s.isEn) "No entries yet" else "কোনো লেনদেন নেই",
                        subtitle = if (s.isEn) {
                            "Tap + above to add a lending entry"
                        } else {
                            "উপরের + বাটনে ট্যাপ করে তারিখ, নোট ও টাকার পরিমাণ যোগ করুন"
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .background(MaterialTheme.colorScheme.surface)
                ) {
                    items(statementRows, key = { it.entry.noteEntity.id }) { row ->
                        val entry = row.entry
                        val rowDebitBg = ext.dangerBg.copy(alpha = 0.6f)
                        val rowCreditBg = ext.successBg.copy(alpha = 0.6f)

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(IntrinsicSize.Min)
                                .clickable {
                                    editingEntry = entry
                                    showEntryDialog = true
                                }
                                .padding(horizontal = 4.dp)
                                .testTag("loan_ledger_row_${entry.noteEntity.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Col 1: Date/Time (green), Type + edit hint, Note text
                            Column(
                                modifier = Modifier
                                    .weight(1.45f)
                                    .padding(vertical = 6.dp, horizontal = 3.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = BengaliFormat.formatCompactDateTime(entry.timestamp),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ext.success
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = if (entry.type == LoanTxType.RETURNED) {
                                            if (s.isEn) "Returned" else "ফেরত পেলাম"
                                        } else {
                                            if (s.isEn) "Money Lent" else "ধার দিলাম"
                                        },
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Icon(
                                        imageVector = Icons.Outlined.Edit,
                                        contentDescription = if (s.isEn) "Edit" else "এডিট",
                                        tint = ext.mutedText,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                                if (entry.noteText.isNotBlank()) {
                                    Text(
                                        text = entry.noteText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = ext.mutedText,
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            VerticalDivider(color = ext.cardBorder)

                            // Col 2: ধার দিলাম
                            Box(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight()
                                    .background(rowDebitBg)
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                if (entry.type == LoanTxType.GIVEN && entry.amount > 0.005) {
                                    Text(
                                        text = BengaliFormat.formatNumber(entry.amount),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.danger,
                                        textAlign = TextAlign.End
                                    )
                                }
                            }

                            VerticalDivider(color = ext.cardBorder)

                            // Col 3: ফেরত পেলাম
                            Box(
                                modifier = Modifier
                                    .weight(0.85f)
                                    .fillMaxHeight()
                                    .background(rowCreditBg)
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                if (entry.type == LoanTxType.RETURNED && entry.amount > 0.005) {
                                    Text(
                                        text = BengaliFormat.formatNumber(entry.amount),
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = ext.success,
                                        textAlign = TextAlign.End
                                    )
                                }
                            }

                            VerticalDivider(color = ext.cardBorder)

                            // Col 4: ব্যালেন্স
                            Box(
                                modifier = Modifier
                                    .weight(0.95f)
                                    .fillMaxHeight()
                                    .padding(horizontal = 4.dp, vertical = 6.dp),
                                contentAlignment = Alignment.CenterEnd
                            ) {
                                Text(
                                    text = BengaliFormat.formatTaka(row.runningBalance),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = if (row.runningBalance > 0.005) ext.danger else ext.success,
                                    textAlign = TextAlign.End
                                )
                            }
                        }
                        HorizontalDivider(color = ext.cardBorder)
                    }
                }
            }
        }
    }

    if (showEntryDialog) {
        val currentEdit = editingEntry
        LoanEntryEditorDialog(
            initialPartyName = displayPartyName,
            allowPartyNameEdit = false,
            existingSuggestions = emptyList(),
            existingEntry = currentEdit,
            onDismiss = {
                showEntryDialog = false
                editingEntry = null
            },
            onSave = { partyName, txType, amount, noteText, timestamp, isPinned ->
                val encodedContent = LoanNoteCodec.encode(
                    type = txType,
                    amount = amount,
                    noteText = noteText,
                    isEnglish = s.isEn
                )
                if (currentEdit != null) {
                    onUpdateLoanNote(
                        currentEdit.noteEntity.copy(
                            title = partyName,
                            content = encodedContent,
                            tag = LoanNoteCodec.LOAN_TAG,
                            isPinned = isPinned
                        ),
                        false,
                        timestamp
                    )
                } else {
                    onAddLoanNote(
                        partyName,
                        encodedContent,
                        LoanNoteCodec.LOAN_TAG,
                        isPinned,
                        timestamp
                    )
                }
                showEntryDialog = false
                editingEntry = null
            },
            onRequestDelete = if (currentEdit != null) {
                {
                    showEntryDialog = false
                    editingEntry = null
                    entryToDelete = currentEdit
                }
            } else null
        )
    }

    if (showRenameDialog) {
        var newName by remember(displayPartyName) { mutableStateOf(displayPartyName) }
        AlertDialog(
            onDismissRequest = { showRenameDialog = false },
            title = { Text(if (s.isEn) "Rename Person / Party" else "নাম পরিবর্তন করুন") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text(if (s.isEn) "Name *" else "ব্যক্তির / প্রতিষ্ঠানের নাম *") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                val trimmed = newName.trim()
                Button(
                    onClick = {
                        if (trimmed.isNotEmpty() && trimmed != displayPartyName) {
                            partyEntries.forEach { item ->
                                onUpdateLoanNote(
                                    item.noteEntity.copy(title = trimmed),
                                    true,
                                    item.timestamp
                                )
                            }
                            activePartyName = trimmed
                            onShowMessage(if (s.isEn) "Name updated" else "নাম পরিবর্তন হয়েছে")
                        }
                        showRenameDialog = false
                    },
                    enabled = trimmed.isNotEmpty()
                ) {
                    Text(s.save)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRenameDialog = false }) { Text(s.cancel) }
            }
        )
    }

    if (entryToDelete != null) {
        val target = entryToDelete!!
        AlertDialog(
            onDismissRequest = { entryToDelete = null },
            title = { Text(if (s.isEn) "Delete Entry?" else "এন্ট্রি মুছে ফেলবেন?") },
            text = {
                Text(
                    if (s.isEn) {
                        "Delete ${BengaliFormat.formatTaka(target.amount)} on ${BengaliFormat.formatCompactDate(target.timestamp)}?"
                    } else {
                        "${BengaliFormat.formatCompactDate(target.timestamp)} তারিখের ${BengaliFormat.formatTaka(target.amount)} এন্ট্রিটি মুছে ফেলবেন?"
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteLoanNote(target.noteEntity.id)
                        entryToDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = ext.danger, contentColor = Color.White)
                ) {
                    Text(s.delete)
                }
            },
            dismissButton = {
                TextButton(onClick = { entryToDelete = null }) { Text(s.cancel) }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LoanEntryEditorDialog(
    initialPartyName: String,
    allowPartyNameEdit: Boolean,
    existingSuggestions: List<String>,
    existingEntry: ParsedLoanEntry?,
    onDismiss: () -> Unit,
    onSave: (
        partyName: String,
        type: LoanTxType,
        amount: Double,
        noteText: String,
        timestamp: Long,
        isPinned: Boolean
    ) -> Unit,
    onRequestDelete: (() -> Unit)? = null
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current

    var partyName by remember(existingEntry, initialPartyName) {
        mutableStateOf(existingEntry?.partyName ?: initialPartyName)
    }
    var txType by remember(existingEntry) {
        mutableStateOf(existingEntry?.type ?: LoanTxType.GIVEN)
    }
    var amountInput by remember(existingEntry) {
        mutableStateOf(
            if (existingEntry != null && existingEntry.amount > 0.0) {
                val raw = if (existingEntry.amount % 1.0 == 0.0) {
                    existingEntry.amount.toLong().toString()
                } else {
                    existingEntry.amount.toString()
                }
                BengaliFormat.toBengaliDigits(raw)
            } else ""
        )
    }
    var noteInput by remember(existingEntry) {
        mutableStateOf(existingEntry?.noteText.orEmpty())
    }
    var timestamp by remember(existingEntry) {
        mutableLongStateOf(existingEntry?.timestamp ?: System.currentTimeMillis())
    }
    var isPinned by remember(existingEntry) {
        mutableStateOf(existingEntry?.noteEntity?.isPinned ?: false)
    }
    var showDatePicker by remember { mutableStateOf(false) }

    if (showDatePicker) {
        val utcInitial = remember(timestamp) {
            val localCal = Calendar.getInstance().apply { timeInMillis = timestamp }
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                clear()
                set(
                    localCal.get(Calendar.YEAR),
                    localCal.get(Calendar.MONTH),
                    localCal.get(Calendar.DAY_OF_MONTH),
                    12, 0, 0
                )
            }.timeInMillis
        }
        val dateState = rememberDatePickerState(initialSelectedDateMillis = utcInitial)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                Button(
                    onClick = {
                        val selectedUtc = dateState.selectedDateMillis
                        if (selectedUtc != null) {
                            val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                                timeInMillis = selectedUtc
                            }
                            val existingCal = Calendar.getInstance().apply { timeInMillis = timestamp }
                            val updatedLocal = Calendar.getInstance().apply {
                                set(
                                    utcCal.get(Calendar.YEAR),
                                    utcCal.get(Calendar.MONTH),
                                    utcCal.get(Calendar.DAY_OF_MONTH),
                                    existingCal.get(Calendar.HOUR_OF_DAY),
                                    existingCal.get(Calendar.MINUTE),
                                    existingCal.get(Calendar.SECOND)
                                )
                            }
                            timestamp = updatedLocal.timeInMillis
                        }
                        showDatePicker = false
                    }
                ) {
                    Text(s.ok)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text(s.cancel) }
            }
        ) {
            DatePicker(state = dateState)
        }
        return
    }

    val isEdit = existingEntry != null
    val parsedAmount = BengaliFormat.parseAmount(amountInput)
    val canSave = partyName.isNotBlank() && parsedAmount > 0.0

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (isEdit) {
                    if (s.isEn) "Edit Loan Entry" else "ধারের তথ্য পরিবর্তন"
                } else {
                    if (s.isEn) "New Loan Entry" else "টাকা ধার এন্ট্রি"
                }
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (allowPartyNameEdit) {
                    OutlinedTextField(
                        value = partyName,
                        onValueChange = { partyName = it },
                        label = { Text(if (s.isEn) "Person / Party Name *" else "নাম (কাকে ধার দিলেন) *") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("loan_party_name_input")
                    )
                    if (existingSuggestions.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(existingSuggestions) { suggestion ->
                                SuggestionChip(
                                    onClick = { partyName = suggestion },
                                    label = { Text(suggestion, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                        }
                    }
                }

                // Type toggle: ধার দিলাম | ফেরত পেলাম
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = txType == LoanTxType.GIVEN,
                        onClick = { txType = LoanTxType.GIVEN },
                        leadingIcon = if (txType == LoanTxType.GIVEN) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        label = { Text(if (s.isEn) "Money Lent" else "ধার দিলাম") },
                        modifier = Modifier.weight(1f)
                    )
                    FilterChip(
                        selected = txType == LoanTxType.RETURNED,
                        onClick = { txType = LoanTxType.RETURNED },
                        leadingIcon = if (txType == LoanTxType.RETURNED) {
                            { Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        } else null,
                        label = { Text(if (s.isEn) "Returned" else "ফেরত পেলাম") },
                        modifier = Modifier.weight(1f)
                    )
                }

                // Date Picker Row
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showDatePicker = true }
                        .testTag("loan_entry_date_btn")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Outlined.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = BengaliFormat.formatDate(timestamp),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = s.changeDateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it },
                    label = { Text(s.amountReqLabel) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier.fillMaxWidth().testTag("loan_entry_amount_input")
                )

                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text(if (s.isEn) "Note (Optional)" else "নোট / বিবরণ (ঐচ্ছিক)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("loan_entry_note_input")
                )

                if (onRequestDelete != null) {
                    TextButton(
                        onClick = onRequestDelete,
                        colors = ButtonDefaults.textButtonColors(contentColor = ext.danger),
                        modifier = Modifier.align(Alignment.Start)
                    ) {
                        Icon(Icons.Outlined.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (s.isEn) "Delete Entry" else "এন্ট্রি মুছে ফেলুন")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    if (canSave) {
                        onSave(
                            partyName.trim(),
                            txType,
                            parsedAmount,
                            noteInput.trim(),
                            timestamp,
                            isPinned
                        )
                    }
                },
                enabled = canSave,
                modifier = Modifier.testTag("loan_save_entry_btn")
            ) {
                Text(s.save)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(s.cancel) }
        }
    )
}
