package com.example.accessibility

import android.graphics.Bitmap
import android.graphics.RectF

data class VisualShieldPatch(
    val bounds: RectF,
    val bitmap: Bitmap
)
