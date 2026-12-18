package com.lftuner.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputFilter
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.slider.Slider
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity(), BleManager.Listener {

    private data class ParamDef(
        val key: String,
        val label: String,
        val min: Float = 0f,
        val max: Float = 100f,
        val step: Float = 1f,
        val defaultVal: Float = 0f,
        val options: List<String>? = null
    )

    private data class JuncRow(
        val container: LinearLayout,
        val spinner: Spinner,
        val timerEdit: EditText
    )

    private val sections: List<Pair<String, List<ParamDef>>> = listOf(
        "PID" to listOf(
            ParamDef("kp", "Kp (proporsional)", 0f, 60f, 0.5f, 12f),
            ParamDef("ki", "Ki (integral)", 0f, 1f, 0.01f, 0f),
            ParamDef("kd", "Kd (turunan)", 0f, 200f, 1f, 40f)
        ),
        "Gerak" to listOf(
            ParamDef("base", "Kecepatan dasar %", 15f, 100f, 1f, 45f),
            ParamDef("max", "Kecepatan maksimum %", 15f, 100f, 1f, 80f),
            ParamDef("slow", "Pelambatan di tikungan", 0f, 1f, 0.05f, 0.4f),
            ParamDef("sharp", "Ambang belok tajam (sensor)", 1.5f, 3.5f, 0.1f, 2.5f),
            ParamDef("minpwm", "PWM minimum motor %", 0f, 70f, 1f, 35f),
            ParamDef("trim", "Trim motor (+ kiri lebih cepat)", -20f, 20f, 1f, 0f)
        ),
        "Sensor" to listOf(
            ParamDef("thr", "Ambang garis (0-255)", 30f, 230f, 1f, 128f),
            ParamDef("ofs", "Titik tengah garis (sensor, minus = kiri)", -2f, 2f, 0.05f, 0f),
            ParamDef("inv", "Polaritas", defaultVal = 0f, options = listOf("Garis = nilai tinggi", "Dibalik")),
            ParamDef("flip", "Urutan sensor", defaultVal = 0f, options = listOf("A0 di kiri", "A0 di kanan"))
        ),
        "Misi" to listOf(
            ParamDef("verif", "Cek cabang sebelum belok", defaultVal = 0f, options = listOf("Mati", "Aktif")),
            ParamDef("mode", "Mode", defaultVal = 1f, options = listOf("Ikuti garis saja", "Misi lengkap")),
            ParamDef("dir", "Arah putar balik (W)", defaultVal = 1f, options = listOf("Kiri", "Kanan")),
            ParamDef("wait", "Lama berhenti di Base (detik)", 0f, 10f, 1f, 0f),
            ParamDef("junc", "Sensor aktif untuk simpang (jumlah)", 4f, 8f, 1f, 5f),
            ParamDef("turn", "Kecepatan belok %", 15f, 100f, 1f, 50f),
            ParamDef("adv", "Maju sebelum belok (ms)", 0f, 600f, 10f, 150f),
            ParamDef("blank", "Jeda deteksi (ms)", 50f, 1000f, 10f, 300f)
        )
    )

    private val stateNames = arrayOf(
        "IDLE",
        "SIAP",
        "IKUTI GARIS",
        "SIMPANG",
        "BELOK",
        "SELESAI",
        "TUNGGU BASE",
        "KALIBRASI"
    )

    private val actionCodes = listOf("L", "R", "S", "W", "F")
    private val actionLabels = listOf(
        "L - Belok kiri",
        "R - Belok kanan",
        "S - Lurus",
        "W - Berhenti di Base, putar balik",
        "F - Selesai (berhenti)"
    )
    private val actionClosedLabels = listOf(
        "L - Belok kiri",
        "R - Belok kanan",
        "S - Lurus",
        "W - Base, putar balik",
        "F - Selesai"
    )
    private val modePlanOptions = listOf("Ikuti garis saja", "Misi (pakai rencana simpang)")
    private val defaultGo = "RRLLRRLLW"
    private val defaultBack = "LLRRLLRRF"
    private val maxJunc = 12

    private lateinit var ble: BleManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val debounceMap = HashMap<String, Runnable>()

    private lateinit var viewStatusDot: View
    private lateinit var tvConnStatus: TextView
    private lateinit var btnConnect: MaterialButton
    private lateinit var sensorBarView: SensorBarView
    private lateinit var posGraphView: PositionGraphView
    private lateinit var tvRobotState: TextView
    private lateinit var tvPos: TextView
    private lateinit var tvCross: TextView
    private lateinit var tvTime: TextView
    private lateinit var btnCal: MaterialButton

    private lateinit var spModePlan: Spinner
    private lateinit var planContainer: LinearLayout
    private lateinit var spNumJunc: Spinner
    private lateinit var goContainer: LinearLayout
    private lateinit var backContainer: LinearLayout
    private lateinit var btnSeqSend: MaterialButton
    private lateinit var btnSeqReset: MaterialButton

    private lateinit var mapContainer: LinearLayout
    private lateinit var btnMapWizard: MaterialButton
    private lateinit var btnMapSend: MaterialButton
    private lateinit var tvMapNote: TextView
    private lateinit var paramContainer: LinearLayout
    private lateinit var tvLog: TextView
    private lateinit var logScroll: ScrollView

    private val sliderMap = HashMap<String, Slider>()
    private val sliderValMap = HashMap<String, TextView>()
    private val spinnerMap = HashMap<String, Spinner>()
    private val mapSpinners = ArrayList<Spinner>(8)

    private val juncRows = arrayOf(ArrayList<JuncRow>(maxJunc), ArrayList<JuncRow>(maxJunc))
    private val qs = arrayOfNulls<List<String>>(2)
    private var curRowView: LinearLayout? = null
    private lateinit var curBorderDrawable: GradientDrawable

    private var suppressUiEvents = false
    private var currentMode = 1
    private var calOn = false

    // Sensor mapping state
    private val mapOrder = IntArray(8) { it }
    private val lastSensor = IntArray(8) { 0 }
    private var wizardIdx = -1
    private val wizardFound = ArrayList<Int>(8)

    // Scan dialog state
    private val foundDevices = LinkedHashMap<String, BluetoothDevice>()
    private val foundNames = HashMap<String, String>()
    private val foundLabels = ArrayList<String>()
    private val foundAddresses = ArrayList<String>()
    private var scanAdapter: ArrayAdapter<String>? = null
    private var scanDialog: AlertDialog? = null

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        if (results.values.all { it }) {
            openScanDialog()
        } else {
            appendLog("Izin Bluetooth / Lokasi ditolak. Aktifkan izin di pengaturan aplikasi.")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ble = BleManager(this, this)

        viewStatusDot = findViewById(R.id.viewStatusDot)
        tvConnStatus = findViewById(R.id.tvConnStatus)
        btnConnect = findViewById(R.id.btnConnect)
        sensorBarView = findViewById(R.id.sensorBarView)
        posGraphView = findViewById(R.id.posGraphView)
        tvRobotState = findViewById(R.id.tvRobotState)
        tvPos = findViewById(R.id.tvPos)
        tvCross = findViewById(R.id.tvCross)
        tvTime = findViewById(R.id.tvTime)
        btnCal = findViewById(R.id.btnCal)

        spModePlan = findViewById(R.id.spModePlan)
        planContainer = findViewById(R.id.planContainer)
        spNumJunc = findViewById(R.id.spNumJunc)
        goContainer = findViewById(R.id.goContainer)
        backContainer = findViewById(R.id.backContainer)
        btnSeqSend = findViewById(R.id.btnSeqSend)
        btnSeqReset = findViewById(R.id.btnSeqReset)

        mapContainer = findViewById(R.id.mapContainer)
        btnMapWizard = findViewById(R.id.btnMapWizard)
        btnMapSend = findViewById(R.id.btnMapSend)
        tvMapNote = findViewById(R.id.tvMapNote)
        paramContainer = findViewById(R.id.paramContainer)
        tvLog = findViewById(R.id.tvLog)
        logScroll = findViewById(R.id.logScroll)

        curBorderDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(6).toFloat()
            setColor(Color.TRANSPARENT)
            setStroke(dp(2), ContextCompat.getColor(this@MainActivity, R.color.accent))
        }

        buildJunctionPlanUi()
        buildSensorMapUi()
        buildParameterUi()
        syncModeUi(currentMode, sendToRobot = false)
        sensorBarView.setThreshold(128)
        appendLog("LF Tuner v1.6 siap (21 parameter, offset tengah & cek cabang).")

        btnConnect.setOnClickListener {
            if (ble.isConnected) {
                ble.disconnect()
            } else {
                requestPermsAndScan()
            }
        }

        findViewById<MaterialButton>(R.id.btnRun).setOnClickListener { ble.sendLine("RUN") }
        findViewById<MaterialButton>(R.id.btnStop).setOnClickListener { ble.sendLine("STOP") }
        btnCal.setOnClickListener {
            calOn = !calOn
            ble.sendLine("CAL," + if (calOn) "1" else "0")
            btnCal.text = if (calOn) "Selesai & Simpan" else "Mulai Kalibrasi"
        }
        findViewById<MaterialButton>(R.id.btnSave).setOnClickListener { ble.sendLine("SAVE") }
        findViewById<MaterialButton>(R.id.btnGet).setOnClickListener { ble.sendLine("GET") }
        findViewById<MaterialButton>(R.id.btnDef).setOnClickListener { ble.sendLine("DEF") }

        btnSeqReset.setOnClickListener {
            val gDef = defaultGo.map { "${it}0" }
            val bDef = defaultBack.map { "${it}0" }
            setPlan(gDef, bDef)
        }

        btnSeqSend.setOnClickListener {
            if (!ble.isConnected) {
                appendLog("Hubungkan robot dulu")
                return@setOnClickListener
            }
            val n = (spNumJunc.selectedItemPosition + 1).coerceIn(1, maxJunc)
            val hasW = (0 until n).any { actionCodes[juncRows[0][it].spinner.selectedItemPosition] == "W" }
            if (!hasW) {
                appendLog("Peringatan: jalan pergi tanpa W, robot tidak akan putar balik ke jalan pulang")
            }
            val sentSummary = ArrayList<String>(2)
            for (leg in 0..1) {
                val tokens = (0 until n).map { i ->
                    val r = juncRows[leg][i]
                    val act = actionCodes[r.spinner.selectedItemPosition]
                    val rawMs = r.timerEdit.text.toString().trim().toIntOrNull() ?: 0
                    val cs = (rawMs.coerceIn(0, 990) / 10.0).roundToInt().coerceIn(0, 99)
                    r.timerEdit.setText((cs * 10).toString())
                    "$act$cs"
                }
                val cmd = "SQ,$leg," + tokens.joinToString(",")
                ble.sendLine(cmd)
                sentSummary.add(tokens.joinToString(","))
            }
            appendLog("Kirim rencana: pergi=[${sentSummary[0]}], pulang=[${sentSummary[1]}]")
        }

        btnMapSend.setOnClickListener {
            val m = IntArray(8) { i -> mapSpinners[i].selectedItemPosition }
            if (m.toSet().size < 8) {
                tvMapNote.text = "Tiap posisi harus punya nomor yang berbeda."
                return@setOnClickListener
            }
            m.copyInto(mapOrder)
            ble.sendLine("MAP," + m.joinToString(","))
            tvMapNote.text = "Urutan dikirim: " + m.joinToString(" ") { "A$it" }
        }

        btnMapWizard.setOnClickListener {
            if (!ble.isConnected) {
                appendLog("Hubungkan robot dulu")
                return@setOnClickListener
            }
            if (wizardIdx < 0) {
                wizardIdx = 0
                wizardFound.clear()
                ble.sendLine("MAP,0,1,2,3,4,5,6,7")
                updateWizardMsg()
                return@setOnClickListener
            }
            val ordered = (0 until 8).sortedByDescending { lastSensor[it] }
            val bestCh = ordered[0]
            val secondCh = ordered[1]
            if (lastSensor[bestCh] - lastSensor[secondCh] < 40 || wizardFound.contains(bestCh)) {
                tvMapNote.text = "Belum jelas. Pastikan hanya satu sensor yang di atas selotip hitam, lalu tekan Catat lagi."
                return@setOnClickListener
            }
            wizardFound.add(bestCh)
            wizardIdx++
            if (wizardIdx == 8) {
                for (i in 0 until 8) mapOrder[i] = wizardFound[i]
                wizardIdx = -1
                updateMapSpinners()
                ble.sendLine("MAP," + mapOrder.joinToString(","))
                btnMapWizard.text = "Deteksi otomatis"
                tvMapNote.text = "Urutan tersimpan: " + mapOrder.joinToString(" ") { "A$it" }
            } else {
                updateWizardMsg()
            }
        }
    }

    override fun onDestroy() {
        ble.stopScan()
        ble.disconnect()
        super.onDestroy()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).roundToInt()

    private fun formatVal(v: Float, step: Float): String {
        val clean = if (kotlin.math.abs(v) < 0.0001f) 0f else v
        return when {
            step < 0.05f -> String.format(Locale.US, "%.2f", clean)
            step < 1f -> String.format(Locale.US, "%.2f", clean).trimEnd('0').trimEnd('.')
            else -> clean.roundToInt().toString()
        }
    }

    private fun makeActionAdapter(): ArrayAdapter<String> {
        val textMain = ContextCompat.getColor(this, R.color.text_main)
        return object : ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_item,
            actionLabels
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = super.getView(position, convertView, parent) as TextView
                tv.text = actionClosedLabels.getOrElse(position) { actionLabels[position] }
                tv.setTextColor(textMain)
                tv.textSize = 13f
                tv.maxLines = 1
                tv.ellipsize = TextUtils.TruncateAt.END
                return tv
            }
        }.apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
    }

    private fun buildJunctionList(host: LinearLayout, leg: Int) {
        val textMain = ContextCompat.getColor(this, R.color.text_main)
        val textMuted = ContextCompat.getColor(this, R.color.text_muted)
        juncRows[leg].clear()

        for (i in 0 until maxJunc) {
            val container = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(6), dp(5), dp(6), dp(5))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = dp(4)
                }
            }

            val labelRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val lbl = TextView(this).apply {
                text = "Simpang ${i + 1}"
                setTextColor(textMuted)
                textSize = 12f
                typeface = Typeface.DEFAULT_BOLD
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val hintLbl = TextView(this).apply {
                text = "aksi | timer ms"
                setTextColor(textMuted)
                textSize = 11f
            }
            labelRow.addView(lbl)
            labelRow.addView(hintLbl)

            val controlRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, dp(2), 0, 0)
            }
            val spinner = Spinner(this).apply {
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                adapter = makeActionAdapter()
            }
            val timerEdit = EditText(this).apply {
                layoutParams = LinearLayout.LayoutParams(dp(82), LinearLayout.LayoutParams.WRAP_CONTENT).apply {
                    marginStart = dp(8)
                }
                setBackgroundResource(R.drawable.bg_inset)
                setTextColor(textMain)
                setHintTextColor(textMuted)
                textSize = 14f
                gravity = Gravity.CENTER_HORIZONTAL
                isSingleLine = true
                inputType = InputType.TYPE_CLASS_NUMBER
                filters = arrayOf(InputFilter.LengthFilter(3))
                hint = "0"
                setText("0")
                setPadding(dp(6), dp(7), dp(6), dp(7))
            }

            controlRow.addView(spinner)
            controlRow.addView(timerEdit)
            container.addView(labelRow)
            container.addView(controlRow)
            host.addView(container)
            juncRows[leg].add(JuncRow(container, spinner, timerEdit))
        }
    }

    private fun buildJunctionPlanUi() {
        spModePlan.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            modePlanOptions
        )
        spModePlan.setSelection(currentMode)
        spModePlan.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                if (!suppressUiEvents && pos != currentMode) {
                    syncModeUi(pos, sendToRobot = true)
                }
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        val countOptions = (1..maxJunc).map { it.toString() }
        spNumJunc.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            countOptions
        )
        spNumJunc.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                showJunctionCount(pos + 1)
            }
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }

        buildJunctionList(goContainer, 0)
        buildJunctionList(backContainer, 1)
        setPlan(defaultGo.map { "${it}0" }, defaultBack.map { "${it}0" })
    }

    private fun showJunctionCount(n: Int) {
        val count = n.coerceIn(1, maxJunc)
        for (leg in 0..1) {
            for (i in 0 until maxJunc) {
                juncRows[leg][i].container.visibility = if (i < count) View.VISIBLE else View.GONE
            }
        }
        if (curRowView?.visibility == View.GONE) {
            markCur(0, 0, false)
        }
    }

    private fun setLeg(leg: Int, tokens: List<String>) {
        val defaultIdx = actionCodes.indexOf("S").coerceAtLeast(0)
        for (i in 0 until maxJunc) {
            val tok = tokens.getOrNull(i)?.trim()?.uppercase(Locale.US).orEmpty().ifEmpty { "S0" }
            val act = tok.firstOrNull()?.toString() ?: "S"
            val actIdx = actionCodes.indexOf(act).let { if (it >= 0) it else defaultIdx }
            val timerCs = tok.drop(1).toIntOrNull()?.coerceIn(0, 99) ?: 0
            val r = juncRows[leg][i]
            r.spinner.setSelection(actIdx)
            r.timerEdit.setText((timerCs * 10).toString())
        }
    }

    private fun setPlan(goTokens: List<String>, backTokens: List<String>) {
        val n = maxOf(goTokens.size, backTokens.size).coerceIn(1, maxJunc)
        val prevSuppress = suppressUiEvents
        suppressUiEvents = true
        try {
            spNumJunc.setSelection(n - 1)
            qs[0] = goTokens
            qs[1] = backTokens
            setLeg(0, goTokens)
            setLeg(1, backTokens)
            showJunctionCount(n)
        } finally {
            suppressUiEvents = prevSuppress
        }
    }

    private fun markCur(leg: Int, idx: Int, on: Boolean) {
        curRowView?.background = null
        curRowView = null
        if (!on || leg !in 0..1 || idx !in 0 until maxJunc) return
        val target = juncRows[leg][idx].container
        if (target.visibility == View.VISIBLE) {
            target.background = curBorderDrawable
            curRowView = target
        }
    }

    private fun syncModeUi(mode: Int, sendToRobot: Boolean) {
        val m = mode.coerceIn(0, 1)
        val changed = (m != currentMode)
        currentMode = m
        planContainer.alpha = if (m == 1) 1.0f else 0.45f

        val prevSuppress = suppressUiEvents
        suppressUiEvents = true
        try {
            if (spModePlan.selectedItemPosition != m) {
                spModePlan.setSelection(m)
            }
            spinnerMap["mode"]?.let { sp ->
                if (sp.selectedItemPosition != m) {
                    sp.setSelection(m)
                }
            }
        } finally {
            suppressUiEvents = prevSuppress
        }

        if (sendToRobot && changed) {
            ble.sendLine("S,mode,$m")
        }
    }

    private fun buildSensorMapUi() {
        val textMuted = ContextCompat.getColor(this, R.color.text_muted)
        val channelOptions = (0 until 8).map { "A$it" }
        mapSpinners.clear()

        for (row in 0 until 4) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                if (row > 0) setPadding(0, dp(6), 0, 0)
            }
            for (col in 0 until 2) {
                val idx = row * 2 + col
                val cell = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        if (col == 0) marginEnd = dp(6) else marginStart = dp(6)
                    }
                }
                val suffix = when (idx) {
                    0 -> " (kiri)"
                    7 -> " (kanan)"
                    else -> ""
                }
                val lbl = TextView(this).apply {
                    text = "Posisi ${idx + 1}$suffix"
                    setTextColor(textMuted)
                    textSize = 12f
                }
                val spinner = Spinner(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    adapter = ArrayAdapter(
                        this@MainActivity,
                        android.R.layout.simple_spinner_dropdown_item,
                        channelOptions
                    )
                    setSelection(mapOrder[idx])
                }
                cell.addView(lbl)
                cell.addView(spinner)
                rowLayout.addView(cell)
                mapSpinners.add(spinner)
            }
            mapContainer.addView(rowLayout)
        }
    }

    private fun updateMapSpinners() {
        for (i in 0 until minOf(8, mapSpinners.size)) {
            mapSpinners[i].setSelection(mapOrder[i].coerceIn(0, 7))
        }
    }

    private fun updateWizardMsg() {
        btnMapWizard.text = "Catat"
        tvMapNote.text = "Taruh potongan selotip hitam kecil (±1 cm) di bawah sensor ke-${wizardIdx + 1} dari kiri, lalu tekan Catat ($wizardIdx/8)"
    }

    private fun resetWizard() {
        wizardIdx = -1
        wizardFound.clear()
        btnMapWizard.text = "Deteksi otomatis"
    }

    private fun buildParameterUi() {
        val textMain = ContextCompat.getColor(this, R.color.text_main)
        val textMuted = ContextCompat.getColor(this, R.color.text_muted)

        sections.forEach { (sectionTitle, params) ->
            val header = TextView(this).apply {
                text = sectionTitle
                setTextColor(textMuted)
                textSize = 13f
                setPadding(0, dp(10), 0, dp(4))
            }
            paramContainer.addView(header)

            params.forEach { p ->
                val rowHeader = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                }
                val lbl = TextView(this).apply {
                    text = p.label
                    setTextColor(textMuted)
                    textSize = 13f
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                }
                val valTv = TextView(this).apply {
                    text = if (p.options == null) formatVal(p.defaultVal, p.step) else ""
                    setTextColor(textMain)
                    textSize = 13f
                }
                rowHeader.addView(lbl)
                rowHeader.addView(valTv)
                paramContainer.addView(rowHeader)

                if (p.options != null) {
                    val spinner = Spinner(this).apply {
                        adapter = ArrayAdapter(
                            this@MainActivity,
                            android.R.layout.simple_spinner_dropdown_item,
                            p.options
                        )
                        setSelection(p.defaultVal.toInt().coerceIn(0, p.options.lastIndex))
                        onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) {
                                if (!suppressUiEvents) {
                                    if (p.key == "mode") {
                                        if (pos != currentMode) {
                                            syncModeUi(pos, sendToRobot = true)
                                        }
                                    } else {
                                        ble.sendLine("S,${p.key},$pos")
                                    }
                                }
                            }
                            override fun onNothingSelected(parent: AdapterView<*>?) {}
                        }
                    }
                    spinnerMap[p.key] = spinner
                    paramContainer.addView(spinner)
                } else {
                    val slider = Slider(this).apply {
                        valueFrom = p.min
                        valueTo = p.max
                        stepSize = p.step
                        value = p.defaultVal.coerceIn(p.min, p.max)
                        addOnChangeListener { _, value, fromUser ->
                            val formatted = formatVal(value, p.step)
                            valTv.text = formatted
                            if (p.key == "thr") {
                                sensorBarView.setThreshold(value.roundToInt())
                            }
                            if (fromUser && !suppressUiEvents) {
                                sendParamDebounced(p.key, formatted)
                            }
                        }
                    }
                    sliderMap[p.key] = slider
                    sliderValMap[p.key] = valTv
                    paramContainer.addView(slider)
                }
            }
        }
    }

    private fun sendParamDebounced(key: String, valueStr: String) {
        debounceMap[key]?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable { ble.sendLine("S,$key,$valueStr") }
        debounceMap[key] = r
        mainHandler.postDelayed(r, 120)
    }

    private fun applyParamFromRobot(key: String, rawVal: String) {
        val f = rawVal.toFloatOrNull() ?: return
        if (key == "mode") {
            syncModeUi(f.roundToInt(), sendToRobot = false)
            return
        }
        suppressUiEvents = true
        try {
            sliderMap[key]?.let { sl ->
                val clamped = f.coerceIn(sl.valueFrom, sl.valueTo)
                val step = sl.stepSize
                val snapped = if (step > 0f) {
                    val bdFrom = BigDecimal(sl.valueFrom.toString())
                    val bdStep = BigDecimal(step.toString())
                    val bdVal = BigDecimal(clamped.toString())
                    val steps = bdVal.subtract(bdFrom)
                        .divide(bdStep, 0, RoundingMode.HALF_UP)
                    bdFrom.add(bdStep.multiply(steps)).toFloat().coerceIn(sl.valueFrom, sl.valueTo)
                } else clamped
                try {
                    sl.value = snapped
                } catch (_: IllegalStateException) {
                    sl.value = sl.valueFrom
                }
                sliderValMap[key]?.text = formatVal(snapped, step)
                if (key == "thr") {
                    sensorBarView.setThreshold(snapped.roundToInt())
                }
            }
            spinnerMap[key]?.let { sp ->
                val idx = f.roundToInt().coerceIn(0, (sp.adapter.count - 1).coerceAtLeast(0))
                sp.setSelection(idx)
            }
        } finally {
            suppressUiEvents = false
        }
    }

    private fun requestPermsAndScan() {
        val needed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = needed.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            openScanDialog()
        } else {
            permLauncher.launch(missing.toTypedArray())
        }
    }

    @SuppressLint("MissingPermission")
    private fun openScanDialog() {
        if (!ble.isBluetoothEnabled()) {
            appendLog("Bluetooth HP masih mati. Nyalakan Bluetooth terlebih dahulu.")
            Toast.makeText(this, "Nyalakan Bluetooth terlebih dahulu", Toast.LENGTH_SHORT).show()
            return
        }

        foundDevices.clear()
        foundNames.clear()
        foundLabels.clear()
        foundAddresses.clear()

        val adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, foundLabels)
        scanAdapter = adapter

        val listView = ListView(this).apply {
            this.adapter = adapter
            setOnItemClickListener { _, _, position, _ ->
                if (position in foundAddresses.indices) {
                    val addr = foundAddresses[position]
                    val dev = foundDevices[addr]
                    val devName = foundNames[addr]
                    scanDialog?.dismiss()
                    if (dev != null) ble.connect(dev, devName)
                }
            }
        }

        scanDialog = AlertDialog.Builder(this)
            .setTitle("Pilih Perangkat BLE (LineFollower)")
            .setView(listView)
            .setNegativeButton("Batal") { d, _ ->
                ble.stopScan()
                d.dismiss()
            }
            .setOnDismissListener { ble.stopScan() }
            .show()

        ble.startScan()
        appendLog("Memindai perangkat BLE...")
    }

    @SuppressLint("MissingPermission")
    override fun onDeviceFound(device: BluetoothDevice, rssi: Int, advertisedName: String?) {
        val addr = device.address ?: return
        val name = advertisedName?.takeIf { it.isNotBlank() } ?: device.name
        if (name.isNullOrBlank()) return
        val label = "$name  ($rssi dBm)\n$addr"
        if (!foundDevices.containsKey(addr)) {
            foundDevices[addr] = device
            foundNames[addr] = name
            if (name.contains("LineFollower", ignoreCase = true)) {
                foundAddresses.add(0, addr)
                foundLabels.add(0, label)
            } else {
                foundAddresses.add(addr)
                foundLabels.add(label)
            }
            scanAdapter?.notifyDataSetChanged()
        }
    }

    override fun onConnectionStateChanged(connected: Boolean, deviceName: String?) {
        val dot = viewStatusDot.background as? GradientDrawable
        dot?.setColor(ContextCompat.getColor(this, if (connected) R.color.ok else R.color.text_muted))
        tvConnStatus.text = if (connected) "Terhubung: ${deviceName ?: "ESP32"}" else "Belum terhubung"
        btnConnect.text = if (connected) "Putuskan" else "Hubungkan"
        if (!connected) {
            markCur(0, 0, false)
            if (wizardIdx >= 0) resetWizard()
        }
    }

    override fun onLineReceived(line: String) {
        val f = line.split(",")
        if (f.isEmpty()) return
        when (f[0]) {
            "T" -> {
                if (f.size >= 5 && f[1].length == 16) {
                    val hex = f[1]
                    val vals = IntArray(8)
                    for (i in 0 until 8) {
                        val v = hex.substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: 0
                        vals[i] = v
                        lastSensor[i] = v
                    }
                    val p = (f[2].toFloatOrNull() ?: 0f) / 1000f
                    val st = f[3].trim().toIntOrNull() ?: 0
                    val crStr = f[4].trim()
                    val crIdx = crStr.toIntOrNull() ?: 0
                    val leg = if (f.size >= 6) f[5].trim().toIntOrNull() ?: 0 else 0

                    sensorBarView.updateSensors(vals, p)
                    posGraphView.addPoint(p)
                    tvPos.text = String.format(Locale.US, "Posisi: %.2f", p)
                    tvRobotState.text = "Status: ${stateNames.getOrElse(st) { st.toString() }}"
                    tvCross.text = "Simpang ke: $crStr"
                    if (f.size >= 7) {
                        val tenths = f[6].trim().toFloatOrNull()
                        if (tenths != null) {
                            tvTime.text = String.format(Locale.US, "Waktu: %.1f s", tenths / 10f)
                        }
                    }

                    markCur(leg, crIdx, st in 1..6 && st != 5)

                    val isCal = (st == 7)
                    if (isCal != calOn) {
                        calOn = isCal
                        btnCal.text = if (calOn) "Selesai & Simpan" else "Mulai Kalibrasi"
                    }
                }
            }
            "P" -> {
                if (f.size >= 3) {
                    applyParamFromRobot(f[1], f[2])
                }
            }
            "M" -> {
                if (f.size >= 9) {
                    for (i in 0 until 8) {
                        mapOrder[i] = (f[i + 1].trim().toIntOrNull() ?: i).coerceIn(0, 7)
                    }
                    updateMapSpinners()
                }
            }
            "Q" -> {
                if (f.size >= 2 && (f[1].trim() == "0" || f[1].trim() == "1")) {
                    val leg = f[1].trim().toInt()
                    val tokens = f.drop(2).map { it.trim() }.filter { it.isNotEmpty() }
                    qs[leg] = tokens
                    setLeg(leg, tokens)
                    val n = maxOf(qs[0]?.size ?: 0, qs[1]?.size ?: 0).coerceIn(1, maxJunc)
                    val prevSuppress = suppressUiEvents
                    suppressUiEvents = true
                    try {
                        spNumJunc.setSelection(n - 1)
                    } finally {
                        suppressUiEvents = prevSuppress
                    }
                    showJunctionCount(n)
                }
            }
            "OK", "ERR" -> appendLog(line)
        }
    }

    override fun onLog(message: String) {
        appendLog(message)
    }

    private fun appendLog(msg: String) {
        tvLog.append("$msg\n")
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }
}
