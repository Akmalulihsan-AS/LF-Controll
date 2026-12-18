package com.lftuner.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.pm.PackageManager
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.TextUtils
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
            ParamDef("inv", "Polaritas", defaultVal = 0f, options = listOf("Garis = nilai tinggi", "Dibalik")),
            ParamDef("flip", "Urutan sensor", defaultVal = 0f, options = listOf("A0 di kiri", "A0 di kanan"))
        ),
        "Misi" to listOf(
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
    private val actionShortLabels = listOf(
        "L - Kiri",
        "R - Kanan",
        "S - Lurus",
        "W - Base + balik",
        "F - Selesai"
    )
    private val actionFullLabels = listOf(
        "L - Belok kiri",
        "R - Belok kanan",
        "S - Lurus",
        "W - Berhenti di Base, putar balik",
        "F - Selesai (berhenti)"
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

    private val goRows = ArrayList<LinearLayout>()
    private val goCells = ArrayList<View>(maxJunc)
    private val goSpinners = ArrayList<Spinner>(maxJunc)
    private val backRows = ArrayList<LinearLayout>()
    private val backCells = ArrayList<View>(maxJunc)
    private val backSpinners = ArrayList<Spinner>(maxJunc)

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

        buildJunctionPlanUi()
        buildSensorMapUi()
        buildParameterUi()
        syncModeUi(currentMode, sendToRobot = false)
        sensorBarView.setThreshold(128)
        appendLog("LF Tuner v1.4 siap (19 parameter, rencana pergi-pulang & urutan sensor).")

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

        btnSeqReset.setOnClickListener { setSeq(defaultGo, defaultBack) }
        btnSeqSend.setOnClickListener {
            if (!ble.isConnected) {
                appendLog("Hubungkan robot dulu")
                return@setOnClickListener
            }
            val n = (spNumJunc.selectedItemPosition + 1).coerceIn(1, maxJunc)
            val g = (0 until n).joinToString("") { actionCodes[goSpinners[it].selectedItemPosition] }
            val b = (0 until n).joinToString("") { actionCodes[backSpinners[it].selectedItemPosition] }
            if (!g.contains('W')) {
                appendLog("Peringatan: jalan pergi tanpa W, robot tidak akan putar balik ke jalan pulang")
            }
            ble.sendLine("SEQ,$g,$b")
            appendLog("Kirim rencana: pergi=$g, pulang=$b")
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
        return when {
            step < 0.05f -> String.format(Locale.US, "%.2f", v)
            step < 1f -> String.format(Locale.US, "%.2f", v).trimEnd('0').trimEnd('.')
            else -> v.roundToInt().toString()
        }
    }

    private fun makeActionAdapter(): ArrayAdapter<String> {
        val textMain = ContextCompat.getColor(this, R.color.text_main)
        return object : ArrayAdapter<String>(
            this,
            android.R.layout.simple_spinner_item,
            actionFullLabels
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val tv = super.getView(position, convertView, parent) as TextView
                tv.text = actionShortLabels.getOrElse(position) { actionFullLabels[position] }
                tv.setTextColor(textMain)
                tv.textSize = 13f
                tv.maxLines = 1
                tv.ellipsize = TextUtils.TruncateAt.END
                return tv
            }

            override fun getDropDownView(position: Int, convertView: View?, parent: ViewGroup): View {
                return super.getDropDownView(position, convertView, parent)
            }
        }.apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
    }

    private fun buildJunctionGrid(
        host: LinearLayout,
        rowList: ArrayList<LinearLayout>,
        cellList: ArrayList<View>,
        spinnerList: ArrayList<Spinner>
    ) {
        val textMuted = ContextCompat.getColor(this, R.color.text_muted)
        rowList.clear()
        cellList.clear()
        spinnerList.clear()

        for (row in 0 until (maxJunc / 2)) {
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
                val lbl = TextView(this).apply {
                    text = "Simpang ${idx + 1}"
                    setTextColor(textMuted)
                    textSize = 12f
                }
                val spinner = Spinner(this).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    )
                    adapter = makeActionAdapter()
                }
                cell.addView(lbl)
                cell.addView(spinner)
                rowLayout.addView(cell)
                cellList.add(cell)
                spinnerList.add(spinner)
            }
            host.addView(rowLayout)
            rowList.add(rowLayout)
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

        buildJunctionGrid(goContainer, goRows, goCells, goSpinners)
        buildJunctionGrid(backContainer, backRows, backCells, backSpinners)
        setSeq(defaultGo, defaultBack)
    }

    private fun showJunctionCount(n: Int) {
        val count = n.coerceIn(1, maxJunc)
        for (row in goRows.indices) {
            val vis = if (row * 2 >= count) View.GONE else View.VISIBLE
            goRows[row].visibility = vis
            backRows[row].visibility = vis
        }
        for (i in 0 until maxJunc) {
            val vis = if (i < count) View.VISIBLE else View.INVISIBLE
            goCells[i].visibility = vis
            backCells[i].visibility = vis
        }
    }

    private fun setSeq(gRaw: String, bRaw: String) {
        val g = gRaw.uppercase(Locale.US).replace(Regex("[^LRSWF]"), "")
        val b = bRaw.uppercase(Locale.US).replace(Regex("[^LRSWF]"), "")
        val n = maxOf(g.length, b.length).coerceIn(1, maxJunc)
        val prevSuppress = suppressUiEvents
        suppressUiEvents = true
        try {
            spNumJunc.setSelection(n - 1)
            val defaultIdx = actionCodes.indexOf("S").coerceAtLeast(0)
            for (i in 0 until maxJunc) {
                val gc = g.getOrNull(i)?.toString()
                val bc = b.getOrNull(i)?.toString()
                val gi = if (gc != null) actionCodes.indexOf(gc) else defaultIdx
                val bi = if (bc != null) actionCodes.indexOf(bc) else defaultIdx
                goSpinners[i].setSelection(if (gi >= 0) gi else defaultIdx)
                backSpinners[i].setSelection(if (bi >= 0) bi else defaultIdx)
            }
            showJunctionCount(n)
        } finally {
            suppressUiEvents = prevSuppress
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
        if (!connected && wizardIdx >= 0) {
            resetWizard()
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
                    val st = f[3].toIntOrNull() ?: 0
                    val cr = f[4]

                    sensorBarView.updateSensors(vals, p)
                    posGraphView.addPoint(p)
                    tvPos.text = String.format(Locale.US, "Posisi: %.2f", p)
                    tvRobotState.text = "Status: ${stateNames.getOrElse(st) { st.toString() }}"
                    tvCross.text = "Simpang ke: $cr"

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
                if (f.size >= 3 && f[1].isNotBlank() && f[2].isNotBlank()) {
                    setSeq(f[1].trim(), f[2].trim())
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
