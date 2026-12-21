package com.steadykey.vn.keyboard

import android.graphics.Rect
import android.os.Bundle
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.customview.widget.ExploreByTouchHelper

/**
 * Tích hợp TalkBack đầy đủ cho [KeyboardCanvasView] qua [ExploreByTouchHelper].
 */
class KeyboardAccessibilityHelper(
    hostView: View,
    private val itemsProvider: () -> List<KeyItem>,
    private val onActivateItem: (KeyItem) -> Unit,
    private val onLongActivateItem: ((KeyItem) -> Boolean)? = null
) : ExploreByTouchHelper(hostView) {

    override fun getVirtualViewAt(x: Float, y: Float): Int {
        val items = itemsProvider()
        for (i in items.indices) {
            val item = items[i]
            if (item.bounds.contains(x, y)) {
                return item.id
            }
        }
        return INVALID_ID
    }

    override fun getVisibleVirtualViews(virtualViewIds: MutableList<Int>) {
        val items = itemsProvider()
        for (i in items.indices) {
            virtualViewIds.add(items[i].id)
        }
    }

    override fun onPopulateEventForVirtualView(virtualViewId: Int, event: AccessibilityEvent) {
        val item = findItem(virtualViewId) ?: return
        event.text.add(item.contentDescription.ifEmpty { item.label })
        event.className = Button::class.java.name
    }

    override fun onPopulateNodeForVirtualView(
        virtualViewId: Int,
        node: AccessibilityNodeInfoCompat
    ) {
        val item = findItem(virtualViewId)
        if (item == null) {
            node.text = ""
            node.setBoundsInParent(Rect(0, 0, 1, 1))
            return
        }

        val desc = item.contentDescription.ifEmpty { item.label }
        node.text = desc
        node.contentDescription = desc
        node.className = Button::class.java.name
        node.isClickable = true
        node.addAction(AccessibilityNodeInfoCompat.ACTION_CLICK)
        if (item.type == KeyType.MODE_SYMBOLS || item.type == KeyType.MODE_LETTERS) {
            node.isLongClickable = true
            node.addAction(AccessibilityNodeInfoCompat.ACTION_LONG_CLICK)
        }

        val rect = Rect(
            item.bounds.left.toInt(),
            item.bounds.top.toInt(),
            item.bounds.right.toInt().coerceAtLeast(item.bounds.left.toInt() + 1),
            item.bounds.bottom.toInt().coerceAtLeast(item.bounds.top.toInt() + 1)
        )
        node.setBoundsInParent(rect)
    }

    override fun onPerformActionForVirtualView(
        virtualViewId: Int,
        action: Int,
        arguments: Bundle?
    ): Boolean {
        if (action == AccessibilityNodeInfoCompat.ACTION_CLICK) {
            val item = findItem(virtualViewId) ?: return false
            onActivateItem(item)
            sendEventForVirtualView(virtualViewId, AccessibilityEvent.TYPE_VIEW_CLICKED)
            return true
        }
        if (action == AccessibilityNodeInfoCompat.ACTION_LONG_CLICK) {
            val item = findItem(virtualViewId) ?: return false
            val handled = onLongActivateItem?.invoke(item) == true
            if (handled) {
                sendEventForVirtualView(virtualViewId, AccessibilityEvent.TYPE_VIEW_LONG_CLICKED)
            }
            return handled
        }
        return false
    }

    private fun findItem(virtualViewId: Int): KeyItem? {
        val items = itemsProvider()
        for (i in items.indices) {
            if (items[i].id == virtualViewId) return items[i]
        }
        return null
    }
}
