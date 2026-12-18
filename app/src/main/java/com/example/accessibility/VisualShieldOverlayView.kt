package com.example.accessibility

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.View

class VisualShieldOverlayView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = false
    }
    private var patches: List<VisualShieldPatch> = emptyList()

    fun submitPatches(next: List<VisualShieldPatch>) {
        val previous = patches
        patches = next
        invalidate()
        previous.forEach { old ->
            if (next.none { it.bitmap === old.bitmap } && !old.bitmap.isRecycled) {
                old.bitmap.recycle()
            }
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        patches.forEach { patch ->
            if (!patch.bitmap.isRecycled) {
                canvas.drawBitmap(patch.bitmap, null, patch.bounds, paint)
            }
        }
    }

    fun clearPatches() {
        val previous = patches
        patches = emptyList()
        invalidate()
        previous.forEach { if (!it.bitmap.isRecycled) it.bitmap.recycle() }
    }
}
