package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.KeyboardArrowUp
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.DragonSubTopBar
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat
import com.example.util.LocalAppStrings

private enum class CalcField { QTY, PRICE }

private data class CalcRow(
    val id: Int,
    val qtyText: String = "",
    val priceText: String = ""
) {
    val qty: Double get() = BengaliFormat.parseAmount(qtyText)
    val price: Double get() = BengaliFormat.parseAmount(priceText)
    val product: Double
        get() = if (priceText.isBlank() || qtyText.isBlank()) 0.0 else qty * price
}

private fun appendKeyToDecimal(current: String, key: String): String {
    return when (key) {
        "BACKSPACE" -> if (current.isNotEmpty()) current.dropLast(1) else ""
        "CLEAR" -> ""
        "." -> when {
            current.contains(".") -> current
            current.isEmpty() -> "0."
            else -> "$current."
        }
        else -> {
            if (current.length >= 12) current
            else if (current == "0") key
            else current + key
        }
    }
}

@Composable
fun CalculatorScreen(
    onBack: () -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current

    var rows by remember {
        mutableStateOf(List(4) { idx -> CalcRow(id = idx) })
    }
    var nextRowId by remember { mutableIntStateOf(4) }
    var activeCell by remember { mutableStateOf<Pair<Int, CalcField>?>(0 to CalcField.QTY) }
    var keypadExpanded by remember { mutableStateOf(true) }

    val grandTotal by remember {
        derivedStateOf { rows.sumOf { it.product } }
    }
    val activeRowsCount by remember {
        derivedStateOf { rows.count { it.product > 0.0 } }
    }
    val grandTotalInWords by remember(s.isEn) {
        derivedStateOf { BengaliFormat.amountInWordsBn(grandTotal) }
    }

    fun applyKey(key: String) {
        val target = activeCell ?: return
        val (rowId, field) = target
        rows = rows.map { r ->
            if (r.id != rowId) r
            else when (field) {
                CalcField.QTY -> r.copy(qtyText = appendKeyToDecimal(r.qtyText, key))
                CalcField.PRICE -> r.copy(priceText = appendKeyToDecimal(r.priceText, key))
            }
        }
    }

    fun advanceToNextCell() {
        val target = activeCell
        if (target == null) {
            rows.firstOrNull()?.let { activeCell = it.id to CalcField.QTY }
            keypadExpanded = true
            return
        }
        val (rowId, field) = target
        val currentIdx = rows.indexOfFirst { it.id == rowId }
        if (currentIdx < 0) return

        if (field == CalcField.QTY) {
            activeCell = rowId to CalcField.PRICE
        } else {
            if (currentIdx + 1 < rows.size) {
                activeCell = rows[currentIdx + 1].id to CalcField.QTY
            } else {
                val newId = nextRowId
                nextRowId += 1
                rows = rows + CalcRow(id = newId)
                activeCell = newId to CalcField.QTY
            }
        }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = s.calcTitle,
                subtitle = s.calcSubtitle,
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = { keypadExpanded = !keypadExpanded },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("calc_toggle_keypad_btn")
                    ) {
                        Icon(
                            imageVector = if (keypadExpanded) Icons.Outlined.KeyboardArrowDown else Icons.Outlined.KeyboardArrowUp,
                            contentDescription = if (s.isEn) "Toggle Keypad" else "কীপ্যাড",
                            tint = Color.White
                        )
                    }
                    IconButton(
                        onClick = {
                            rows = List(4) { idx -> CalcRow(id = idx) }
                            nextRowId = 4
                            activeCell = 0 to CalcField.QTY
                            keypadExpanded = true
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("calc_reset_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = s.calcClearAll,
                            tint = Color.White
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 12.dp,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Grand Total + In Words summary
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = s.calcGrandTotal,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = if (s.isEn) {
                                    "${rows.size} rows • $activeRowsCount active"
                                } else {
                                    "মোট ${BengaliFormat.toBengaliDigits(rows.size)} সারি • ${BengaliFormat.toBengaliDigits(activeRowsCount)}টি হিসাবযুক্ত"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText
                            )
                        }
                        Text(
                            text = BengaliFormat.formatTaka(grandTotal),
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("calc_grand_total")
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = s.calcInWordsLabel,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = grandTotalInWords,
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("calc_total_in_words")
                            )
                        }
                    }

                    // In-app Calculator Keypad (7-8-9 / 4-5-6 / 1-2-3 / . - 0 - Backspace)
                    if (keypadExpanded) {
                        CalculatorInAppKeypad(
                            activeRowNumber = activeCell?.let { (rid, _) ->
                                val idx = rows.indexOfFirst { it.id == rid }
                                if (idx >= 0) idx + 1 else null
                            },
                            activeField = activeCell?.second,
                            isEn = s.isEn,
                            onKey = ::applyKey,
                            onNext = ::advanceToNextCell,
                            onHide = { keypadExpanded = false }
                        )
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
            // Table Column Header: পরিমাণ | × | দাম (৳) | = | গুণফল (৳)
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = s.calcQtyHeader,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(0.9f)
                    )
                    Text(
                        text = "×",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ext.mutedText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(22.dp)
                    )
                    Text(
                        text = s.calcPriceHeader,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "=",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = ext.mutedText,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(22.dp)
                    )
                    Text(
                        text = s.calcProductHeader,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1.1f)
                    )
                }
            }
            HorizontalDivider(color = ext.cardBorder)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(rows, key = { _, row -> row.id }) { idx, row ->
                    CalculatorRowBoxes(
                        index = idx,
                        row = row,
                        isQtySelected = activeCell?.first == row.id && activeCell?.second == CalcField.QTY,
                        isPriceSelected = activeCell?.first == row.id && activeCell?.second == CalcField.PRICE,
                        qtyPlaceholder = s.calcQtyPlaceholder,
                        pricePlaceholder = s.calcPricePlaceholder,
                        onSelectQty = {
                            activeCell = row.id to CalcField.QTY
                            keypadExpanded = true
                        },
                        onSelectPrice = {
                            activeCell = row.id to CalcField.PRICE
                            keypadExpanded = true
                        }
                    )
                }

                item(key = "add_row_footer") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val newId = nextRowId
                                nextRowId += 1
                                rows = rows + CalcRow(id = newId)
                                activeCell = newId to CalcField.QTY
                                keypadExpanded = true
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(46.dp)
                                .testTag("calc_add_row_btn")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = s.calcAddRow,
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = s.calcAddRow,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CalculatorRowBoxes(
    index: Int,
    row: CalcRow,
    isQtySelected: Boolean,
    isPriceSelected: Boolean,
    qtyPlaceholder: String,
    pricePlaceholder: String,
    onSelectQty: () -> Unit,
    onSelectPrice: () -> Unit
) {
    val ext = LocalDragonColors.current
    val productVal = row.product
    val hasProduct = productVal > 0.0

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Box 1: Quantity FIRST (পরিমাণ)
        CalcNumberCell(
            value = row.qtyText,
            placeholder = qtyPlaceholder,
            isSelected = isQtySelected,
            onClick = onSelectQty,
            modifier = Modifier
                .weight(0.9f)
                .testTag("calc_qty_$index")
        )

        Text(
            text = "×",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = ext.mutedText,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp)
        )

        // Box 2: Price SECOND (দাম)
        CalcNumberCell(
            value = row.priceText,
            placeholder = pricePlaceholder,
            isSelected = isPriceSelected,
            onClick = onSelectPrice,
            modifier = Modifier
                .weight(1f)
                .testTag("calc_price_$index")
        )

        Text(
            text = "=",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = ext.mutedText,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp)
        )

        // Box 3: Product THIRD (গুণফল)
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (hasProduct) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
            } else {
                ext.subtleSurface
            },
            border = BorderStroke(
                width = 1.dp,
                color = if (hasProduct) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f) else ext.cardBorder
            ),
            modifier = Modifier
                .weight(1.1f)
                .heightIn(min = 48.dp)
                .testTag("calc_product_$index")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = if (hasProduct) BengaliFormat.formatNumber(productVal) else BengaliFormat.toBengaliDigits("0"),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (hasProduct) MaterialTheme.colorScheme.primary else ext.mutedText,
                    textAlign = TextAlign.End,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun CalcNumberCell(
    value: String,
    placeholder: String,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ext = LocalDragonColors.current
    val hasText = value.isNotEmpty()
    val borderColor = when {
        isSelected -> MaterialTheme.colorScheme.primary
        hasText -> MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
        else -> ext.cardBorder
    }
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor,
        border = BorderStroke(width = if (isSelected) 2.dp else 1.dp, color = borderColor),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            if (hasText) {
                Text(
                    text = BengaliFormat.toBengaliDigits(value),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            } else {
                Text(
                    text = placeholder,
                    fontSize = 13.sp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else ext.mutedText.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun CalculatorInAppKeypad(
    activeRowNumber: Int?,
    activeField: CalcField?,
    isEn: Boolean,
    onKey: (String) -> Unit,
    onNext: () -> Unit,
    onHide: () -> Unit
) {
    val ext = LocalDragonColors.current
    val s = LocalAppStrings.current

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Active cell indicator + larger Clear / Next / Hide controls
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            val fieldLabel = when (activeField) {
                CalcField.QTY -> s.calcQtyPlaceholder
                CalcField.PRICE -> s.calcPricePlaceholder
                null -> ""
            }
            val rowText = activeRowNumber?.let {
                if (isEn) "R$it • $fieldLabel"
                else "সারি ${BengaliFormat.toBengaliDigits(it)} • $fieldLabel"
            } ?: if (isEn) "Tap cell" else "বক্সে ট্যাপ করুন"

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = ext.subtleSurface,
                modifier = Modifier.weight(0.95f).height(48.dp)
            ) {
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.padding(horizontal = 10.dp)
                ) {
                    Text(
                        text = rowText,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            OutlinedButton(
                onClick = { onKey("CLEAR") },
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .height(48.dp)
                    .widthIn(min = 52.dp)
                    .testTag("calc_keypad_clear")
            ) {
                Text("C", fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }

            Button(
                onClick = onNext,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1.15f)
                    .height(50.dp)
                    .testTag("calc_keypad_next")
            ) {
                Text(
                    text = if (isEn) "Next" else "পরবর্তী",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = if (isEn) "Next" else "পরবর্তী",
                    modifier = Modifier.size(20.dp)
                )
            }

            FilledTonalIconButton(
                onClick = onHide,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    imageVector = Icons.Outlined.KeyboardArrowDown,
                    contentDescription = if (isEn) "Hide keypad" else "কীপ্যাড লুকান",
                    modifier = Modifier.size(24.dp)
                )
            }
        }

        // Digit Grid:
        // Row 1: 1 | 2 | 3
        // Row 2: 4 | 5 | 6
        // Row 3: 7 | 8 | 9
        // Row 4: . | 0 | ⌫
        val keyRows = listOf(
            listOf("1", "2", "3"),
            listOf("4", "5", "6"),
            listOf("7", "8", "9"),
            listOf(".", "0", "BACKSPACE")
        )

        keyRows.forEach { rowKeys ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowKeys.forEach { key ->
                    val isBackspace = key == "BACKSPACE"
                    val containerColor = if (isBackspace) {
                        ext.dangerBg
                    } else {
                        ext.subtleSurface
                    }
                    val contentColor = if (isBackspace) {
                        ext.danger
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = containerColor,
                        border = BorderStroke(1.dp, ext.cardBorder),
                        modifier = Modifier
                            .weight(1f)
                            .height(58.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onKey(key) }
                            .testTag("calc_key_$key")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            if (isBackspace) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.Backspace,
                                    contentDescription = if (isEn) "Backspace" else "মুছুন",
                                    tint = contentColor,
                                    modifier = Modifier.size(24.dp)
                                )
                            } else {
                                Text(
                                    text = if (key == ".") "." else BengaliFormat.toBengaliDigits(key),
                                    fontSize = if (key == ".") 24.sp else 22.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = contentColor
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
