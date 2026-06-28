package com.example.ohmsistor

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import android.widget.SeekBar
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.textview.MaterialTextView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import org.opencv.android.OpenCVLoader
import org.opencv.core.Mat
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "ResistorApp"
        private const val CAMERA_PERMISSION_REQUEST = 10
        private const val ZOOM_MIN   = 1.0f
        private const val ZOOM_MAX   = 5.0f
        private const val ZOOM_STEPS = 40
    }

    private lateinit var previewView    : PreviewView
    private lateinit var overlayImage   : android.widget.ImageView
    private lateinit var btnCapture     : MaterialButton
    private lateinit var btnGame        : MaterialButton
    private lateinit var btnRetake      : FloatingActionButton
    private lateinit var flashButton    : FloatingActionButton
    private lateinit var resultCard     : MaterialCardView
    private lateinit var resistanceValue: MaterialTextView
    private lateinit var colorBands     : MaterialTextView
    private lateinit var toleranceText  : MaterialTextView
    private lateinit var zoomSeekBar    : SeekBar
    private lateinit var zoomLabel      : MaterialTextView
    private lateinit var btnZoomIn      : MaterialButton
    private lateinit var btnZoomOut     : MaterialButton
    private lateinit var chipGroupBands : ChipGroup

    // Daftar pita aktif yang bisa diedit user (mutable copy dari hasil deteksi)
    private val activeBands = mutableListOf<ResistorImageProcessor.BandInfo>()

    private var camera          : Camera? = null
    private lateinit var cameraExecutor: ExecutorService
    private var isFlashOn       = false
    private var currentZoom     = ZOOM_MIN
    private var isProcessing    = false
    private var isShowingOverlay= false

    private lateinit var resistorProcessor: ResistorImageProcessor

    @Volatile private var latestFrame: Mat? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_main)

        if (!OpenCVLoader.initLocal()) {
            Log.e(TAG, "OpenCV GAGAL!")
            Toast.makeText(this, "OpenCV gagal diinisialisasi", Toast.LENGTH_LONG).show()
            finish()
            return
        }

        initViews()
        setupListeners()

        resistorProcessor = ResistorImageProcessor()
        cameraExecutor    = Executors.newSingleThreadExecutor()

        if (allPermissionsGranted()) {
            showInstructionsIfNeeded()
            startCamera()
        } else {
            ActivityCompat.requestPermissions(
                this, arrayOf(Manifest.permission.CAMERA), CAMERA_PERMISSION_REQUEST
            )
        }
    }

    private fun initViews() {
        previewView     = findViewById(R.id.previewView)
        overlayImage    = findViewById(R.id.overlayImageView)
        btnCapture      = findViewById(R.id.btnCapture)
        btnGame         = findViewById(R.id.btnGame)
        btnRetake       = findViewById(R.id.btnRetake)
        flashButton     = findViewById(R.id.flashButton)
        resultCard      = findViewById(R.id.resultCard)
        resistanceValue = findViewById(R.id.resistanceValue)
        colorBands      = findViewById(R.id.colorBands)
        toleranceText   = findViewById(R.id.toleranceText)
        zoomSeekBar     = findViewById(R.id.zoomSeekBar)
        zoomLabel       = findViewById(R.id.zoomLabel)
        btnZoomIn       = findViewById(R.id.btnZoomIn)
        btnZoomOut      = findViewById(R.id.btnZoomOut)
        chipGroupBands  = findViewById(R.id.chipGroupBands)

        zoomSeekBar.max      = ZOOM_STEPS
        zoomSeekBar.progress = 0
    }

    private fun setupListeners() {
        btnCapture.setOnClickListener {
            if (isProcessing) return@setOnClickListener
            if (isShowingOverlay) { switchToCamera(); return@setOnClickListener }
            captureAndProcess()
        }

        btnRetake.setOnClickListener { switchToCamera() }

        btnGame.setOnClickListener {
            startActivity(Intent(this, GameActivity::class.java))
        }

        flashButton.setOnClickListener { toggleFlash() }

        zoomSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                applyZoom(progressToZoom(progress))
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })

        btnZoomIn.setOnClickListener {
            val p = (zoomSeekBar.progress + 4).coerceAtMost(ZOOM_STEPS)
            zoomSeekBar.progress = p; applyZoom(progressToZoom(p))
        }
        btnZoomOut.setOnClickListener {
            val p = (zoomSeekBar.progress - 4).coerceAtLeast(0)
            zoomSeekBar.progress = p; applyZoom(progressToZoom(p))
        }
    }

    // ── Capture & Process ─────────────────────────────────────────────────────

    private fun captureAndProcess() {
        val frame = latestFrame
        if (frame == null || frame.empty() || frame.cols() <= 0 || frame.rows() <= 0) {
            Toast.makeText(this, "Kamera belum siap, coba lagi", Toast.LENGTH_SHORT).show()
            return
        }

        isProcessing         = true
        btnCapture.isEnabled = false
        btnCapture.text      = "⏳  Memproses..."

        // Clone di UI thread — hindari race condition dengan analyzer
        val frameCopy = try {
            frame.clone()
        } catch (e: Exception) {
            isProcessing = false
            btnCapture.isEnabled = true
            btnCapture.text = "📷  Ambil Gambar"
            Toast.makeText(this, "Gagal clone frame, coba lagi", Toast.LENGTH_SHORT).show()
            return
        }

        cameraExecutor.execute {
            val result = resistorProcessor.process(frameCopy)
            frameCopy.release()
            runOnUiThread {
                isProcessing         = false
                btnCapture.isEnabled = true

                // Tampilkan overlay debug
                result.debugBitmap?.let {
                    overlayImage.setImageBitmap(it)
                    switchToOverlay()
                }

                // Tampilkan hasil deteksi
                resultCard.visibility = View.VISIBLE
                activeBands.clear()
                activeBands.addAll(result.bands)
                renderBandChips()

                toleranceText.text = if (result.stepInfo.isNotEmpty())
                    "Pipeline: ${result.stepInfo.lines().firstOrNull() ?: ""}" else ""

                btnCapture.text = "📷  Ambil Ulang"
            }
        }
    }

    /**
     * Render chip tiap pita warna ke chipGroupBands.
     * Tiap chip bisa dihapus → recalculate nilai resistansi.
     */
    private fun renderBandChips() {
        chipGroupBands.removeAllViews()

        for ((index, band) in activeBands.withIndex()) {
            val chip = Chip(this).apply {
                text         = "${index + 1}. ${band.colorName}"
                isCloseIconVisible = true
                chipBackgroundColor = android.content.res.ColorStateList.valueOf(
                    bandColor(band.colorIdx)
                )
                setTextColor(bandTextColor(band.colorIdx))
                closeIconTint = android.content.res.ColorStateList.valueOf(
                    bandTextColor(band.colorIdx)
                )
                setOnCloseIconClickListener {
                    activeBands.remove(band)
                    renderBandChips()   // re-render setelah hapus
                }
            }
            chipGroupBands.addView(chip)
        }

        // Recalculate nilai dari activeBands yang tersisa
        recalculateResult()
    }

    /** Hitung ulang nilai resistansi dari activeBands saat ini */
    private fun recalculateResult() {
        val bands = activeBands
        colorBands.text = bands.joinToString(" - ") { it.colorName }

        if (bands.size < 3) {
            resistanceValue.text = if (bands.isEmpty()) "—"
            else "Butuh min. 3 pita (saat ini ${bands.size})"
            return
        }

        val multiplierMap = mapOf(
            0 to 1.0, 1 to 10.0, 2 to 100.0, 3 to 1_000.0,
            4 to 10_000.0, 5 to 100_000.0, 6 to 1_000_000.0,
            7 to 10_000_000.0, 8 to 100_000_000.0, 9 to 1_000_000_000.0,
            10 to 0.1, 11 to 0.01
        )
        val toleranceMap = mapOf(
            1 to "±1%", 2 to "±2%", 5 to "±0.5%", 6 to "±0.25%",
            7 to "±0.1%", 8 to "±0.05%", 10 to "±5%", 11 to "±10%"
        )

        val tens  = bands[0].colorIdx
        val units = bands[1].colorIdx
        val power = bands[2].colorIdx

        if (tens > 9 || units > 9) {
            resistanceValue.text = "Urutan pita tidak valid"
            return
        }

        val multiplier = multiplierMap[power] ?: run {
            resistanceValue.text = "Multiplier tidak dikenal"
            return
        }
        val value = (10 * tens + units).toDouble() * multiplier
        if (value <= 0 || value > 10_000_000_000.0) {
            resistanceValue.text = "Nilai di luar range"
            return
        }

        val valueStr = when {
            value >= 1_000_000.0 -> "${"%.2f".format(value / 1_000_000.0)} MΩ"
            value >= 1_000.0     -> "${"%.2f".format(value / 1_000.0)} KΩ"
            value >= 1.0         -> "${"%.1f".format(value)} Ω"
            else                 -> "${"%.2f".format(value)} Ω"
        }

        val tolStr = if (bands.size >= 4) toleranceMap[bands[3].colorIdx] ?: "" else ""
        resistanceValue.text = if (tolStr.isNotEmpty()) "$valueStr $tolStr" else valueStr
    }

    /** Warna background chip sesuai warna pita resistor */
    private fun bandColor(colorIdx: Int): Int = when (colorIdx) {
        0  -> android.graphics.Color.parseColor("#222222")  // Hitam
        1  -> android.graphics.Color.parseColor("#8B4513")  // Coklat
        2  -> android.graphics.Color.parseColor("#CC2200")  // Merah
        3  -> android.graphics.Color.parseColor("#FF6600")  // Oranye
        4  -> android.graphics.Color.parseColor("#FFDD00")  // Kuning
        5  -> android.graphics.Color.parseColor("#007700")  // Hijau
        6  -> android.graphics.Color.parseColor("#0033CC")  // Biru
        7  -> android.graphics.Color.parseColor("#7700AA")  // Ungu
        8  -> android.graphics.Color.parseColor("#888888")  // Abu
        9  -> android.graphics.Color.parseColor("#EEEEEE")  // Putih
        10 -> android.graphics.Color.parseColor("#C8A000")  // Emas
        11 -> android.graphics.Color.parseColor("#AAAAAA")  // Perak
        else -> android.graphics.Color.parseColor("#444444")
    }

    /** Warna teks chip — hitam untuk warna terang, putih untuk gelap */
    private fun bandTextColor(colorIdx: Int): Int =
        if (colorIdx in listOf(4, 9, 10, 11))
            android.graphics.Color.BLACK
        else android.graphics.Color.WHITE

    private fun switchToOverlay() {
        isShowingOverlay        = true
        previewView.visibility  = View.GONE
        overlayImage.visibility = View.VISIBLE
        btnRetake.visibility    = View.VISIBLE
        btnCapture.text         = "📷  Ambil Ulang"
    }

    private fun switchToCamera() {
        isShowingOverlay        = false
        previewView.visibility  = View.VISIBLE
        overlayImage.visibility = View.GONE
        btnRetake.visibility    = View.GONE
        btnCapture.text         = "📷  Ambil Gambar"
        resultCard.visibility   = View.GONE
        activeBands.clear()
        chipGroupBands.removeAllViews()
    }

    // ── Camera ────────────────────────────────────────────────────────────────

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()

            val preview = Preview.Builder().build()
                .also { it.setSurfaceProvider(previewView.surfaceProvider) }

            val imageAnalyzer = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
                .build()
                .also { analysis ->
                    analysis.setAnalyzer(cameraExecutor) { imageProxy ->
                        if (!isProcessing) {
                            val mat = imageProxyToMat(imageProxy)
                            val old = latestFrame
                            latestFrame = mat
                            old?.release()
                        }
                        imageProxy.close()
                    }
                }

            try {
                cameraProvider.unbindAll()
                camera = cameraProvider.bindToLifecycle(
                    this, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageAnalyzer
                )
                camera?.cameraInfo?.let { info ->
                    flashButton.isEnabled = info.hasFlashUnit()
                    if (!info.hasFlashUnit()) flashButton.alpha = 0.5f
                }
                applyZoom(currentZoom)
            } catch (e: Exception) {
                Log.e(TAG, "Camera binding failed", e)
            }
        }, ContextCompat.getMainExecutor(this))
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private fun progressToZoom(progress: Int) =
        ZOOM_MIN + progress.toFloat() / ZOOM_STEPS * (ZOOM_MAX - ZOOM_MIN)

    private fun applyZoom(ratio: Float) {
        currentZoom = ratio.coerceIn(ZOOM_MIN, ZOOM_MAX)
        camera?.cameraControl?.setZoomRatio(currentZoom)
        zoomLabel.text = "Zoom: ${"%.1f".format(currentZoom)}×"
    }

    private fun toggleFlash() {
        isFlashOn = !isFlashOn
        camera?.cameraControl?.enableTorch(isFlashOn)
        flashButton.setImageResource(
            if (isFlashOn) android.R.drawable.ic_menu_day
            else android.R.drawable.ic_menu_mylocation
        )
        Toast.makeText(this, if (isFlashOn) "Flash ON" else "Flash OFF", Toast.LENGTH_SHORT).show()
    }

    private fun imageProxyToMat(imageProxy: ImageProxy): Mat {
        val width  = imageProxy.width
        val height = imageProxy.height
        val yPlane = imageProxy.planes[0]
        val uPlane = imageProxy.planes[1]
        val vPlane = imageProxy.planes[2]
        val yRowStride    = yPlane.rowStride
        val uvRowStride   = uPlane.rowStride
        val uvPixelStride = uPlane.pixelStride
        val nv21 = ByteArray(width * height * 3 / 2)
        val yBuf = yPlane.buffer
        for (row in 0 until height) {
            yBuf.position(row * yRowStride)
            yBuf.get(nv21, row * width, width)
        }
        val uBuf = uPlane.buffer
        val vBuf = vPlane.buffer
        var offset = width * height
        for (row in 0 until height / 2) {
            for (col in 0 until width / 2) {
                val uvIdx = row * uvRowStride + col * uvPixelStride
                vBuf.position(uvIdx); nv21[offset++] = vBuf.get()
                uBuf.position(uvIdx); nv21[offset++] = uBuf.get()
            }
        }
        val yuvMat = org.opencv.core.Mat(height + height / 2, width, org.opencv.core.CvType.CV_8UC1)
        yuvMat.put(0, 0, nv21)
        val rgbaMat = org.opencv.core.Mat()
        org.opencv.imgproc.Imgproc.cvtColor(yuvMat, rgbaMat, org.opencv.imgproc.Imgproc.COLOR_YUV2RGBA_NV21)
        yuvMat.release()
        return rgbaMat
    }

    private fun allPermissionsGranted() =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == CAMERA_PERMISSION_REQUEST) {
            if (allPermissionsGranted()) { showInstructionsIfNeeded(); startCamera() }
            else { Toast.makeText(this, "Izin kamera diperlukan", Toast.LENGTH_SHORT).show(); finish() }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        cameraExecutor.shutdown()
        latestFrame?.release()
        latestFrame = null
    }

    private fun showInstructionsIfNeeded() {
            AlertDialog.Builder(this)
                .setTitle("Cara Penggunaan")
                .setMessage(
                    "1. Letakkan resistor HORIZONTAL di latar terang\n" +
                            "2. Pastikan kedua kawat (kaki) resistor terlihat\n" +
                            "3. Zoom secukupnya agar kawat jelas terlihat\n" +
                            "4. Tekan 📷 Ambil Gambar\n\n" +
                            "Debug overlay:\n" +
                            "• Garis biru  = kawat kiri\n" +
                            "• Garis merah = kawat kanan\n" +
                            "• Kotak hijau = badan resistor\n" +
                            "• Garis kuning = pita warna yang terdeteksi"
                )
                .setNeutralButton("Mengerti") { d, _ -> d.dismiss() }
                .show()
    }
}