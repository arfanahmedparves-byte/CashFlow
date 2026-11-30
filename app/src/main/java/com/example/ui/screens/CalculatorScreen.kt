package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.Backspace
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.DragonSubTopBar
import com.example.ui.components.SmoothReveal
import com.example.ui.theme.LocalDragonColors
import com.example.util.BengaliFormat

private data class CalcRow(
    val id: Int,
    val priceText: String = "",
    val qtyText: String = ""
) {
    val price: Double get() = BengaliFormat.parseAmount(priceText)
    val qty: Double get() = BengaliFormat.parseAmount(qtyText)
    val product: Double
        get() = if (priceText.isBlank() || qtyText.isBlank()) 0.0 else price * qty
}

private fun sanitizeDecimalInput(raw: String): String {
    val normalized = BengaliFormat.toEnglishDigits(raw)
    val sb = StringBuilder(normalized.length)
    var hasDot = false
    for (ch in normalized) {
        if (ch in '0'..'9') {
            sb.append(ch)
        } else if (ch == '.' && !hasDot) {
            hasDot = true
            sb.append(ch)
        }
    }
    return sb.toString()
}

@Composable
fun CalculatorScreen(
    onBack: () -> Unit
) {
    val ext = LocalDragonColors.current
    var rows by remember {
        mutableStateOf(List(6) { idx -> CalcRow(id = idx) })
    }
    var nextRowId by remember { mutableIntStateOf(6) }

    val grandTotal by remember {
        derivedStateOf { rows.sumOf { it.product } }
    }
    val activeRowsCount by remember {
        derivedStateOf { rows.count { it.product > 0.0 } }
    }
    val grandTotalInWords by remember {
        derivedStateOf { BengaliFormat.amountInWordsBn(grandTotal) }
    }

    Scaffold(
        topBar = {
            DragonSubTopBar(
                title = "ক্যালকুলেটর",
                subtitle = "দাম × পরিমাণ থেকে স্বয়ংক্রিয় মোট হিসাব",
                onBack = onBack,
                actions = {
                    IconButton(
                        onClick = {
                            rows = List(6) { idx -> CalcRow(id = idx) }
                            nextRowId = 6
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("calc_reset_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "সব হিসাব মুছুন",
                            tint = Color.White
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 10.dp,
                tonalElevation = 2.dp
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "মোট যোগফল",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "মোট ${BengaliFormat.toBengaliDigits(rows.size)} সারি • ${BengaliFormat.toBengaliDigits(activeRowsCount)}টি হিসাবযুক্ত",
                                style = MaterialTheme.typography.labelSmall,
                                color = ext.mutedText
                            )
                        }
                        Text(
                            text = BengaliFormat.formatTaka(grandTotal),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.testTag("calc_grand_total")
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "কথায়:",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = grandTotalInWords,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("calc_total_in_words")
                            )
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
            // Table Column Header: দাম | × | পরিমাণ | = | গুণফল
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
                        text = "দাম (৳)",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f)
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
                        text = "পরিমাণ",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(0.9f)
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
                        text = "গুণফল (৳)",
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
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(rows, key = { _, row -> row.id }) { idx, row ->
                    val rowContent: @Composable () -> Unit = {
                        CalculatorRowBoxes(
                            index = idx,
                            row = row,
                            onPriceChange = { newVal ->
                                val clean = sanitizeDecimalInput(newVal)
                                rows = rows.map {
                                    if (it.id == row.id) it.copy(priceText = clean) else it
                                }
                            },
                            onQtyChange = { newVal ->
                                val clean = sanitizeDecimalInput(newVal)
                                rows = rows.map {
                                    if (it.id == row.id) it.copy(qtyText = clean) else it
                                }
                            }
                        )
                    }
                    if (idx < 6) {
                        SmoothReveal(index = idx) { rowContent() }
                    } else {
                        rowContent()
                    }
                }

                item(key = "add_row_footer") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp, bottom = 10.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = {
                                rows = rows + CalcRow(id = nextRowId)
                                nextRowId += 1
                            },
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("calc_add_row_btn")
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Filled.Add,
                                        contentDescription = "আরও ১ সারি যোগ করুন",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "আরও ১ সারি যোগ করুন",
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
    onPriceChange: (String) -> Unit,
    onQtyChange: (String) -> Unit
) {
    val ext = LocalDragonColors.current
    val productVal = row.product
    val hasProduct = productVal > 0.0

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Box 1: Price (দাম)
        CalcNumberInputBox(
            value = row.priceText,
            onValueChange = onPriceChange,
            placeholder = "দাম",
            modifier = Modifier
                .weight(1f)
                .testTag("calc_price_$index")
        )

        Text(
            text = "×",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = ext.mutedText,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp)
        )

        // Box 2: Quantity (পরিমাণ)
        CalcNumberInputBox(
            value = row.qtyText,
            onValueChange = onQtyChange,
            placeholder = "পরিমাণ",
            modifier = Modifier
                .weight(0.9f)
                .testTag("calc_qty_$index")
        )

        Text(
            text = "=",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = ext.mutedText,
            textAlign = TextAlign.Center,
            modifier = Modifier.width(22.dp)
        )

        // Box 3: Product (গুণফল)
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
                .heightIn(min = 50.dp)
                .testTag("calc_product_$index")
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                contentAlignment = Alignment.CenterEnd
            ) {
                Text(
                    text = if (hasProduct) BengaliFormat.formatNumber(productVal) else "০",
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
private fun CalcNumberInputBox(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier
) {
    val ext = LocalDragonColors.current
    val isActive = value.isNotBlank()

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (isActive) 1.5.dp else 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else ext.cardBorder
        ),
        modifier = modifier.heightIn(min = 50.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 12.dp),
            contentAlignment = Alignment.Center
        ) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Decimal,
                    imeAction = ImeAction.Next
                ),
                modifier = Modifier.fillMaxWidth(),
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        if (value.isEmpty()) {
                            Text(
                                text = placeholder,
                                fontSize = 13.sp,
                                color = ext.mutedText.copy(alpha = 0.7f),
                                textAlign = TextAlign.Center,
                                maxLines = 1
                            )
                        }
                        innerTextField()
                    }
                }
            )
        }
    }
}
