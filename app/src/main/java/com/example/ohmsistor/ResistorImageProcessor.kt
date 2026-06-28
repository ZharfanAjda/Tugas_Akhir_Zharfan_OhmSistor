package com.example.ohmsistor

import android.graphics.Bitmap
import android.util.Log
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.imgproc.Imgproc
import kotlin.math.*

/**
 * Pipeline deteksi resistor berbasis kawat (lead detection):
 *
 *  RGBA frame
 *    ↓
 *  1. Grayscale → bilateralFilter (kurangi noise, pertahankan edge)
 *    ↓
 *  2. Canny edge detection
 *    ↓
 *  3. HoughLinesP → deteksi semua garis lurus
 *    ↓
 *  4. Filter garis panjang & hampir horizontal → kandidat kawat
 *    ↓
 *  5. Cluster garis → dua kawat utama (kiri & kanan)
 *    ↓
 *  6. ROI = area di antara dua kawat = badan resistor pasti
 *    ↓
 *  7. Crop & rotate ROI agar horizontal
 *    ↓
 *  8. Proyeksi vertikal per kolom → histogram warna dominan
 *    ↓
 *  9. Peak clustering → urutan pita warna
 *    ↓
 * 10. Hitung nilai resistansi
 */
class ResistorImageProcessor {

    companion object {
        private const val TAG = "ResistorProcessor"

        // ── Parameter HoughLinesP ─────────────────────────────────────────
        private const val HOUGH_RHO         = 1.0
        private const val HOUGH_THETA       = Math.PI / 180.0
        private const val HOUGH_THRESHOLD   = 50
        private const val HOUGH_MIN_LINE    = 80.0   // panjang minimum kawat (px)
        private const val HOUGH_MAX_GAP     = 20.0   // gap maksimum dalam satu garis

        // Kawat resistor hampir horizontal: sudut max dari horizontal
        private const val MAX_ANGLE_DEG     = 20.0

        // ── HSV range tiap warna pita ─────────────────────────────────────
        data class ColorDef(
            val name  : String,
            val value : Int,        // nilai desimal (0-11)
            val lower : Scalar,
            val upper : Scalar,
            val lower2: Scalar? = null,
            val upper2: Scalar? = null
        )

        val COLOR_DEFS = listOf(
            // Hitam: V sangat gelap — tidak diubah
            ColorDef("Hitam",  0, Scalar(0.0,   0.0,   0.0),   Scalar(180.0, 255.0,  50.0)),

            // Coklat: H max diturunkan 22→13 agar tidak overlap Emas (H=14-28)
            // S & V tidak diubah dari kode lama
            ColorDef("Coklat", 1, Scalar(5.0,   80.0,  30.0),  Scalar(13.0,  255.0, 150.0)),

            // Merah: tidak diubah
            ColorDef("Merah",  2, Scalar(0.0,   80.0,  80.0),  Scalar(4.0,   255.0, 255.0),
                Scalar(168.0, 80.0,  80.0),  Scalar(180.0, 255.0, 255.0)),

            // Oranye: tidak diubah
            ColorDef("Oranye", 3, Scalar(9.0,  120.0, 100.0),  Scalar(18.0,  255.0, 255.0)),

            // Kuning: tidak diubah
            ColorDef("Kuning", 4, Scalar(22.0, 120.0, 150.0),  Scalar(35.0,  255.0, 255.0)),

            // Hijau: tidak diubah
            ColorDef("Hijau",  5, Scalar(36.0,  40.0,  30.0),  Scalar(90.0,  255.0, 220.0)),

            // Biru: tidak diubah
            ColorDef("Biru",   6, Scalar(86.0,  60.0,  40.0),  Scalar(130.0, 255.0, 220.0)),

            // Ungu: tidak diubah
            ColorDef("Ungu",   7, Scalar(125.0, 40.0,  40.0),  Scalar(160.0, 255.0, 220.0)),

            // Abu: tidak diubah
            ColorDef("Abu",    8, Scalar(0.0,   0.0,   50.0),  Scalar(180.0,  40.0, 130.0)),

            // Putih: tidak diubah
            ColorDef("Putih",  9, Scalar(0.0,   0.0,  220.0),  Scalar(180.0,  25.0, 255.0)),

            // Emas: H min dinaikkan 15→14 agar ada gap dengan Coklat (H max=13)
            // S & V tidak diubah dari kode lama
            ColorDef("Emas",  10, Scalar(14.0, 100.0, 100.0),  Scalar(28.0,  255.0, 255.0)),

            // Perak: tidak diubah
            ColorDef("Perak", 11, Scalar(0.0,   0.0,  160.0),  Scalar(180.0,  40.0, 219.0))
        )

        private val MULTIPLIER = mapOf(
            0 to 1.0, 1 to 10.0, 2 to 100.0, 3 to 1_000.0,
            4 to 10_000.0, 5 to 100_000.0, 6 to 1_000_000.0,
            7 to 10_000_000.0, 8 to 100_000_000.0, 9 to 1_000_000_000.0,
            10 to 0.1, 11 to 0.01
        )

        private val TOLERANCE = mapOf(
            1 to "±1%", 2 to "±2%", 5 to "±0.5%", 6 to "±0.25%",
            7 to "±0.1%", 8 to "±0.05%", 10 to "±5%", 11 to "±10%"
        )
    }

    // ── Data classes di level class ───────────────────────────────────────────

    data class WireLine(
        val x1: Int, val y1: Int,
        val x2: Int, val y2: Int
    ) {
        val midX get() = (x1 + x2) / 2
        val midY get() = (y1 + y2) / 2
        val length get() = sqrt(((x2-x1).toDouble().pow(2) + (y2-y1).toDouble().pow(2)))
        val angleDeg get() = Math.toDegrees(atan2((y2-y1).toDouble(), (x2-x1).toDouble())).absoluteValue
    }

    data class ColResult(val colorIdx: Int, val score: Int)

    data class BandInfo(
        val colorIdx  : Int,
        val colorName : String,
        val centerX   : Int,
        val bandWidth : Int,
        val confidence: Int    // jumlah pixel match
    )

    data class ProcessResult(
        val valueString : String,
        val bands       : List<BandInfo>,
        val debugBitmap : Bitmap?,
        val colorDesc   : String = "",
        val stepInfo    : String = ""   // info debug pipeline
    )

    // ── Entry point ───────────────────────────────────────────────────────────

    fun process(inputMat: Mat): ProcessResult {
        // Guard: Mat harus valid sebelum apapun dilakukan
        if (inputMat.empty() || inputMat.cols() <= 0 || inputMat.rows() <= 0) {
            return ProcessResult(
                "Frame tidak valid — coba ambil gambar lagi",
                emptyList(), null
            )
        }

        val debugMat = inputMat.clone()
        val stepLog  = StringBuilder()

        return try {
            // Step 1 — preprocessing
            val grayMat      = Mat()
            val filteredMat  = Mat()
            Imgproc.cvtColor(inputMat, grayMat, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.bilateralFilter(grayMat, filteredMat, 9, 75.0, 75.0)
            grayMat.release()

            // Step 2 — Canny edge
            val edges = Mat()
            Imgproc.Canny(filteredMat, edges, 50.0, 150.0)
            filteredMat.release()

            // Step 3 — HoughLinesP
            val lines = Mat()
            Imgproc.HoughLinesP(
                edges, lines,
                HOUGH_RHO, HOUGH_THETA, HOUGH_THRESHOLD,
                HOUGH_MIN_LINE, HOUGH_MAX_GAP
            )
            edges.release()

            stepLog.appendLine("Garis Hough ditemukan: ${lines.rows()}")

            // Step 4 — filter garis kawat (panjang & hampir horizontal)
            val wireLines = filterWireLines(lines, inputMat.cols(), inputMat.rows())
            lines.release()

            stepLog.appendLine("Kandidat kawat: ${wireLines.size}")

            if (wireLines.size < 2) {
                drawDebugLines(debugMat, wireLines, null, null)
                val bmp = matToBitmap(debugMat)
                debugMat.release()
                return ProcessResult(
                    "Kawat resistor tidak terdeteksi.\n" +
                            "Tips: pastikan resistor horizontal & kawat terlihat jelas.\n" +
                            stepLog.toString(),
                    emptyList(), bmp, stepInfo = stepLog.toString()
                )
            }

            // Step 5 — cluster → dua kawat utama
            val (wireLeft, wireRight) = findTwoMainWires(wireLines)
                ?: run {
                    drawDebugLines(debugMat, wireLines, null, null)
                    val bmp = matToBitmap(debugMat)
                    debugMat.release()
                    return ProcessResult(
                        "Tidak bisa memisahkan dua kawat.\n${stepLog}",
                        emptyList(), bmp, stepInfo = stepLog.toString()
                    )
                }

            stepLog.appendLine("Kawat kiri X=${wireLeft.midX}, kanan X=${wireRight.midX}")

            // Step 6 — ROI antara dua kawat
            val roiRect = buildROIFromWires(wireLeft, wireRight, inputMat.cols(), inputMat.rows())
            stepLog.appendLine("ROI: x=${roiRect.x} y=${roiRect.y} w=${roiRect.width} h=${roiRect.height}")

            if (roiRect.width < 10 || roiRect.height < 5) {
                drawDebugLines(debugMat, wireLines, wireLeft, wireRight)
                val bmp = matToBitmap(debugMat)
                debugMat.release()
                return ProcessResult(
                    "ROI terlalu kecil — dekatkan kamera ke resistor.\n${stepLog}",
                    emptyList(), bmp, stepInfo = stepLog.toString()
                )
            }

            // Step 7 — crop & (opsional) rotate ROI
            val bgrMat = Mat()
            Imgproc.cvtColor(inputMat, bgrMat, Imgproc.COLOR_RGBA2BGR)
            val hsvMat = Mat()
            Imgproc.cvtColor(bgrMat, hsvMat, Imgproc.COLOR_BGR2HSV)
            bgrMat.release()

            val roiHsv = hsvMat.submat(roiRect)

            // Step 8-9 — scan pita
            val bands = scanBands(roiHsv, roiRect)
            roiHsv.release()
            hsvMat.release()

            stepLog.appendLine("Pita terdeteksi: ${bands.size} (${bands.joinToString("-") { it.colorName }})")

            // Step 10 — bangun hasil
            val (valueStr, colorDesc) = buildResultString(bands)

            // Overlay debug
            drawDebugLines(debugMat, wireLines, wireLeft, wireRight)
            drawROIAndBands(debugMat, roiRect, bands)

            val bmp = matToBitmap(debugMat)
            debugMat.release()

            ProcessResult(valueStr, bands, bmp, colorDesc, stepLog.toString())

        } catch (e: Exception) {
            Log.e(TAG, "process() error", e)
            val bmp = safeMatToBitmap(debugMat)
            debugMat.release()
            ProcessResult("Error: ${e.message}", emptyList(), bmp,
                stepInfo = stepLog.toString())
        }
    }

    // ── Step 4: Filter garis kawat ────────────────────────────────────────────

    private fun filterWireLines(lines: Mat, imgW: Int, imgH: Int): List<WireLine> {
        val result    = mutableListOf<WireLine>()
        val minLength = imgW * 0.15   // kawat min 15% lebar frame

        for (i in 0 until lines.rows()) {
            val data = lines.get(i, 0) ?: continue
            val wire = WireLine(
                data[0].toInt(), data[1].toInt(),
                data[2].toInt(), data[3].toInt()
            )
            // Kawat resistor: panjang cukup & hampir horizontal
            if (wire.length >= minLength && wire.angleDeg <= MAX_ANGLE_DEG) {
                result.add(wire)
            }
        }
        return result
    }

    // ── Step 5: Temukan dua kawat utama ──────────────────────────────────────

    /**
     * Cluster semua wire line berdasarkan posisi X tengah.
     * Dua cluster terbesar/terpanjang = kawat kiri & kawat kanan.
     */
    private fun findTwoMainWires(wires: List<WireLine>): Pair<WireLine, WireLine>? {
        if (wires.size < 2) return null

        // Cluster by X midpoint dengan threshold 15% lebar rata-rata
        val CLUSTER_GAP = 50   // px — garis dalam 50px dianggap satu kawat

        // Sort by X midpoint
        val sorted = wires.sortedBy { it.midX }

        // Simple greedy clustering
        data class Cluster(val members: MutableList<WireLine>)
        val clusters = mutableListOf<Cluster>()

        for (wire in sorted) {
            val existing = clusters.lastOrNull()
            if (existing != null && abs(wire.midX - existing.members.last().midX) < CLUSTER_GAP) {
                existing.members.add(wire)
            } else {
                clusters.add(Cluster(mutableListOf(wire)))
            }
        }

        if (clusters.size < 2) return null

        // Ambil representasi tiap cluster: garis terpanjang
        fun Cluster.representative() = members.maxByOrNull { it.length }!!

        // Urutkan cluster by X, ambil paling kiri & paling kanan
        val sortedClusters = clusters.sortedBy { it.representative().midX }
        val left  = sortedClusters.first().representative()
        val right = sortedClusters.last().representative()

        return if (left.midX < right.midX) Pair(left, right) else Pair(right, left)
    }

    // ── Step 6: Bangun ROI ────────────────────────────────────────────────────

    private fun buildROIFromWires(
        left: WireLine, right: WireLine,
        imgW: Int, imgH: Int
    ): Rect {
        val xStart = left.midX.coerceAtLeast(0)
        val xEnd   = right.midX.coerceAtMost(imgW)

        // Y: ambil rentang Y dari kedua kawat dengan sedikit margin
        val yMin   = minOf(left.y1, left.y2, right.y1, right.y2)
        val yMax   = maxOf(left.y1, left.y2, right.y1, right.y2)
        val margin = ((yMax - yMin) * 0.3 + 10).toInt()

        val yStart = (yMin - margin).coerceAtLeast(0)
        val yEnd   = (yMax + margin).coerceAtMost(imgH)

        return Rect(xStart, yStart, (xEnd - xStart).coerceAtLeast(1), (yEnd - yStart).coerceAtLeast(1))
    }

    // ── Step 8-9: Scan pita warna ─────────────────────────────────────────────

    // Warna badan resistor (krem/beige/abu muda) — di-exclude dari scan pita
    private val BODY_EXCL_L1 = Scalar(0.0,   0.0,  160.0)
    private val BODY_EXCL_U1 = Scalar(35.0,  80.0, 255.0)
    private val BODY_EXCL_L2 = Scalar(0.0,   0.0,  130.0)
    private val BODY_EXCL_U2 = Scalar(180.0, 35.0, 200.0)

    private fun scanBands(roiHsv: Mat, roiRect: Rect): List<BandInfo> {
        val roiW = roiHsv.cols()
        val roiH = roiHsv.rows()

        // ── Buat notBodyMask: piksel yang BUKAN badan resistor ────────────
        // Piksel badan (krem/abu) akan di-exclude dari semua color mask
        val bm1 = Mat(); val bm2 = Mat(); val bodyMask = Mat()
        Core.inRange(roiHsv, BODY_EXCL_L1, BODY_EXCL_U1, bm1)
        Core.inRange(roiHsv, BODY_EXCL_L2, BODY_EXCL_U2, bm2)
        Core.bitwise_or(bm1, bm2, bodyMask)
        bm1.release(); bm2.release()
        val notBodyMask = Mat()
        Core.bitwise_not(bodyMask, notBodyMask)
        bodyMask.release()

        // ── Buat mask tiap warna, AND dengan notBodyMask ──────────────────
        val colorMasks: List<Pair<Int, Mat>> = COLOR_DEFS.mapIndexed { idx, def ->
            val m = Mat()
            Core.inRange(roiHsv, def.lower, def.upper, m)
            if (def.lower2 != null && def.upper2 != null) {
                val m2 = Mat()
                Core.inRange(roiHsv, def.lower2, def.upper2, m2)
                Core.bitwise_or(m, m2, m)
                m2.release()
            }
            // Hapus piksel badan dari mask warna ini
            Core.bitwise_and(m, notBodyMask, m)
            idx to m
        }
        notBodyMask.release()

        // ── Untuk tiap kolom: warna pita dominan ──────────────────────────
        val colResults = Array<ColResult?>(roiW) { null }
        // Naikkan threshold ke 25% agar noise tidak dihitung sebagai pita
        val MIN_PIXEL_RATIO = 0.25

        for (col in 0 until roiW) {
            var bestIdx   = -1
            var bestScore = 0
            for ((idx, mask) in colorMasks) {
                var count = 0
                for (row in 0 until roiH) {
                    val px = mask.get(row, col)
                    if (px != null && px[0] > 128.0) count++
                }
                if (count.toDouble() / roiH > MIN_PIXEL_RATIO && count > bestScore) {
                    bestScore = count
                    bestIdx   = idx
                }
            }
            if (bestIdx >= 0) colResults[col] = ColResult(bestIdx, bestScore)
        }

        colorMasks.forEach { it.second.release() }

        return clusterColumns(colResults, roiW, roiRect)
    }

    private fun clusterColumns(
        colResults : Array<ColResult?>,
        roiW       : Int,
        roiRect    : Rect
    ): List<BandInfo> {
        val bands        = mutableListOf<BandInfo>()
        var clusterStart = -1
        var clusterColor = -1
        var clusterScore = 0
        var clusterCount = 0
        val GAP_TOLERANCE = 5

        fun flushCluster(end: Int) {
            if (clusterStart < 0 || clusterColor < 0) return
            val width = end - clusterStart
            if (width >= 3) {
                bands.add(BandInfo(
                    colorIdx   = clusterColor,
                    colorName  = COLOR_DEFS[clusterColor].name,
                    centerX    = roiRect.x + clusterStart + width / 2,
                    bandWidth  = width,
                    confidence = if (clusterCount > 0) clusterScore / clusterCount else 0
                ))
            }
        }

        var gapCount = 0
        for (col in 0 until roiW) {
            val res = colResults[col]
            if (res == null) {
                gapCount++
                if (gapCount > GAP_TOLERANCE) {
                    flushCluster(col - gapCount)
                    clusterStart = -1; clusterColor = -1
                    clusterScore = 0;  clusterCount = 0
                    gapCount     = 0
                }
                continue
            }
            gapCount = 0
            if (res.colorIdx == clusterColor) {
                clusterScore += res.score
                clusterCount++
            } else {
                flushCluster(col)
                clusterStart = col; clusterColor = res.colorIdx
                clusterScore = res.score; clusterCount = 1
            }
        }
        flushCluster(roiW)

        return bands.sortedBy { it.centerX }
    }

    // ── Step 10: Bangun hasil ─────────────────────────────────────────────────

    private fun buildResultString(bands: List<BandInfo>): Pair<String, String> {
        if (bands.size < 3) return Pair(
            "Hanya ${bands.size} pita terdeteksi (butuh min. 3)",
            bands.joinToString("-") { it.colorName }
        )

        val colorDesc = bands.joinToString("-") { it.colorName }
        val tens  = bands[0].colorIdx
        val units = bands[1].colorIdx
        val power = bands[2].colorIdx

        if (tens > 9 || units > 9) return Pair(
            "Urutan pita tidak valid\n($colorDesc)", colorDesc
        )

        val multiplier = MULTIPLIER[power]
            ?: return Pair("Multiplier tidak dikenal", colorDesc)

        val value = (10 * tens + units).toDouble() * multiplier
        if (value <= 0 || value > 10_000_000_000.0) return Pair(
            "Nilai di luar range ($colorDesc)", colorDesc
        )

        val valueStr = when {
            value >= 1_000_000.0 -> "${"%.2f".format(value / 1_000_000.0)} MΩ"
            value >= 1_000.0     -> "${"%.2f".format(value / 1_000.0)} KΩ"
            value >= 1.0         -> "${"%.1f".format(value)} Ω"
            else                 -> "${"%.2f".format(value)} Ω"
        }

        val tolStr = if (bands.size >= 4) TOLERANCE[bands[3].colorIdx] ?: "" else ""
        return Pair(
            if (tolStr.isNotEmpty()) "$valueStr $tolStr" else valueStr,
            colorDesc
        )
    }

    // ── Debug overlay ─────────────────────────────────────────────────────────

    private fun drawDebugLines(
        mat: Mat,
        allWires : List<WireLine>,
        leftWire : WireLine?,
        rightWire: WireLine?
    ) {
        // Semua garis Hough = abu-abu tipis
        for (w in allWires) {
            Imgproc.line(mat,
                Point(w.x1.toDouble(), w.y1.toDouble()),
                Point(w.x2.toDouble(), w.y2.toDouble()),
                Scalar(180.0, 180.0, 180.0, 255.0), 1)
        }
        // Kawat kiri = biru, kanan = merah
        leftWire?.let {
            Imgproc.line(mat, Point(it.x1.toDouble(), it.y1.toDouble()),
                Point(it.x2.toDouble(), it.y2.toDouble()),
                Scalar(255.0, 0.0, 0.0, 255.0), 3)
            Imgproc.putText(mat, "Kawat L",
                Point(it.midX.toDouble(), it.midY - 10.0),
                Imgproc.FONT_HERSHEY_SIMPLEX, 0.5,
                Scalar(255.0, 0.0, 0.0, 255.0), 2)
        }
        rightWire?.let {
            Imgproc.line(mat, Point(it.x1.toDouble(), it.y1.toDouble()),
                Point(it.x2.toDouble(), it.y2.toDouble()),
                Scalar(0.0, 0.0, 255.0, 255.0), 3)
            Imgproc.putText(mat, "Kawat R",
                Point(it.midX.toDouble(), it.midY - 10.0),
                Imgproc.FONT_HERSHEY_SIMPLEX, 0.5,
                Scalar(0.0, 0.0, 255.0, 255.0), 2)
        }
    }

    private fun drawROIAndBands(mat: Mat, roiRect: Rect, bands: List<BandInfo>) {
        // Kotak hijau = ROI badan resistor
        Imgproc.rectangle(mat,
            Point(roiRect.x.toDouble(), roiRect.y.toDouble()),
            Point((roiRect.x + roiRect.width).toDouble(), (roiRect.y + roiRect.height).toDouble()),
            Scalar(0.0, 255.0, 0.0, 255.0), 2)

        // Garis kuning + label per pita
        for ((i, band) in bands.withIndex()) {
            val x = band.centerX.toDouble()
            Imgproc.line(mat,
                Point(x, roiRect.y.toDouble()),
                Point(x, (roiRect.y + roiRect.height).toDouble()),
                Scalar(0.0, 255.0, 255.0, 255.0), 2)
            Imgproc.putText(mat, "${i + 1}:${band.colorName}",
                Point(x - 8.0, (roiRect.y - 6).toDouble()),
                Imgproc.FONT_HERSHEY_SIMPLEX, 0.38,
                Scalar(0.0, 255.0, 255.0, 255.0), 1)
        }
    }

    private fun matToBitmap(mat: Mat): Bitmap {
        val bmp = Bitmap.createBitmap(mat.cols(), mat.rows(), Bitmap.Config.ARGB_8888)
        Utils.matToBitmap(mat, bmp)
        return bmp
    }

    /** Versi aman — kembalikan null jika Mat kosong/invalid */
    private fun safeMatToBitmap(mat: Mat): Bitmap? {
        if (mat.empty() || mat.cols() <= 0 || mat.rows() <= 0) return null
        return try { matToBitmap(mat) } catch (e: Exception) { null }
    }
}