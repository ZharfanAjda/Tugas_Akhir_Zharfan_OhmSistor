package com.example.ohmsistor

import android.animation.ObjectAnimator
import android.graphics.Color
import android.os.Bundle
import android.os.CountDownTimer
import android.view.View
import android.view.animation.BounceInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.cardview.widget.CardView
import kotlin.random.Random

// ── Tambahan untuk auto save ──────────────────────────────────────────────────
import android.content.Context
import android.content.SharedPreferences
// ── Tambahan untuk dialog naik level ─────────────────────────────────────────
import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.view.LayoutInflater
import android.view.WindowManager
// ── Tambahan untuk sound effects ─────────────────────────────────────────────
import android.media.AudioAttributes
import android.media.SoundPool
// ─────────────────────────────────────────────────────────────────────────────

class GameActivity : AppCompatActivity() {

    private lateinit var txtLevel: TextView
    private lateinit var txtScore: TextView
    private lateinit var txtTimer: TextView
    private lateinit var txtRequest: TextView
    private lateinit var txtResult: TextView
    private lateinit var txtStreak: TextView
    private lateinit var txtHint: TextView
    private lateinit var spinnerBand1: Spinner
    private lateinit var spinnerBand2: Spinner
    private lateinit var spinnerMultiplier: Spinner
    private lateinit var btnCheck: Button
    private lateinit var btnNext: Button
    private lateinit var btnTutor: Button          // ── tombol tabel warna
    private lateinit var cardResult: CardView
    private lateinit var cardQuestion: CardView
    private lateinit var progressTimer: ProgressBar
    private lateinit var band1Preview: View
    private lateinit var band2Preview: View
    private lateinit var band3Preview: View

    private var score = 0
    private var streak = 0
    private var level = 1
    private var targetValue = 0
    private var correctD1 = 0
    private var correctD2 = 0
    private var correctMul = 0
    private var timeLeft = 30
    private var countDownTimer: CountDownTimer? = null

    // ── Auto save: SharedPreferences ─────────────────────────────────────────
    private lateinit var prefs: SharedPreferences

    // ── Sound effects ─────────────────────────────────────────────────────────
    private lateinit var soundPool: SoundPool
    private var soundCorrect = 0
    private var soundWrong   = 0
    private var soundLevelUp = 0
    // ─────────────────────────────────────────────────────────────────────────

    companion object {
        private const val PREFS_NAME  = "game_save"
        private const val KEY_SCORE   = "score"
        private const val KEY_LEVEL   = "level"
        private const val KEY_STREAK  = "streak"
        private const val KEY_BEST    = "best_score"
    }
    // ─────────────────────────────────────────────────────────────────────────

    private val bandColors = listOf(
        Color.rgb(20,  20,  20),
        Color.rgb(139, 90,  43),
        Color.rgb(220, 50,  50),
        Color.rgb(255, 140,  0),
        Color.rgb(255, 220,  0),
        Color.rgb(34,  160, 34),
        Color.rgb(30,  100, 200),
        Color.rgb(148,   0, 211),
        Color.rgb(150, 150, 150),
        Color.rgb(230, 230, 230)
    )

    private val colorNames = listOf(
        "Hitam","Coklat","Merah","Oranye","Kuning",
        "Hijau","Biru","Ungu","Abu-abu","Putih"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_game)

        // ── Muat simpanan sebelum initViews ──────────────────────────────────
        prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        loadGame()
        // ─────────────────────────────────────────────────────────────────────

        // ── Inisialisasi SoundPool ────────────────────────────────────────────
        soundPool = SoundPool.Builder()
            .setMaxStreams(3)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            ).build()
        soundCorrect = soundPool.load(this, R.raw.sound_correct, 1)
        soundWrong   = soundPool.load(this, R.raw.sound_wrong,   1)
        soundLevelUp = soundPool.load(this, R.raw.sound_levelup, 1)
        // ─────────────────────────────────────────────────────────────────────

        initViews()
        setupSpinners()
        generateQuestion()
    }

    private fun initViews() {
        txtLevel          = findViewById(R.id.txtLevel)
        txtScore          = findViewById(R.id.txtScore)
        txtTimer          = findViewById(R.id.txtTimer)
        txtRequest        = findViewById(R.id.txtRequest)
        txtResult         = findViewById(R.id.txtResult)
        txtStreak         = findViewById(R.id.txtStreak)
        txtHint           = findViewById(R.id.txtHint)
        spinnerBand1      = findViewById(R.id.spinnerBand1)
        spinnerBand2      = findViewById(R.id.spinnerBand2)
        spinnerMultiplier = findViewById(R.id.spinnerMultiplier)
        btnCheck          = findViewById(R.id.btnCheck)
        btnNext           = findViewById(R.id.btnNext)
        btnTutor          = findViewById(R.id.btnTutor)   // ── tabel warna
        cardResult        = findViewById(R.id.cardResult)
        cardQuestion      = findViewById(R.id.cardQuestion)
        progressTimer     = findViewById(R.id.progressTimer)
        band1Preview      = findViewById(R.id.band1Preview)
        band2Preview      = findViewById(R.id.band2Preview)
        band3Preview      = findViewById(R.id.band3Preview)

        btnCheck.setOnClickListener { checkAnswer() }
        btnNext.setOnClickListener {
            cardResult.visibility = View.GONE
            btnCheck.visibility   = View.VISIBLE
            btnNext.visibility    = View.GONE
            generateQuestion()
        }
        btnTutor.setOnClickListener { showTutorDialog() }  // ── tabel warna
    }

    private fun setupSpinners() {
        val adapter = ColorSpinnerAdapter(this, colorNames, bandColors)
        spinnerBand1.adapter      = adapter
        spinnerBand2.adapter      = adapter
        spinnerMultiplier.adapter = adapter
        val listener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) = updatePreviews()
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        spinnerBand1.onItemSelectedListener      = listener
        spinnerBand2.onItemSelectedListener      = listener
        spinnerMultiplier.onItemSelectedListener = listener
    }

    private fun updatePreviews() {
        band1Preview.setBackgroundColor(bandColors[spinnerBand1.selectedItemPosition])
        band2Preview.setBackgroundColor(bandColors[spinnerBand2.selectedItemPosition])
        band3Preview.setBackgroundColor(bandColors[spinnerMultiplier.selectedItemPosition])
    }

    private fun generateQuestion() {
        val d1  = Random.nextInt(1, 9)
        val d2  = Random.nextInt(0, 9)
        val mul = when {
            level <= 2 -> Random.nextInt(0, 3)
            level <= 4 -> Random.nextInt(0, 5)
            else       -> Random.nextInt(0, 7)
        }
        correctD1 = d1; correctD2 = d2; correctMul = mul
        targetValue = ((d1 * 10) + d2) * Math.pow(10.0, mul.toDouble()).toInt()

        txtRequest.text = when {
            targetValue >= 1_000_000 -> "${"%.1f".format(targetValue/1_000_000.0)} MΩ"
            targetValue >= 1_000     -> "${"%.1f".format(targetValue/1_000.0)} KΩ"
            else                     -> "$targetValue Ω"
        }
        txtHint.text = "💡 Pilih 3 gelang warna yang tepat"

        cardQuestion.alpha = 0f
        cardQuestion.translationY = 80f
        cardQuestion.animate().alpha(1f).translationY(0f).setDuration(400)
            .setInterpolator(OvershootInterpolator(1.2f)).start()

        startTimer()
        updateStatusBar()
    }

    private fun startTimer() {
        countDownTimer?.cancel()
        timeLeft = when { level <= 2 -> 30; level <= 4 -> 20; else -> 15 }
        progressTimer.max = timeLeft
        progressTimer.progress = timeLeft

        countDownTimer = object : CountDownTimer((timeLeft * 1000).toLong(), 1000) {
            override fun onTick(ms: Long) {
                timeLeft = (ms / 1000).toInt()
                txtTimer.text = "$timeLeft"
                progressTimer.progress = timeLeft
                val (tColor, pColor) = when {
                    timeLeft <= 5  -> Color.RED    to Color.RED
                    timeLeft <= 10 -> Color.YELLOW to Color.YELLOW
                    else           -> Color.WHITE  to Color.parseColor("#4CAF50")
                }
                txtTimer.setTextColor(tColor)
                progressTimer.progressTintList =
                    android.content.res.ColorStateList.valueOf(pColor)
            }
            override fun onFinish() { txtTimer.text = "0"; showResult(false, true) }
        }.start()
    }

    private fun checkAnswer() {
        countDownTimer?.cancel()
        val answer = ((spinnerBand1.selectedItemPosition * 10) + spinnerBand2.selectedItemPosition) *
                Math.pow(10.0, spinnerMultiplier.selectedItemPosition.toDouble()).toInt()
        showResult(answer == targetValue)
    }

    private fun showResult(correct: Boolean, timeOut: Boolean = false) {
        btnCheck.visibility   = View.GONE
        btnNext.visibility    = View.VISIBLE
        cardResult.visibility = View.VISIBLE

        if (correct) {
            streak++
            val bonus = when { streak >= 5 -> 15; streak >= 3 -> 5; else -> 0 }
            score += 10 + bonus

            // ── Cek naik level sebelum & sesudah skor bertambah ──────────────
            val previousLevel = level
            if (score >= level * 60) level++
            val didLevelUp = level > previousLevel
            // ─────────────────────────────────────────────────────────────────

            cardResult.setCardBackgroundColor(Color.parseColor("#1B5E20"))
            txtResult.text = when {
                streak >= 5 -> "🔥 LUAR BIASA!\n+${10+bonus} poin  |  Streak $streak"
                streak >= 3 -> "⚡ MANTAP!\n+${10+bonus} poin  |  Streak $streak"
                else        -> "✅ BENAR!\n+10 poin"
            }
            txtResult.setTextColor(Color.parseColor("#C8E6C9"))
            ObjectAnimator.ofFloat(cardResult, "scaleY", 0f, 1.1f, 1f)
                .also { it.interpolator = BounceInterpolator(); it.duration = 600 }.start()

            // ── Tampilkan dialog naik level ───────────────────────────────────
            if (didLevelUp) {
                soundPool.play(soundLevelUp, 1f, 1f, 1, 0, 1f)
                showLevelUpDialog(level)
            } else {
                soundPool.play(soundCorrect, 1f, 1f, 0, 0, 1f)
            }
            // ─────────────────────────────────────────────────────────────────

        } else {
            streak = 0
            soundPool.play(soundWrong, 1f, 1f, 0, 0, 1f)  // ── suara salah/timeout
            cardResult.setCardBackgroundColor(Color.parseColor("#B71C1C"))
            txtResult.text = (if (timeOut) "⏰ WAKTU HABIS!\n" else "❌ SALAH!\n") +
                    "Jawaban: ${colorNames[correctD1]} · ${colorNames[correctD2]} · ${colorNames[correctMul]}"
            txtResult.setTextColor(Color.parseColor("#FFCDD2"))
            ObjectAnimator.ofFloat(cardResult, "translationX",
                0f, -25f, 25f, -18f, 18f, -10f, 10f, 0f)
                .also { it.duration = 450 }.start()
        }

        // ── Auto save setiap kali jawaban dievaluasi ──────────────────────────
        saveGame()
        // ─────────────────────────────────────────────────────────────────────

        updateStatusBar()
    }

    private fun updateStatusBar() {
        txtScore.text  = "🏆 $score"
        txtLevel.text  = "Level $level"
        txtStreak.text = if (streak >= 2) "🔥 ×$streak" else ""
        updatePreviews()
    }

    // ── Auto save / load ──────────────────────────────────────────────────────

    /** Simpan skor, level, streak, dan best score ke SharedPreferences. */
    private fun saveGame() {
        val best = prefs.getInt(KEY_BEST, 0).coerceAtLeast(score)
        prefs.edit()
            .putInt(KEY_SCORE,  score)
            .putInt(KEY_LEVEL,  level)
            .putInt(KEY_STREAK, streak)
            .putInt(KEY_BEST,   best)
            .apply()           // apply() = async, tidak memblokir UI thread
    }

    /** Muat simpanan terakhir; jika belum ada, mulai dari nilai default. */
    private fun loadGame() {
        score  = prefs.getInt(KEY_SCORE,  0)
        level  = prefs.getInt(KEY_LEVEL,  1)
        streak = prefs.getInt(KEY_STREAK, 0)
    }

    // ─────────────────────────────────────────────────────────────────────────

    // ── Dialog notifikasi naik level ─────────────────────────────────────────

    /**
     * Menampilkan dialog full-screen bergaya dark dengan animasi scale-in.
     * Dialog otomatis menutup sendiri setelah 2,5 detik ATAU saat pengguna
     * menekan tombol "Lanjutkan".
     */
    private fun showLevelUpDialog(newLevel: Int) {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.75f)
        }

        // ── Buat layout dialog secara programatik ─────────────────────────
        val root = android.widget.FrameLayout(this).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val card = androidx.cardview.widget.CardView(this).apply {
            radius = 32f
            setCardBackgroundColor(Color.parseColor("#1E1E2E"))
            cardElevation = 24f
            val size = android.widget.FrameLayout.LayoutParams(
                resources.displayMetrics.widthPixels - (48 * resources.displayMetrics.density).toInt(),
                android.widget.FrameLayout.LayoutParams.WRAP_CONTENT
            ).also { it.gravity = android.view.Gravity.CENTER }
            layoutParams = size
        }

        val inner = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            gravity = android.view.Gravity.CENTER
            setPadding(
                (28 * resources.displayMetrics.density).toInt(),
                (32 * resources.displayMetrics.density).toInt(),
                (28 * resources.displayMetrics.density).toInt(),
                (28 * resources.displayMetrics.density).toInt()
            )
        }

        // Ikon naik level
        val txtIcon = TextView(this).apply {
            text = "🎉"
            textSize = 56f
            gravity = android.view.Gravity.CENTER
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.bottomMargin = (8 * resources.displayMetrics.density).toInt() }
        }

        // Judul
        val txtTitle = TextView(this).apply {
            text = "NAIK LEVEL!"
            textSize = 26f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#BB86FC"))
            gravity = android.view.Gravity.CENTER
            letterSpacing = 0.1f
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.bottomMargin = (4 * resources.displayMetrics.density).toInt() }
        }

        // Nomor level baru
        val txtNewLevel = TextView(this).apply {
            text = "Level $newLevel"
            textSize = 48f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#FFD700"))
            gravity = android.view.Gravity.CENTER
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.bottomMargin = (8 * resources.displayMetrics.density).toInt() }
        }

        // Sub-teks sesuai level
        val txtSub = TextView(this).apply {
            text = when (newLevel) {
                2    -> "Tantangan bertambah!\nTimer menjadi 20 detik ⏱"
                3    -> "Kamu semakin ahli!\nMultiplier lebih tinggi 🔥"
                4    -> "Hampir master!\nKonsentrasi penuh 💪"
                5    -> "Timer 15 detik!\nUji kemampuan sejatimu ⚡"
                else -> "Luar biasa!\nTerus tingkatkan skormu 🚀"
            }
            textSize = 14f
            setTextColor(Color.parseColor("#CCCCCC"))
            gravity = android.view.Gravity.CENTER
            setLineSpacing(0f, 1.4f)
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT,
                android.widget.LinearLayout.LayoutParams.WRAP_CONTENT
            ).also { it.bottomMargin = (20 * resources.displayMetrics.density).toInt() }
        }

        // Tombol lanjutkan
        val btnContinue = Button(this).apply {
            text = "▶  LANJUTKAN"
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                Color.parseColor("#6200EE")
            )
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                (50 * resources.displayMetrics.density).toInt()
            )
            setOnClickListener { dialog.dismiss() }
        }

        inner.addView(txtIcon)
        inner.addView(txtTitle)
        inner.addView(txtNewLevel)
        inner.addView(txtSub)
        inner.addView(btnContinue)
        card.addView(inner)
        root.addView(card)
        dialog.setContentView(root)
        // ─────────────────────────────────────────────────────────────────

        dialog.setCancelable(true)
        dialog.show()

        // Animasi scale-in pada card
        card.scaleX = 0f
        card.scaleY = 0f
        card.animate()
            .scaleX(1f).scaleY(1f)
            .setDuration(350)
            .setInterpolator(OvershootInterpolator(1.3f))
            .start()

        // Auto-dismiss setelah 2,5 detik
        card.postDelayed({ if (dialog.isShowing) dialog.dismiss() }, 2500)
    }

    // ─────────────────────────────────────────────────────────────────────────

    // ── Dialog tabel warna (tutor) ────────────────────────────────────────────

    /**
     * Menampilkan dialog scrollable berisi tabel kode warna resistor lengkap.
     * Kolom: Warna | Digit | Pengali | Contoh resistor.
     * Timer TIDAK dihentikan — pemain tetap dikejar waktu saat membuka tutor.
     */
    private fun showTutorDialog() {
        val dialog = Dialog(this, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
        dialog.window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            setDimAmount(0.80f)
        }

        val dp = resources.displayMetrics.density

        // Root FrameLayout
        val root = android.widget.FrameLayout(this).apply {
            layoutParams = android.widget.FrameLayout.LayoutParams(
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT,
                android.widget.FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        // Card utama
        val card = androidx.cardview.widget.CardView(this).apply {
            radius = 28f
            setCardBackgroundColor(Color.parseColor("#1E1E2E"))
            cardElevation = 20f
            val lp = android.widget.FrameLayout.LayoutParams(
                resources.displayMetrics.widthPixels - (32 * dp).toInt(),
                (resources.displayMetrics.heightPixels * 0.88).toInt()
            )
            lp.gravity = android.view.Gravity.CENTER
            layoutParams = lp
        }

        // LinearLayout wrapper di dalam card
        val wrapper = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT
            )
        }

        // ── Header ───────────────────────────────────────────────────────────
        val header = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setBackgroundColor(Color.parseColor("#12121E"))
            setPadding((16*dp).toInt(), (14*dp).toInt(), (16*dp).toInt(), (14*dp).toInt())
        }
        val txtTitle = TextView(this).apply {
            text = "📖  Tabel Kode Warna Resistor"
            textSize = 16f
            setTypeface(null, android.graphics.Typeface.BOLD)
            setTextColor(Color.parseColor("#BB86FC"))
            layoutParams = android.widget.LinearLayout.LayoutParams(
                0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1f
            )
        }
        val btnClose = Button(this).apply {
            text = "✕"
            textSize = 14f
            setTextColor(Color.WHITE)
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                Color.parseColor("#B71C1C")
            )
            val lp = android.widget.LinearLayout.LayoutParams(
                (40*dp).toInt(), (40*dp).toInt()
            )
            layoutParams = lp
            setOnClickListener { dialog.dismiss() }
        }
        header.addView(txtTitle)
        header.addView(btnClose)

        // ── Keterangan singkat ────────────────────────────────────────────────
        val txtInfo = TextView(this).apply {
            text = "Resistor 3 gelang: Digit 1 × Digit 2 × Pengali (×10ⁿ)"
            textSize = 12f
            setTextColor(Color.parseColor("#888888"))
            gravity = android.view.Gravity.CENTER
            setPadding((12*dp).toInt(), (8*dp).toInt(), (12*dp).toInt(), (4*dp).toInt())
        }

        // ── Header tabel ──────────────────────────────────────────────────────
        fun makeHeaderRow(): android.widget.LinearLayout {
            val row = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                setBackgroundColor(Color.parseColor("#2A2A3E"))
                setPadding((8*dp).toInt(), (8*dp).toInt(), (8*dp).toInt(), (8*dp).toInt())
            }
            val headers = listOf("Warna", "Digit", "Pengali", "Contoh")
            val weights = listOf(1.8f, 0.8f, 1.0f, 1.4f)
            headers.forEachIndexed { i, h ->
                row.addView(TextView(this).apply {
                    text = h
                    textSize = 12f
                    setTypeface(null, android.graphics.Typeface.BOLD)
                    setTextColor(Color.parseColor("#BB86FC"))
                    gravity = android.view.Gravity.CENTER
                    layoutParams = android.widget.LinearLayout.LayoutParams(
                        0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, weights[i]
                    )
                })
            }
            return row
        }

        // Data tabel: nama, warna, digit, pengali (teks), contoh resistor
        data class BandRow(
            val name: String,
            val color: Int,
            val digit: String,
            val multiplier: String,
            val example: String
        )
        val rows = listOf(
            BandRow("Hitam",   Color.rgb(20,  20,  20),  "0", "×1",       "100 Ω"),
            BandRow("Coklat",  Color.rgb(139, 90,  43),  "1", "×10",      "1 KΩ"),
            BandRow("Merah",   Color.rgb(220, 50,  50),  "2", "×100",     "4.7 KΩ"),
            BandRow("Oranye",  Color.rgb(255, 140,  0),  "3", "×1K",      "33 KΩ"),
            BandRow("Kuning",  Color.rgb(255, 220,  0),  "4", "×10K",     "220 KΩ"),
            BandRow("Hijau",   Color.rgb(34,  160, 34),  "5", "×100K",    "1 MΩ"),
            BandRow("Biru",    Color.rgb(30,  100, 200), "6", "×1M",      "10 MΩ"),
            BandRow("Ungu",    Color.rgb(148,   0, 211), "7", "×10M",     "—"),
            BandRow("Abu-abu", Color.rgb(150, 150, 150), "8", "×100M",    "—"),
            BandRow("Putih",   Color.rgb(230, 230, 230), "9", "×1G",      "—")
        )

        // ── Buat setiap baris tabel ───────────────────────────────────────────
        fun makeDataRow(row: BandRow, isEven: Boolean): android.widget.LinearLayout {
            val bg = if (isEven) Color.parseColor("#1A1A2E") else Color.parseColor("#16162A")
            val lum = (0.299 * Color.red(row.color) +
                    0.587 * Color.green(row.color) +
                    0.114 * Color.blue(row.color)) / 255
            val textOnColor = if (lum < 0.45) Color.WHITE else Color.BLACK

            val rowLayout = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                setBackgroundColor(bg)
                setPadding((8*dp).toInt(), (7*dp).toInt(), (8*dp).toInt(), (7*dp).toInt())
                gravity = android.view.Gravity.CENTER_VERTICAL
            }

            // Kolom Warna: kotak warna + nama
            val colWarna = android.widget.LinearLayout(this).apply {
                orientation = android.widget.LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1.8f
                )
            }
            val dot = View(this).apply {
                setBackgroundColor(row.color)
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    (22*dp).toInt(), (22*dp).toInt()
                ).also {
                    it.marginEnd = (7*dp).toInt()
                }
                // Outline putih tipis agar hitam & putih terlihat jelas
                background = android.graphics.drawable.GradientDrawable().apply {
                    shape = android.graphics.drawable.GradientDrawable.RECTANGLE
                    setColor(row.color)
                    setStroke((1*dp).toInt(), Color.parseColor("#444444"))
                    cornerRadius = (4*dp)
                }
            }
            val nameTv = TextView(this).apply {
                text = row.name
                textSize = 13f
                setTextColor(Color.WHITE)
            }
            colWarna.addView(dot)
            colWarna.addView(nameTv)

            // Kolom Digit
            val colDigit = TextView(this).apply {
                text = row.digit
                textSize = 13f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(Color.parseColor("#FFD700"))
                gravity = android.view.Gravity.CENTER
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 0.8f
                )
            }

            // Kolom Pengali — badge berwarna sama dengan band
            val colMul = androidx.cardview.widget.CardView(this).apply {
                radius = (6*dp)
                setCardBackgroundColor(row.color)
                cardElevation = 0f
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1.0f
                ).also { it.marginStart = (4*dp).toInt(); it.marginEnd = (4*dp).toInt() }
            }
            val mulTv = TextView(this).apply {
                text = row.multiplier
                textSize = 11f
                setTypeface(null, android.graphics.Typeface.BOLD)
                setTextColor(textOnColor)
                gravity = android.view.Gravity.CENTER
                setPadding((4*dp).toInt(), (3*dp).toInt(), (4*dp).toInt(), (3*dp).toInt())
            }
            colMul.addView(mulTv)

            // Kolom Contoh
            val colEx = TextView(this).apply {
                text = row.example
                textSize = 12f
                setTextColor(Color.parseColor("#AAAAAA"))
                gravity = android.view.Gravity.CENTER
                layoutParams = android.widget.LinearLayout.LayoutParams(
                    0, android.widget.LinearLayout.LayoutParams.WRAP_CONTENT, 1.4f
                )
            }

            rowLayout.addView(colWarna)
            rowLayout.addView(colDigit)
            rowLayout.addView(colMul)
            rowLayout.addView(colEx)
            return rowLayout
        }

        // ── Contoh baca resistor ──────────────────────────────────────────────
        val txtExample = TextView(this).apply {
            text = "📌 Cara baca: Merah · Ungu · Oranye = 2 · 7 · ×1K = 27 KΩ"
            textSize = 12f
            setTextColor(Color.parseColor("#80CBC4"))
            gravity = android.view.Gravity.CENTER
            setLineSpacing(0f, 1.3f)
            setPadding((12*dp).toInt(), (10*dp).toInt(), (12*dp).toInt(), (12*dp).toInt())
            setBackgroundColor(Color.parseColor("#12121E"))
        }

        // ── Rakit semua ke dalam ScrollView ──────────────────────────────────
        val scrollContent = android.widget.LinearLayout(this).apply {
            orientation = android.widget.LinearLayout.VERTICAL
        }
        scrollContent.addView(makeHeaderRow())
        rows.forEachIndexed { i, row -> scrollContent.addView(makeDataRow(row, i % 2 == 0)) }
        scrollContent.addView(txtExample)

        val scrollView = android.widget.ScrollView(this).apply {
            layoutParams = android.widget.LinearLayout.LayoutParams(
                android.widget.LinearLayout.LayoutParams.MATCH_PARENT,
                0, 1f
            )
            isVerticalScrollBarEnabled = true
        }
        scrollView.addView(scrollContent)

        wrapper.addView(header)
        wrapper.addView(txtInfo)
        wrapper.addView(scrollView)
        card.addView(wrapper)
        root.addView(card)
        dialog.setContentView(root)
        // ─────────────────────────────────────────────────────────────────────

        dialog.setCancelable(true)
        dialog.show()

        // Animasi slide-up
        card.translationY = (200 * dp)
        card.alpha = 0f
        card.animate()
            .translationY(0f).alpha(1f)
            .setDuration(300)
            .setInterpolator(OvershootInterpolator(1.1f))
            .start()
    }

    // ─────────────────────────────────────────────────────────────────────────

    override fun onDestroy() {
        super.onDestroy()
        countDownTimer?.cancel()
        soundPool.release()  // ── bebaskan resource audio
    }
}