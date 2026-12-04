package com.example.ui.screens

import com.example.util.BengaliFormat
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

data class CalcHistoryItem(
    val id: Long,
    val expressionRaw: String,
    val result: BigDecimal,
    val timestamp: Long = System.currentTimeMillis()
)

data class CalculatorUiState(
    val rawExpression: String = "",
    val lastExpressionRaw: String = "",
    val resultPlain: String = "0",
    val isResultShown: Boolean = false,
    val isShowingGt: Boolean = false,
    val isError: Boolean = false,
    val gtItems: List<CalcHistoryItem> = emptyList(),
    val historyItems: List<CalcHistoryItem> = emptyList(),
    val lastBinaryOp: Char? = null,
    val lastBinaryOperand: BigDecimal? = null
) {
    val gtTotal: BigDecimal
        get() = gtItems.fold(BigDecimal.ZERO) { acc, item -> acc.add(item.result) }

    val activeTrailingOperator: Char?
        get() = if (!isResultShown && rawExpression.isNotEmpty() && rawExpression.last() in CalculatorEngine.OPERATORS) {
            rawExpression.last()
        } else {
            null
        }
}

object CalculatorEngine {
    val OPERATORS = setOf('+', '-', '×', '÷')
    private val MATH_CTX = MathContext(14, RoundingMode.HALF_UP)

    private sealed interface ExprToken {
        data class Num(val value: BigDecimal, val isPercent: Boolean = false) : ExprToken
        data class Op(val op: Char) : ExprToken
    }

    sealed interface EvalOutcome {
        data class Success(val value: BigDecimal) : EvalOutcome
        data object Error : EvalOutcome
    }

    fun onDigit(state: CalculatorUiState, digit: String): CalculatorUiState {
        if (state.isResultShown || state.isError) {
            return state.copy(
                rawExpression = digit,
                lastExpressionRaw = "",
                resultPlain = digit,
                isResultShown = false,
                isShowingGt = false,
                isError = false,
                lastBinaryOp = null,
                lastBinaryOperand = null
            )
        }

        val expr = state.rawExpression
        if (expr.endsWith(")")) {
            val openIdx = expr.lastIndexOf("(-")
            if (openIdx >= 0) {
                val inner = expr.substring(openIdx + 2, expr.length - 1)
                if (inner.endsWith("%")) {
                    return state.copy(rawExpression = "${expr}×$digit")
                }
                val digitCount = inner.count { it.isDigit() }
                if (digitCount >= 15) return state
                val newInner = if (inner == "0") digit else inner + digit
                return state.copy(rawExpression = expr.substring(0, openIdx + 2) + newInner + ")")
            }
        }

        if (expr.endsWith("%")) {
            return state.copy(rawExpression = "${expr}×$digit")
        }

        val segStart = findLastSegmentStart(expr)
        val seg = expr.substring(segStart)
        val segDigits = seg.count { it.isDigit() }
        if (segDigits >= 15) return state

        val newExpr = when {
            seg == "0" -> expr.dropLast(1) + digit
            seg == "-0" -> expr.dropLast(1) + digit
            else -> expr + digit
        }
        return state.copy(rawExpression = newExpr)
    }

    fun onDecimal(state: CalculatorUiState): CalculatorUiState {
        if (state.isResultShown || state.isError) {
            return state.copy(
                rawExpression = "0.",
                lastExpressionRaw = "",
                resultPlain = "0.",
                isResultShown = false,
                isShowingGt = false,
                isError = false,
                lastBinaryOp = null,
                lastBinaryOperand = null
            )
        }

        val expr = state.rawExpression
        if (expr.endsWith(")")) {
            val openIdx = expr.lastIndexOf("(-")
            if (openIdx >= 0) {
                val inner = expr.substring(openIdx + 2, expr.length - 1)
                if (inner.endsWith("%")) {
                    return state.copy(rawExpression = "${expr}×0.")
                }
                if (inner.contains(".")) return state
                val newInner = if (inner.isEmpty()) "0." else "$inner."
                return state.copy(rawExpression = expr.substring(0, openIdx + 2) + newInner + ")")
            }
        }

        if (expr.endsWith("%")) {
            return state.copy(rawExpression = "${expr}×0.")
        }

        if (expr.isEmpty() || expr.last() in OPERATORS) {
            return state.copy(rawExpression = "${expr}0.")
        }

        val segStart = findLastSegmentStart(expr)
        val seg = expr.substring(segStart)
        if (seg.contains('.')) return state

        return state.copy(rawExpression = "$expr.")
    }

    fun onOperator(state: CalculatorUiState, op: Char): CalculatorUiState {
        if (state.isError) {
            return state.copy(
                rawExpression = "0$op",
                lastExpressionRaw = "",
                isResultShown = false,
                isShowingGt = false,
                isError = false
            )
        }

        if (state.isResultShown) {
            val base = state.resultPlain.ifBlank { "0" }
            val prefix = if (base.startsWith("-") && op !in setOf('+', '-')) base else base
            return state.copy(
                rawExpression = "$prefix$op",
                lastExpressionRaw = "",
                isResultShown = false,
                isShowingGt = false,
                lastBinaryOp = null,
                lastBinaryOperand = null
            )
        }

        val expr = state.rawExpression
        if (expr.isEmpty()) {
            return state.copy(rawExpression = "0$op")
        }

        val newExpr = if (expr.last() in OPERATORS) {
            expr.dropLast(1) + op
        } else {
            expr + op
        }
        return state.copy(rawExpression = newExpr)
    }

    fun onPercent(state: CalculatorUiState): CalculatorUiState {
        if (state.isError) return state

        if (state.isResultShown) {
            val current = state.resultPlain.toBigDecimalOrNull() ?: BigDecimal.ZERO
            val divided = current.divide(BigDecimal(100), MATH_CTX).stripTrailingZeros()
            val plain = toPlainDecimalString(divided)
            return state.copy(
                rawExpression = plain,
                lastExpressionRaw = "${state.resultPlain}%",
                resultPlain = plain,
                isResultShown = true,
                isShowingGt = false
            )
        }

        val expr = state.rawExpression
        if (expr.isEmpty() || expr.last() in OPERATORS || expr.endsWith("%")) return state

        if (expr.endsWith(")")) {
            val openIdx = expr.lastIndexOf("(-")
            if (openIdx >= 0) {
                val inner = expr.substring(openIdx + 2, expr.length - 1)
                if (inner.isEmpty() || inner.endsWith("%")) return state
                return state.copy(rawExpression = expr.dropLast(1) + "%)")
            }
        }

        return state.copy(rawExpression = "$expr%")
    }

    fun onToggleSign(state: CalculatorUiState): CalculatorUiState {
        if (state.isError) return state

        if (state.isResultShown) {
            val current = state.resultPlain.toBigDecimalOrNull() ?: return state
            if (current.compareTo(BigDecimal.ZERO) == 0) return state
            val negated = current.negate()
            val plain = toPlainDecimalString(negated)
            return state.copy(
                rawExpression = plain,
                resultPlain = plain,
                isShowingGt = false
            )
        }

        val expr = state.rawExpression
        if (expr.isEmpty() || expr == "0") return state
        if (expr.last() in OPERATORS) return state

        // Case 1: ends with (-X) or (-X%)
        if (expr.endsWith(")")) {
            val openIdx = expr.lastIndexOf("(-")
            if (openIdx >= 0) {
                val inner = expr.substring(openIdx + 2, expr.length - 1)
                return state.copy(rawExpression = expr.substring(0, openIdx) + inner)
            }
        }

        // Case 2: entire expression is a single negative number (-...) without wrapper
        val segStart = findLastSegmentStart(expr)
        if (segStart == 0) {
            val newExpr = if (expr.startsWith("-")) expr.drop(1) else "-$expr"
            return state.copy(rawExpression = newExpr)
        }

        // Case 3: number after an operator
        val prefix = expr.substring(0, segStart)
        val numSeg = expr.substring(segStart)
        if (numSeg.isEmpty() || numSeg == "0") return state
        return state.copy(rawExpression = "${prefix}(-$numSeg)")
    }

    fun onBackspace(state: CalculatorUiState): CalculatorUiState {
        if (state.isError) {
            return state.copy(
                rawExpression = "",
                lastExpressionRaw = "",
                resultPlain = "0",
                isResultShown = false,
                isShowingGt = false,
                isError = false
            )
        }

        if (state.isResultShown) {
            if (state.isShowingGt) {
                return state.copy(
                    rawExpression = "",
                    lastExpressionRaw = "",
                    resultPlain = "0",
                    isResultShown = false,
                    isShowingGt = false
                )
            }
            val edited = state.resultPlain.dropLast(1)
            val clean = if (edited.isEmpty() || edited == "-") "" else edited
            return state.copy(
                rawExpression = clean,
                lastExpressionRaw = "",
                resultPlain = clean.ifEmpty { "0" },
                isResultShown = false
            )
        }

        val expr = state.rawExpression
        if (expr.isEmpty()) return state

        if (expr.endsWith(")")) {
            val openIdx = expr.lastIndexOf("(-")
            if (openIdx >= 0) {
                val inner = expr.substring(openIdx + 2, expr.length - 1)
                val newExpr = if (inner.length <= 1) {
                    expr.substring(0, openIdx)
                } else {
                    expr.substring(0, openIdx + 2) + inner.dropLast(1) + ")"
                }
                return state.copy(rawExpression = newExpr)
            }
        }

        val dropped = expr.dropLast(1)
        val clean = if (dropped == "-") "" else dropped
        return state.copy(rawExpression = clean)
    }

    fun onAllClear(state: CalculatorUiState): CalculatorUiState {
        return state.copy(
            rawExpression = "",
            lastExpressionRaw = "",
            resultPlain = "0",
            isResultShown = false,
            isShowingGt = false,
            isError = false,
            gtItems = emptyList(),
            lastBinaryOp = null,
            lastBinaryOperand = null
        )
    }

    fun onEquals(state: CalculatorUiState, nextId: () -> Long): CalculatorUiState {
        if (state.isError) return state

        // If already showing GT, pressing = does not duplicate GT
        if (state.isResultShown && state.isShowingGt) {
            return state
        }

        // Repeat last binary operation on consecutive = presses
        if (state.isResultShown && state.lastBinaryOp != null && state.lastBinaryOperand != null) {
            val current = state.resultPlain.toBigDecimalOrNull() ?: return state
            val op = state.lastBinaryOp
            val operand = state.lastBinaryOperand
            val exprStr = "${toPlainDecimalString(current)}$op${formatOperandForRaw(operand)}"
            return when (val out = evaluate(exprStr)) {
                EvalOutcome.Error -> state.copy(isError = true, isResultShown = true, isShowingGt = false)
                is EvalOutcome.Success -> {
                    val plain = toPlainDecimalString(out.value)
                    val item = CalcHistoryItem(
                        id = nextId(),
                        expressionRaw = exprStr,
                        result = out.value
                    )
                    state.copy(
                        rawExpression = plain,
                        lastExpressionRaw = exprStr,
                        resultPlain = plain,
                        isResultShown = true,
                        isShowingGt = false,
                        isError = false,
                        gtItems = state.gtItems + item,
                        historyItems = listOf(item) + state.historyItems
                    )
                }
            }
        }

        val expr = state.rawExpression.trim()
        if (expr.isEmpty()) {
            return state.copy(
                rawExpression = "",
                lastExpressionRaw = "",
                resultPlain = "0",
                isResultShown = true,
                isShowingGt = false
            )
        }

        val cleanedExpr = if (expr.last() in OPERATORS) expr.dropLast(1) else expr
        if (cleanedExpr.isEmpty()) return state

        return when (val out = evaluate(cleanedExpr)) {
            EvalOutcome.Error -> state.copy(
                lastExpressionRaw = cleanedExpr,
                isError = true,
                isResultShown = true,
                isShowingGt = false,
                lastBinaryOp = null,
                lastBinaryOperand = null
            )
            is EvalOutcome.Success -> {
                val plain = toPlainDecimalString(out.value)
                val item = CalcHistoryItem(
                    id = nextId(),
                    expressionRaw = cleanedExpr,
                    result = out.value
                )
                val (repOp, repOperand) = extractLastBinaryOp(cleanedExpr)
                state.copy(
                    rawExpression = plain,
                    lastExpressionRaw = cleanedExpr,
                    resultPlain = plain,
                    isResultShown = true,
                    isShowingGt = false,
                    isError = false,
                    gtItems = state.gtItems + item,
                    historyItems = listOf(item) + state.historyItems,
                    lastBinaryOp = repOp,
                    lastBinaryOperand = repOperand
                )
            }
        }
    }

    fun onGrandTotal(state: CalculatorUiState, nextId: () -> Long): CalculatorUiState {
        // If there is an active non-evaluated expression, evaluate and add it to GT first
        var workingState = state
        if (!state.isResultShown && !state.isError && state.rawExpression.isNotBlank()) {
            workingState = onEquals(state, nextId)
            if (workingState.isError) return workingState
        }

        val gtList = workingState.gtItems
        val total = gtList.fold(BigDecimal.ZERO) { acc, item -> acc.add(item.result) }
        val plain = toPlainDecimalString(total)

        return workingState.copy(
            rawExpression = plain,
            resultPlain = plain,
            isResultShown = true,
            isShowingGt = true,
            isError = false,
            lastBinaryOp = null,
            lastBinaryOperand = null
        )
    }

    fun onClearGt(state: CalculatorUiState): CalculatorUiState {
        return if (state.isShowingGt) {
            state.copy(
                rawExpression = "",
                lastExpressionRaw = "",
                resultPlain = "0",
                isResultShown = false,
                isShowingGt = false,
                gtItems = emptyList()
            )
        } else {
            state.copy(gtItems = emptyList())
        }
    }

    fun onRemoveGtItem(state: CalculatorUiState, id: Long): CalculatorUiState {
        val updated = state.gtItems.filterNot { it.id == id }
        return if (state.isShowingGt) {
            val total = updated.fold(BigDecimal.ZERO) { acc, item -> acc.add(item.result) }
            val plain = toPlainDecimalString(total)
            state.copy(
                gtItems = updated,
                rawExpression = plain,
                resultPlain = plain
            )
        } else {
            state.copy(gtItems = updated)
        }
    }

    fun onSelectHistoryItem(state: CalculatorUiState, item: CalcHistoryItem): CalculatorUiState {
        val plain = toPlainDecimalString(item.result)
        return state.copy(
            rawExpression = plain,
            lastExpressionRaw = item.expressionRaw,
            resultPlain = plain,
            isResultShown = true,
            isShowingGt = false,
            isError = false,
            lastBinaryOp = null,
            lastBinaryOperand = null
        )
    }

    fun evaluate(rawExpr: String): EvalOutcome {
        val tokens = tokenize(rawExpr) ?: return EvalOutcome.Error
        if (tokens.isEmpty()) return EvalOutcome.Success(BigDecimal.ZERO)

        // First pass: resolve × and ÷ left-to-right
        val additiveTokens = mutableListOf<ExprToken>()
        var i = 0
        val first = tokens[0] as? ExprToken.Num ?: return EvalOutcome.Error
        var currentTermVal = if (first.isPercent) {
            first.value.divide(BigDecimal(100), MATH_CTX)
        } else {
            first.value
        }
        var currentTermIsStandalonePercent = first.isPercent
        i = 1

        while (i < tokens.size) {
            val opTok = tokens[i] as? ExprToken.Op ?: return EvalOutcome.Error
            val rightTok = tokens.getOrNull(i + 1) as? ExprToken.Num ?: return EvalOutcome.Error

            if (opTok.op == '×' || opTok.op == '÷') {
                val rhsVal = if (rightTok.isPercent) {
                    rightTok.value.divide(BigDecimal(100), MATH_CTX)
                } else {
                    rightTok.value
                }
                currentTermVal = if (opTok.op == '×') {
                    currentTermVal.multiply(rhsVal, MATH_CTX)
                } else {
                    if (rhsVal.compareTo(BigDecimal.ZERO) == 0) return EvalOutcome.Error
                    currentTermVal.divide(rhsVal, MATH_CTX)
                }
                currentTermIsStandalonePercent = false
            } else {
                additiveTokens.add(ExprToken.Num(currentTermVal, isPercent = currentTermIsStandalonePercent))
                additiveTokens.add(opTok)
                currentTermVal = rightTok.value
                currentTermIsStandalonePercent = rightTok.isPercent
            }
            i += 2
        }
        additiveTokens.add(ExprToken.Num(currentTermVal, isPercent = currentTermIsStandalonePercent))

        // Second pass: resolve + and - left-to-right (with iPhone-style A + B% = A + A*B/100)
        val firstAdd = additiveTokens[0] as ExprToken.Num
        var acc = if (firstAdd.isPercent) {
            firstAdd.value.divide(BigDecimal(100), MATH_CTX)
        } else {
            firstAdd.value
        }

        var j = 1
        while (j < additiveTokens.size) {
            val opTok = additiveTokens[j] as ExprToken.Op
            val rhsTok = additiveTokens[j + 1] as ExprToken.Num
            val rhsVal = if (rhsTok.isPercent) {
                acc.multiply(rhsTok.value, MATH_CTX).divide(BigDecimal(100), MATH_CTX)
            } else {
                rhsTok.value
            }
            acc = if (opTok.op == '+') acc.add(rhsVal, MATH_CTX) else acc.subtract(rhsVal, MATH_CTX)
            j += 2
        }

        val normalized = if (acc.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else acc.stripTrailingZeros()
        return EvalOutcome.Success(normalized)
    }

    private fun tokenize(expr: String): List<ExprToken>? {
        val result = mutableListOf<ExprToken>()
        var i = 0
        while (i < expr.length) {
            val ch = expr[i]
            when {
                ch == '(' -> {
                    val closeIdx = expr.indexOf(')', i + 1)
                    if (closeIdx < 0) return null
                    val inside = expr.substring(i + 1, closeIdx)
                    val isPct = inside.endsWith("%")
                    val numStr = if (isPct) inside.dropLast(1) else inside
                    val bd = numStr.toBigDecimalOrNull() ?: return null
                    result.add(ExprToken.Num(bd, isPercent = isPct))
                    i = closeIdx + 1
                }
                ch == '-' && (result.isEmpty() || result.last() is ExprToken.Op) -> {
                    val start = i
                    i++
                    while (i < expr.length && (expr[i].isDigit() || expr[i] == '.')) i++
                    if (i == start + 1) return null
                    val bd = expr.substring(start, i).toBigDecimalOrNull() ?: return null
                    var isPct = false
                    if (i < expr.length && expr[i] == '%') {
                        isPct = true
                        i++
                    }
                    result.add(ExprToken.Num(bd, isPercent = isPct))
                }
                ch.isDigit() || ch == '.' -> {
                    val start = i
                    while (i < expr.length && (expr[i].isDigit() || expr[i] == '.')) i++
                    val bd = expr.substring(start, i).toBigDecimalOrNull() ?: return null
                    var isPct = false
                    if (i < expr.length && expr[i] == '%') {
                        isPct = true
                        i++
                    }
                    result.add(ExprToken.Num(bd, isPercent = isPct))
                }
                ch in OPERATORS -> {
                    if (result.isEmpty() || result.last() is ExprToken.Op) return null
                    result.add(ExprToken.Op(ch))
                    i++
                }
                else -> return null
            }
        }
        return result
    }

    private fun extractLastBinaryOp(expr: String): Pair<Char?, BigDecimal?> {
        val tokens = tokenize(expr) ?: return null to null
        if (tokens.size >= 3) {
            val opTok = tokens[tokens.size - 2] as? ExprToken.Op
            val numTok = tokens[tokens.size - 1] as? ExprToken.Num
            if (opTok != null && numTok != null && !numTok.isPercent) {
                return opTok.op to numTok.value
            }
        }
        return null to null
    }

    private fun formatOperandForRaw(value: BigDecimal): String {
        val plain = toPlainDecimalString(value)
        return if (value.signum() < 0) "($plain)" else plain
    }

    private fun findLastSegmentStart(expr: String): Int {
        for (idx in expr.indices.reversed()) {
            val ch = expr[idx]
            if (ch in OPERATORS) {
                if (ch == '-' && idx == 0) return 0
                return idx + 1
            }
        }
        return 0
    }

    fun toPlainDecimalString(bd: BigDecimal): String {
        if (bd.compareTo(BigDecimal.ZERO) == 0) return "0"
        val rounded = bd.setScale(10, RoundingMode.HALF_UP).stripTrailingZeros()
        return if (rounded.compareTo(BigDecimal.ZERO) == 0) "0" else rounded.toPlainString()
    }

    fun formatDisplayNumber(rawNumber: String): String {
        if (rawNumber.isEmpty()) return BengaliFormat.toBengaliDigits("0")
        val isNeg = rawNumber.startsWith("-")
        val unsigned = if (isNeg) rawNumber.drop(1) else rawNumber
        val parts = unsigned.split(".", limit = 2)
        val intPart = parts[0]
        val groupedInt = if (intPart.isEmpty()) "0" else groupDigits(intPart)
        val joined = if (parts.size == 2) "$groupedInt.${parts[1]}" else groupedInt
        val signed = if (isNeg) "-$joined" else joined
        return BengaliFormat.toBengaliDigits(signed)
    }

    fun formatBigDecimal(bd: BigDecimal): String {
        if (bd.compareTo(BigDecimal.ZERO) == 0) return BengaliFormat.toBengaliDigits("0")
        val absBd = bd.abs()
        // Use scientific notation only for extreme magnitudes > 1e14
        if (absBd >= BigDecimal("100000000000000")) {
            val sci = bd.round(MathContext(8, RoundingMode.HALF_UP)).toString()
            return BengaliFormat.toBengaliDigits(sci)
        }
        val plain = toPlainDecimalString(bd)
        return formatDisplayNumber(plain)
    }

    fun formatExpressionForDisplay(rawExpr: String): String {
        if (rawExpr.isEmpty()) return BengaliFormat.toBengaliDigits("0")
        val sb = StringBuilder()
        var i = 0
        while (i < rawExpr.length) {
            val ch = rawExpr[i]
            when {
                ch.isDigit() || ch == '.' -> {
                    val start = i
                    while (i < rawExpr.length && (rawExpr[i].isDigit() || rawExpr[i] == '.')) i++
                    val numStr = rawExpr.substring(start, i)
                    val parts = numStr.split(".", limit = 2)
                    val grouped = if (parts[0].isEmpty()) "" else groupDigits(parts[0])
                    sb.append(BengaliFormat.toBengaliDigits(grouped))
                    if (parts.size == 2) {
                        sb.append('.')
                        sb.append(BengaliFormat.toBengaliDigits(parts[1]))
                    }
                }
                ch == '-' -> {
                    sb.append('−')
                    i++
                }
                else -> {
                    sb.append(ch)
                    i++
                }
            }
        }
        return sb.toString()
    }

    private fun groupDigits(digitsOnly: String): String {
        val len = digitsOnly.length
        if (len <= 3) return digitsOnly
        // South Asian grouping (e.g. 1,25,000 and 38,670) matching the rest of the app
        val lastThree = digitsOnly.takeLast(3)
        val remaining = digitsOnly.dropLast(3)
        val sb = StringBuilder()
        var i = remaining.length
        var count = 0
        while (i > 0) {
            i--
            sb.append(remaining[i])
            count++
            if (count == 2 && i > 0) {
                sb.append(',')
                count = 0
            }
        }
        return sb.reverse().toString() + "," + lastThree
    }
}
