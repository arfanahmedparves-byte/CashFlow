package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Backspace
import androidx.compose.material.icons.filled.Calculate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.example.util.BengaliFormat
import com.example.util.LocalAppStrings
import java.math.BigDecimal

private val IosBlack = Color(0xFF000000)
private val IosTopPillBg = Color(0xFF1C1C1E)
private val IosDigitBg = Color(0xFF2C2C2E)
private val IosFuncBg = Color(0xFF5C5C5F)
private val IosOrange = Color(0xFFFF9F0A)
private val IosMutedGray = Color(0xFF8E8E93)

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private sealed interface CalcBtnContent {
    data class TextLabel(val text: String) : CalcBtnContent
    data object BackspaceIcon : CalcBtnContent
}

private enum class CalcBtnStyle { FUNCTION, NUMBER, OPERATOR }

private data class CalcKeySpec(
    val id: String,
    val content: CalcBtnContent,
    val style: CalcBtnStyle,
    val contentDescription: String,
    val operatorChar: Char? = null
)

@Composable
fun CalculatorScreen(
    onBack: () -> Unit
) {
    val s = LocalAppStrings.current
    val isEn = s.isEn
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboardManager.current
    val view = LocalView.current

    // Keep system status bar icons white on the OLED black iPhone calculator surface
    DisposableEffect(view) {
        val window = view.context.findActivity()?.window
        val controller = if (window != null) WindowCompat.getInsetsController(window, view) else null
        val prevLightStatus = controller?.isAppearanceLightStatusBars
        if (controller != null) {
            controller.isAppearanceLightStatusBars = false
        }
        onDispose {
            if (controller != null && prevLightStatus != null) {
                controller.isAppearanceLightStatusBars = prevLightStatus
            }
        }
    }

    var state by remember { mutableStateOf(CalculatorUiState()) }
    var nextItemId by remember { mutableLongStateOf(1L) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var showInWords by remember { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }

    val allocateId: () -> Long = {
        val id = nextItemId
        nextItemId += 1L
        id
    }

    val mainDisplayText by remember(state, isEn) {
        derivedStateOf {
            when {
                state.isError -> if (isEn) "Error" else "ত্রুটি"
                state.isResultShown -> {
                    val bd = state.resultPlain.toBigDecimalOrNull()
                    if (bd != null) CalculatorEngine.formatBigDecimal(bd)
                    else CalculatorEngine.formatDisplayNumber(state.resultPlain)
                }
                state.rawExpression.isEmpty() -> BengaliFormat.toBengaliDigits("0")
                else -> CalculatorEngine.formatExpressionForDisplay(state.rawExpression)
            }
        }
    }

    val secondaryDisplayText by remember(state, isEn) {
        derivedStateOf {
            when {
                state.isShowingGt -> {
                    val cnt = BengaliFormat.toBengaliDigits(state.gtItems.size)
                    if (isEn) "GT ($cnt calculations)" else "GT (${cnt}টি হিসাবের যোগফল)"
                }
                state.lastExpressionRaw.isNotEmpty() -> {
                    CalculatorEngine.formatExpressionForDisplay(state.lastExpressionRaw)
                }
                else -> ""
            }
        }
    }

    val livePreviewValue by remember(state) {
        derivedStateOf {
            if (state.isResultShown || state.isError || state.rawExpression.isEmpty()) {
                null
            } else {
                val hasOp = state.rawExpression.drop(1).any { it in CalculatorEngine.OPERATORS || it == '%' }
                if (!hasOp) null
                else {
                    val cleaned = if (state.rawExpression.last() in CalculatorEngine.OPERATORS) {
                        state.rawExpression.dropLast(1)
                    } else {
                        state.rawExpression
                    }
                    when (val out = CalculatorEngine.evaluate(cleaned)) {
                        is CalculatorEngine.EvalOutcome.Success -> out.value
                        CalculatorEngine.EvalOutcome.Error -> null
                    }
                }
            }
        }
    }

    val currentNumericValue: BigDecimal? by remember(state, livePreviewValue) {
        derivedStateOf {
            when {
                state.isError -> null
                state.isResultShown -> state.resultPlain.toBigDecimalOrNull()
                livePreviewValue != null -> livePreviewValue
                else -> state.rawExpression.toBigDecimalOrNull()
            }
        }
    }

    val mainFontSize = when {
        mainDisplayText.length <= 7 -> 64.sp
        mainDisplayText.length <= 10 -> 50.sp
        mainDisplayText.length <= 14 -> 38.sp
        else -> 30.sp
    }

    val keypadRows = remember(isEn) {
        listOf(
            listOf(
                CalcKeySpec("backspace", CalcBtnContent.BackspaceIcon, CalcBtnStyle.FUNCTION, if (isEn) "Backspace" else "মুছুন"),
                CalcKeySpec("ac", CalcBtnContent.TextLabel("AC"), CalcBtnStyle.FUNCTION, if (isEn) "All Clear" else "সব পরিষ্কার"),
                CalcKeySpec("percent", CalcBtnContent.TextLabel("%"), CalcBtnStyle.FUNCTION, if (isEn) "Percent" else "শতাংশ"),
                CalcKeySpec("div", CalcBtnContent.TextLabel("÷"), CalcBtnStyle.OPERATOR, if (isEn) "Divide" else "ভাগ", '÷')
            ),
            listOf(
                CalcKeySpec("7", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("7")), CalcBtnStyle.NUMBER, "7"),
                CalcKeySpec("8", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("8")), CalcBtnStyle.NUMBER, "8"),
                CalcKeySpec("9", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("9")), CalcBtnStyle.NUMBER, "9"),
                CalcKeySpec("mul", CalcBtnContent.TextLabel("×"), CalcBtnStyle.OPERATOR, if (isEn) "Multiply" else "গুণ", '×')
            ),
            listOf(
                CalcKeySpec("4", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("4")), CalcBtnStyle.NUMBER, "4"),
                CalcKeySpec("5", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("5")), CalcBtnStyle.NUMBER, "5"),
                CalcKeySpec("6", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("6")), CalcBtnStyle.NUMBER, "6"),
                CalcKeySpec("sub", CalcBtnContent.TextLabel("−"), CalcBtnStyle.OPERATOR, if (isEn) "Subtract" else "বিয়োগ", '-')
            ),
            listOf(
                CalcKeySpec("1", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("1")), CalcBtnStyle.NUMBER, "1"),
                CalcKeySpec("2", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("2")), CalcBtnStyle.NUMBER, "2"),
                CalcKeySpec("3", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("3")), CalcBtnStyle.NUMBER, "3"),
                CalcKeySpec("add", CalcBtnContent.TextLabel("+"), CalcBtnStyle.OPERATOR, if (isEn) "Add" else "যোগ", '+')
            ),
            listOf(
                CalcKeySpec("negate", CalcBtnContent.TextLabel("+/−"), CalcBtnStyle.NUMBER, if (isEn) "Plus Minus" else "ধনাত্মক/ঋণাত্মক"),
                CalcKeySpec("0", CalcBtnContent.TextLabel(BengaliFormat.toBengaliDigits("0")), CalcBtnStyle.NUMBER, "0"),
                CalcKeySpec("dot", CalcBtnContent.TextLabel("."), CalcBtnStyle.NUMBER, if (isEn) "Decimal" else "দশমিক"),
                CalcKeySpec("eq", CalcBtnContent.TextLabel("="), CalcBtnStyle.OPERATOR, if (isEn) "Equals" else "সমান")
            )
        )
    }

    fun handleKey(spec: CalcKeySpec) {
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        copiedNotice = false
        state = when (spec.id) {
            "backspace" -> CalculatorEngine.onBackspace(state)
            "ac" -> CalculatorEngine.onAllClear(state)
            "percent" -> CalculatorEngine.onPercent(state)
            "negate" -> CalculatorEngine.onToggleSign(state)
            "dot" -> CalculatorEngine.onDecimal(state)
            "eq" -> CalculatorEngine.onEquals(state, allocateId)
            "div" -> CalculatorEngine.onOperator(state, '÷')
            "mul" -> CalculatorEngine.onOperator(state, '×')
            "sub" -> CalculatorEngine.onOperator(state, '-')
            "add" -> CalculatorEngine.onOperator(state, '+')
            else -> CalculatorEngine.onDigit(state, spec.id)
        }
    }

    Surface(
        color = IosBlack,
        modifier = Modifier.fillMaxSize()
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
            val gridGap = 12.dp
            val maxGridWidth = (maxWidth - 4.dp).coerceAtMost(440.dp)
            val keyByWidth = (maxGridWidth - gridGap * 3) / 4f
            val keyByHeight = ((maxHeight * 0.56f) - 58.dp - gridGap * 4) / 5f
            val keySize = minOf(keyByWidth, keyByHeight).coerceIn(50.dp, 86.dp)
            val keypadWidth = keySize * 4 + gridGap * 3

            Column(
                modifier = Modifier
                    .width(keypadWidth)
                    .fillMaxHeight()
                    .align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top iOS-style circular toolbar: Back + History (left) and Words toggle (right)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = IosTopPillBg,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable(onClick = onBack)
                                .testTag("calc_back_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = if (isEn) "Back" else "ফিরে যান",
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = IosTopPillBg,
                            modifier = Modifier
                                .size(48.dp)
                                .clip(CircleShape)
                                .clickable { showHistorySheet = true }
                                .testTag("calc_history_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Outlined.History,
                                    contentDescription = if (isEn) "History" else "হিসাবের ইতিহাস",
                                    tint = if (state.historyItems.isNotEmpty()) IosOrange else Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = if (showInWords) IosOrange.copy(alpha = 0.22f) else IosTopPillBg,
                        border = if (showInWords) BorderStroke(1.dp, IosOrange.copy(alpha = 0.6f)) else null,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable { showInWords = !showInWords }
                            .testTag("calc_words_toggle_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Filled.Calculate,
                                contentDescription = if (isEn) "Toggle Words" else "কথায় দেখুন",
                                tint = if (showInWords) IosOrange else Color.White,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }

                // Display Region (bottom-right aligned like iPhone Calculator)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 6.dp, vertical = 10.dp)
                        .clickable {
                            clipboard.setText(AnnotatedString(mainDisplayText))
                            copiedNotice = true
                        },
                    verticalArrangement = Arrangement.Bottom,
                    horizontalAlignment = Alignment.End
                ) {
                    if (copiedNotice) {
                        Text(
                            text = if (isEn) "Copied" else "কপি হয়েছে",
                            fontSize = 12.sp,
                            color = IosOrange,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                    }

                    if (secondaryDisplayText.isNotEmpty()) {
                        val secScroll = rememberScrollState()
                        LaunchedEffect(secondaryDisplayText) {
                            secScroll.scrollTo(secScroll.maxValue)
                        }
                        Text(
                            text = secondaryDisplayText,
                            style = TextStyle(
                                fontSize = 24.sp,
                                fontWeight = FontWeight.Normal,
                                color = if (state.isShowingGt) IosOrange else IosMutedGray,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            modifier = Modifier
                                .horizontalScroll(secScroll)
                                .padding(bottom = 4.dp)
                                .testTag("calc_expression_display")
                        )
                    }

                    val mainScroll = rememberScrollState()
                    LaunchedEffect(mainDisplayText) {
                        mainScroll.scrollTo(mainScroll.maxValue)
                    }
                    Text(
                        text = mainDisplayText,
                        style = TextStyle(
                            fontSize = mainFontSize,
                            fontWeight = FontWeight.Light,
                            color = if (state.isError) Color(0xFFFF6961) else Color.White,
                            fontFeatureSettings = "tnum"
                        ),
                        textAlign = TextAlign.End,
                        maxLines = 1,
                        modifier = Modifier
                            .horizontalScroll(mainScroll)
                            .testTag("calc_main_display")
                    )

                    if (livePreviewValue != null) {
                        Text(
                            text = "= ${CalculatorEngine.formatBigDecimal(livePreviewValue!!)}",
                            style = TextStyle(
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Normal,
                                color = IosMutedGray,
                                fontFeatureSettings = "tnum"
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                    }

                    if (showInWords && currentNumericValue != null) {
                        Text(
                            text = BengaliFormat.amountInWordsBn(currentNumericValue!!.toDouble()),
                            fontSize = 13.sp,
                            color = IosMutedGray,
                            textAlign = TextAlign.End,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }

                // GT (Grand Total) Action Bar right above the 5x4 keypad
                GtMemoryBar(
                    gtCount = state.gtItems.size,
                    gtTotal = state.gtTotal,
                    isShowingGt = state.isShowingGt,
                    isEn = isEn,
                    onPressGt = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        copiedNotice = false
                        state = CalculatorEngine.onGrandTotal(state, allocateId)
                    },
                    onClearGt = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        state = CalculatorEngine.onClearGt(state)
                    },
                    onOpenBreakdown = { showHistorySheet = true }
                )

                Spacer(Modifier.height(10.dp))

                // Exact iPhone 5x4 Circular Button Grid
                Column(
                    verticalArrangement = Arrangement.spacedBy(gridGap),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    keypadRows.forEach { rowSpecs ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(gridGap),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            rowSpecs.forEach { spec ->
                                val isActiveOp = spec.operatorChar != null &&
                                    state.activeTrailingOperator == spec.operatorChar
                                IphoneCalcCircleButton(
                                    spec = spec,
                                    size = keySize,
                                    isActiveOperator = isActiveOp,
                                    onClick = { handleKey(spec) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showHistorySheet) {
        CalculatorHistorySheet(
            gtItems = state.gtItems,
            historyItems = state.historyItems,
            gtTotal = state.gtTotal,
            isEn = isEn,
            onDismiss = { showHistorySheet = false },
            onSelectItem = { item ->
                state = CalculatorEngine.onSelectHistoryItem(state, item)
                showHistorySheet = false
            },
            onRemoveGtItem = { id ->
                state = CalculatorEngine.onRemoveGtItem(state, id)
            },
            onShowGt = {
                state = CalculatorEngine.onGrandTotal(state, allocateId)
                showHistorySheet = false
            },
            onClearGt = {
                state = CalculatorEngine.onClearGt(state)
            },
            onClearAllHistory = {
                state = state.copy(historyItems = emptyList(), gtItems = emptyList())
                if (state.isShowingGt) {
                    state = CalculatorEngine.onAllClear(state)
                }
            }
        )
    }
}

@Composable
private fun GtMemoryBar(
    gtCount: Int,
    gtTotal: BigDecimal,
    isShowingGt: Boolean,
    isEn: Boolean,
    onPressGt: () -> Unit,
    onClearGt: () -> Unit,
    onOpenBreakdown: () -> Unit
) {
    val hasGt = gtCount > 0
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Surface(
            shape = CircleShape,
            color = IosTopPillBg,
            border = BorderStroke(
                width = 1.dp,
                color = if (hasGt) IosOrange.copy(alpha = 0.35f) else Color(0xFF2C2C2E)
            ),
            modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onOpenBreakdown)
                .testTag("calc_gt_summary")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (hasGt) {
                        val cnt = BengaliFormat.toBengaliDigits(gtCount)
                        if (isEn) "GT ($cnt)" else "GT (${cnt}টি)"
                    } else {
                        if (isEn) "Grand Total" else "মোট হিসাব (GT)"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (hasGt) IosOrange else IosMutedGray,
                    maxLines = 1
                )
                Text(
                    text = if (hasGt) {
                        CalculatorEngine.formatBigDecimal(gtTotal)
                    } else {
                        BengaliFormat.toBengaliDigits("0")
                    },
                    style = TextStyle(
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (hasGt) Color.White else IosMutedGray,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (hasGt) {
            Surface(
                shape = CircleShape,
                color = IosDigitBg,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClearGt)
                    .testTag("calc_gt_clear_btn")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Filled.Close,
                        contentDescription = if (isEn) "Clear GT" else "GT মুছুন",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        Surface(
            shape = CircleShape,
            color = when {
                isShowingGt -> Color.White
                hasGt -> IosOrange
                else -> IosFuncBg
            },
            modifier = Modifier
                .height(48.dp)
                .widthIn(min = 82.dp)
                .clip(CircleShape)
                .clickable(onClick = onPressGt)
                .testTag("calc_gt_btn")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.padding(horizontal = 18.dp)
            ) {
                Text(
                    text = "GT",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isShowingGt) IosOrange else Color.White
                )
            }
        }
    }
}

@Composable
private fun IphoneCalcCircleButton(
    spec: CalcKeySpec,
    size: Dp,
    isActiveOperator: Boolean,
    onClick: () -> Unit
) {
    val bgColor = when {
        isActiveOperator -> Color.White
        spec.style == CalcBtnStyle.OPERATOR -> IosOrange
        spec.style == CalcBtnStyle.FUNCTION -> IosFuncBg
        else -> IosDigitBg
    }
    val fgColor = when {
        isActiveOperator -> IosOrange
        else -> Color.White
    }

    Surface(
        shape = CircleShape,
        color = bgColor,
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag("calc_key_${spec.id}")
    ) {
        Box(contentAlignment = Alignment.Center) {
            when (val c = spec.content) {
                CalcBtnContent.BackspaceIcon -> {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Backspace,
                        contentDescription = spec.contentDescription,
                        tint = fgColor,
                        modifier = Modifier.size((size.value * 0.34f).dp.coerceIn(20.dp, 28.dp))
                    )
                }
                is CalcBtnContent.TextLabel -> {
                    val fontSize = when {
                        spec.style == CalcBtnStyle.OPERATOR -> (size.value * 0.44f).sp.let {
                            if (it.value > 34f) 34.sp else if (it.value < 24f) 24.sp else it
                        }
                        c.text.length >= 3 -> (size.value * 0.28f).sp.let {
                            if (it.value > 22f) 22.sp else if (it.value < 16f) 16.sp else it
                        }
                        c.text.length == 2 -> (size.value * 0.33f).sp.let {
                            if (it.value > 26f) 26.sp else if (it.value < 18f) 18.sp else it
                        }
                        else -> (size.value * 0.40f).sp.let {
                            if (it.value > 32f) 32.sp else if (it.value < 22f) 22.sp else it
                        }
                    }
                    Text(
                        text = c.text,
                        fontSize = fontSize,
                        fontWeight = if (spec.style == CalcBtnStyle.OPERATOR) FontWeight.Medium else FontWeight.Normal,
                        color = fgColor,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CalculatorHistorySheet(
    gtItems: List<CalcHistoryItem>,
    historyItems: List<CalcHistoryItem>,
    gtTotal: BigDecimal,
    isEn: Boolean,
    onDismiss: () -> Unit,
    onSelectItem: (CalcHistoryItem) -> Unit,
    onRemoveGtItem: (Long) -> Unit,
    onShowGt: () -> Unit,
    onClearGt: () -> Unit,
    onClearAllHistory: () -> Unit
) {
    val gtIdSet = remember(gtItems) { gtItems.map { it.id }.toSet() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = IosTopPillBg,
        contentColor = Color.White,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isEn) "Calculation History & GT" else "হিসাবের ইতিহাস ও GT",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                if (historyItems.isNotEmpty()) {
                    TextButton(onClick = onClearAllHistory) {
                        Text(
                            text = if (isEn) "Clear All" else "সব মুছুন",
                            color = Color(0xFFFF6961),
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = IosDigitBg,
                border = BorderStroke(1.dp, IosOrange.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isEn) {
                                "Grand Total (${gtItems.size} items)"
                            } else {
                                "সর্বমোট GT (${BengaliFormat.toBengaliDigits(gtItems.size)}টি হিসাব)"
                            },
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = IosOrange
                        )
                        Text(
                            text = CalculatorEngine.formatBigDecimal(gtTotal),
                            style = TextStyle(
                                fontSize = 22.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                fontFeatureSettings = "tnum"
                            )
                        )
                    }

                    Text(
                        text = BengaliFormat.amountInWordsBn(gtTotal.toDouble()),
                        fontSize = 12.sp,
                        color = IosMutedGray
                    )

                    if (gtItems.isNotEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onShowGt,
                                colors = ButtonDefaults.buttonColors(containerColor = IosOrange),
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.weight(1f).height(44.dp)
                            ) {
                                Text(
                                    text = if (isEn) "Show GT" else "GT দেখান",
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                            OutlinedButton(
                                onClick = onClearGt,
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, IosMutedGray.copy(alpha = 0.4f)),
                                modifier = Modifier.height(44.dp)
                            ) {
                                Text(
                                    text = if (isEn) "Reset GT" else "GT মুছুন",
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            if (historyItems.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isEn) "No calculations yet. Press = to save." else "এখনো কোনো হিসাব নেই। = চাপলে এখানে যোগ হবে।",
                        fontSize = 14.sp,
                        color = IosMutedGray,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(historyItems, key = { it.id }) { item ->
                        val isInGt = item.id in gtIdSet
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = IosDigitBg,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onSelectItem(item) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = CalculatorEngine.formatExpressionForDisplay(item.expressionRaw),
                                        fontSize = 14.sp,
                                        color = IosMutedGray,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "= ${CalculatorEngine.formatBigDecimal(item.result)}",
                                        style = TextStyle(
                                            fontSize = 20.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White,
                                            fontFeatureSettings = "tnum"
                                        )
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    if (isInGt) {
                                        Surface(
                                            shape = RoundedCornerShape(6.dp),
                                            color = IosOrange.copy(alpha = 0.2f)
                                        ) {
                                            Text(
                                                text = "GT",
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = IosOrange,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                            )
                                        }
                                        IconButton(
                                            onClick = { onRemoveGtItem(item.id) },
                                            modifier = Modifier.size(40.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.DeleteOutline,
                                                contentDescription = if (isEn) "Remove from GT" else "GT থেকে সরান",
                                                tint = IosMutedGray,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}
