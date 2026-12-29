package com.example.ui.components

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import java.util.concurrent.ConcurrentHashMap

/**
 * Lightweight in-memory scroll position cache (#359).
 * Stores exact (firstVisibleItemIndex, firstVisibleItemScrollOffset) per screen/tab key
 * so returning from detail screens or switching filter tabs restores the exact scroll spot
 * immediately at frame 0 with zero background work or battery cost.
 */
object ScrollPositionMemory {
    data class LazyPos(val index: Int, val offset: Int)

    private val lazyPositions = ConcurrentHashMap<String, LazyPos>()
    private val scrollPositions = ConcurrentHashMap<String, Int>()

    fun getLazy(key: String): LazyPos = lazyPositions[key] ?: LazyPos(0, 0)

    fun saveLazy(key: String, index: Int, offset: Int) {
        lazyPositions[key] = LazyPos(index.coerceAtLeast(0), offset.coerceAtLeast(0))
    }

    fun getScroll(key: String): Int = scrollPositions[key] ?: 0

    fun saveScroll(key: String, value: Int) {
        scrollPositions[key] = value.coerceAtLeast(0)
    }

    fun clearAll() {
        lazyPositions.clear()
        scrollPositions.clear()
    }
}

/**
 * Remembers and restores a [LazyListState] across tab switches and screen navigation.
 * Declare this outside conditional `if (items.isEmpty())` blocks so transient empty frames
 * never reset the saved scroll offset.
 */
@Composable
fun rememberPersistentLazyListState(key: String): LazyListState {
    val state = remember(key) {
        val saved = ScrollPositionMemory.getLazy(key)
        LazyListState(
            firstVisibleItemIndex = saved.index,
            firstVisibleItemScrollOffset = saved.offset
        )
    }
    DisposableEffect(key, state) {
        onDispose {
            // Avoid overwriting a valid saved offset if the list never rendered items
            // (e.g. during a brief loading/empty frame).
            if (state.layoutInfo.totalItemsCount > 0) {
                ScrollPositionMemory.saveLazy(
                    key = key,
                    index = state.firstVisibleItemIndex,
                    offset = state.firstVisibleItemScrollOffset
                )
            }
        }
    }
    return state
}

/**
 * Remembers and restores a regular [ScrollState] across tab switches and screen navigation.
 */
@Composable
fun rememberPersistentScrollState(key: String): ScrollState {
    val state = remember(key) {
        ScrollState(initial = ScrollPositionMemory.getScroll(key))
    }
    DisposableEffect(key, state) {
        onDispose {
            if (state.maxValue > 0 || state.value > 0) {
                ScrollPositionMemory.saveScroll(key, state.value)
            }
        }
    }
    return state
}
