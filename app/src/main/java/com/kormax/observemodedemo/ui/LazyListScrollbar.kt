package com.kormax.observemodedemo.ui

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.interactiveScrollbar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Adds a draggable scrollbar for [listState], shown when the content does not fit. */
@Composable
fun Modifier.lazyListScrollbar(listState: LazyListState): Modifier {
    val indicatorState = listState.scrollIndicatorState ?: return this
    val scope = rememberCoroutineScope()
    val scrollToFraction: (Float) -> Unit = { fraction ->
        scope.launch {
            val layoutInfo = listState.layoutInfo
            if (fraction >= 1f) {
                listState.scrollToItem((layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
                return@launch
            }
            val visibleItems = layoutInfo.visibleItemsInfo
            val lastStart = (layoutInfo.totalItemsCount - visibleItems.size).coerceAtLeast(0)
            val position = fraction.coerceAtLeast(0f) * lastStart
            val index = position.toInt()
            val itemSize = visibleItems.firstOrNull()?.size ?: 0
            listState.scrollToItem(index, ((position - index) * itemSize).toInt())
        }
    }
    return interactiveScrollbar(
        state = indicatorState,
        orientation = Orientation.Vertical,
        onThumbDrag = scrollToFraction,
        onTrackPress = scrollToFraction,
        isFadeEnabled = false,
        crossAxisTrackInset = 4.dp,
        mainAxisTrackInset = 8.dp,
    )
}
