package com.example.ohmsistor

import android.content.Context
import org.opencv.core.Mat

/**
 * Wrapper sederhana yang meneruskan frame Mat dari ImageAnalysis
 * ke callback. Tidak perlu setup kamera sendiri karena kamera
 * sudah dikelola MainActivity via CameraX.
 */
class ResistorCameraView(private val context: Context) {

    private var onFrameCallback: ((Mat) -> Unit)? = null

    fun setOnFrameCallback(callback: (Mat) -> Unit) {
        onFrameCallback = callback
    }

    /** Dipanggil dari ImageAnalysis analyzer di MainActivity */
    fun onFrameReceived(mat: Mat) {
        onFrameCallback?.invoke(mat)
    }
}