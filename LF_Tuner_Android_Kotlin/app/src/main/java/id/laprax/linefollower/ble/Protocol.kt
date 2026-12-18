package id.laprax.linefollower.ble

/**
 * Protokol teks dengan robot.
 *
 * Semua pesan adalah satu baris yang diakhiri '\n', di kedua arah.
 *
 * Robot -> HP:
 *   LF1 2.0                       handshake
 *   #C n=a,b,c,... r=a,b,c,... pos=x blk=n lost=n  frame sensor (20 Hz saat stream on)
 *   #S st=RUN j=3/7 pwm=L,R base=n lost=n blk=n side=R cal=1
 *   #K ch=1 min=n max=n span=n    satu baris per kanal
 *   #K valid=0|1
 *   #R route=R,S,R side=R
 *   #P kp=.. ki=.. kd=.. base=..
 *   OK <perintah> / ERR <alasan>
 *
 * HP -> robot: perintah console yang sama dengan firmware.
 */
object Protocol {

    enum class Turn(val code: Char) {
        STRAIGHT('S'), LEFT('L'), RIGHT('R'), FINISH('F');

        companion object {
            fun of(c: Char): Turn? = entries.firstOrNull { it.code == c.uppercaseChar() }
        }
    }

    data class SensorFrame(
        val values: List<Int>,
        val raw: List<Int> = emptyList(),
        val position: Float,
        val black: Int,
        val lost: Boolean,
    )

    data class RobotStatus(
        val state: String,
        val junction: Int,
        val total: Int,
        val pwmL: Int,
        val pwmR: Int,
        val base: Int,
        val lost: Boolean,
        val black: Int,
        val side: Char,
        val calibOk: Boolean,
    )

    data class CalibRow(val channel: Int, val min: Int, val max: Int, val span: Int, val thr: Int = 420)

    data class RouteInfo(val turns: List<Turn>, val side: Char)

    data class Tuning(val kp: Float, val ki: Float, val kd: Float, val base: Int)

    data class TimingConfig(
        val pre: Int = 120,
        val tmin: Int = 140,
        val brk: Int = 50,
        val tto: Int = 2000,
        val lto: Int = 2000,
        val cd: Int = 120,
        val umin: Int = 450,
        val pause: Int = 3000,
        val roundTrip: Boolean = true,
        val turnPwm: Int = 450,
        val turnManual: Boolean = false,
        val preBrake: Boolean = true,
        val preBrakeMs: Int = 60,
    )

    data class JunctionTiming(
        val pre: Int = -1,
        val tmin: Int = -1,
        val brk: Int = -1,
        val tto: Int = -1,
        val pwm: Int = -1,
        val pbrk: Int = -1,
    ) {
        val isCustom: Boolean
            get() = pre >= 0 || tmin >= 0 || brk >= 0 || tto >= 0 || pwm >= 0 || pbrk >= 0
    }

    sealed interface Event {
        data class Hello(val version: String) : Event
        data class Sensors(val frame: SensorFrame) : Event
        data class Status(val status: RobotStatus) : Event
        data class Calib(val row: CalibRow) : Event
        data class CalibValid(val valid: Boolean) : Event
        data class Route(val info: RouteInfo) : Event
        data class TuningEvent(val tuning: Tuning) : Event
        data class TimingEvent(val config: TimingConfig) : Event
        object JunctionTimingClear : Event
        data class JunctionTimingRow(val index: Int, val timing: JunctionTiming) : Event
        data class Ok(val message: String) : Event
        data class Err(val message: String) : Event
        data class Unknown(val line: String) : Event
    }

    // ---------------------------------------------------------------- bangun

    fun setRoute(turns: List<Turn>): String =
        "route " + turns.joinToString(",") { it.code.toString() }

    fun setSide(side: Char): String = "side $side"

    fun start() = "s"

    fun calWhite() = "cal w"

    fun calBlack() = "cal b"

    fun calWhite(ch: Int) = "cal w $ch"

    fun calBlack(ch: Int) = "cal b $ch"

    fun calSet(ch: Int, min: Int, max: Int) = "cal set $ch $min $max"

    fun calThreshold(thr: Int) = "cal thr $thr"

    fun calThreshold(ch: Int, thr: Int) = "cal thr $ch $thr"

    fun calSave() = "cal save"

    fun calReset() = "cal reset"

    fun calRefresh() = "cal"

    fun tuning(kp: Float, ki: Float, kd: Float) =
        "p %s %s %s".format(fmt(kp), fmt(ki), fmt(kd))

    fun base(pwm: Int) = "b $pwm"

    fun stream(on: Boolean) = if (on) "stream on" else "stream off"

    fun saveRoute() = "route save"

    fun resetRoute() = "route reset"

    fun saveTuning() = "p save"

    fun resetTuning() = "p reset"

    fun resetAll() = "reset all"

    fun setTurnPre(ms: Int) = "pre $ms"
    fun setTurnMin(ms: Int) = "tmin $ms"
    fun setTurnBrake(ms: Int) = "brk $ms"
    fun setTurnTimeout(ms: Int) = "tto $ms"
    fun setLostTimeout(ms: Int) = "lto $ms"
    fun setCooldown(ms: Int) = "cd $ms"
    fun setUturnMin(ms: Int) = "umin $ms"
    fun setFinishPause(ms: Int) = "pause $ms"
    fun setRoundTrip(on: Boolean) = if (on) "rt 1" else "rt 0"
    fun setPreTurnBrake(on: Boolean) = if (on) "pbrk 1" else "pbrk 0"
    fun setPreTurnBrakeMs(ms: Int) = "pbrkms $ms"
    fun setTurnPwm(pwm: Int) = "t $pwm"
    fun setTurnPwmAuto() = "t auto"
    fun requestTimingConfig() = "cfg"

    fun setJunctionTiming(idx1Based: Int, t: JunctionTiming) =
        "jcfg $idx1Based ${t.pre} ${t.tmin} ${t.brk} ${t.tto} ${t.pwm} ${t.pbrk}"

    fun resetJunctionTiming(idx1Based: Int) = "jcfg reset $idx1Based"
    fun resetAllJunctionTimings() = "jcfg reset"
    fun saveJunctionTimings() = "jcfg save"
    fun requestJunctionTimings() = "jcfg"

    private fun fmt(v: Float): String {
        // Tiga desimal cukup; hindari notasi ilmiah untuk nilai kecil.
        val s = String.format(java.util.Locale.US, "%.3f", v)
        return s
    }

    // ----------------------------------------------------------------- baca

    fun parse(raw: String): Event {
        val line = raw.trim()
        if (line.isEmpty()) return Event.Unknown(line)

        return when {
            line.startsWith("LF1") -> Event.Hello(line.removePrefix("LF1").trim())
            line.startsWith("#C ") -> parseSensors(line.removePrefix("#C ")) ?: Event.Unknown(line)
            line.startsWith("#S ") -> parseStatus(line.removePrefix("#S ")) ?: Event.Unknown(line)
            line.startsWith("#K ") -> parseCalib(line.removePrefix("#K "))
            line.startsWith("#R ") -> parseRoute(line.removePrefix("#R "))
            line.startsWith("#P ") -> parseTuning(line.removePrefix("#P "))
            line.startsWith("#T ") -> parseTimingConfig(line.removePrefix("#T "))
            line.startsWith("#J ") -> parseJunctionTiming(line.removePrefix("#J "))
            line.startsWith("OK ") -> Event.Ok(line.removePrefix("OK "))
            line == "OK" -> Event.Ok("")
            line.startsWith("ERR") -> Event.Err(line.removePrefix("ERR").trim())
            else -> Event.Unknown(line)
        }
    }

    /** "n=1,2,3 r=400,500,600 pos=0.12 blk=3 lost=0" */
    private fun parseSensors(rest: String): Event.Sensors? {
        var values: List<Int>? = null
        var raw: List<Int> = emptyList()
        var pos = 0f
        var black = 0
        var lost = false

        for (token in rest.split(' ')) {
            val i = token.indexOf('=')
            if (i <= 0) continue
            val key = token.substring(0, i)
            val value = token.substring(i + 1)

            when (key) {
                "n" -> values = value.split(',').mapNotNull { it.toIntOrNull() }
                "r" -> raw = value.split(',').mapNotNull { it.toIntOrNull() }
                "pos" -> pos = value.toFloatOrNull() ?: 0f
                "blk" -> black = value.toIntOrNull() ?: 0
                "lost" -> lost = value == "1"
            }
        }

        val v = values ?: return null
        return Event.Sensors(SensorFrame(v, raw, pos, black, lost))
    }

    /** "st=RUN j=3/7 pwm=420,415 base=420 lost=0 blk=2 side=R cal=1" */
    private fun parseStatus(rest: String): Event.Status? {
        var state = "-"
        var junction = 0
        var total = 0
        var pwmL = 0
        var pwmR = 0
        var base = 0
        var lost = false
        var black = 0
        var side = 'R'
        var calib = false

        for (token in rest.split(' ')) {
            val i = token.indexOf('=')
            if (i <= 0) continue
            val key = token.substring(0, i)
            val value = token.substring(i + 1)

            when (key) {
                "st" -> state = value
                "j" -> {
                    val parts = value.split('/')
                    junction = parts.getOrNull(0)?.toIntOrNull() ?: 0
                    total = parts.getOrNull(1)?.toIntOrNull() ?: 0
                }
                "pwm" -> {
                    val parts = value.split(',')
                    pwmL = parts.getOrNull(0)?.toIntOrNull() ?: 0
                    pwmR = parts.getOrNull(1)?.toIntOrNull() ?: 0
                }
                "base" -> base = value.toIntOrNull() ?: 0
                "lost" -> lost = value == "1"
                "blk" -> black = value.toIntOrNull() ?: 0
                "side" -> side = value.firstOrNull() ?: 'R'
                "cal" -> calib = value == "1"
            }
        }

        return Event.Status(
            RobotStatus(state, junction, total, pwmL, pwmR, base, lost, black, side, calib)
        )
    }

    /** "ch=1 min=120 max=980 span=860" atau "valid=1" */
    private fun parseCalib(rest: String): Event {
        val map = rest.split(' ').mapNotNull { token ->
            val i = token.indexOf('=')
            if (i <= 0) null else token.substring(0, i) to token.substring(i + 1)
        }.toMap()

        map["valid"]?.let { return Event.CalibValid(it == "1") }

        val ch = map["ch"]?.toIntOrNull() ?: return Event.Unknown("#K $rest")
        return Event.Calib(
            CalibRow(
                channel = ch,
                min = map["min"]?.toIntOrNull() ?: 0,
                max = map["max"]?.toIntOrNull() ?: 0,
                span = map["span"]?.toIntOrNull() ?: 0,
                thr = map["thr"]?.toIntOrNull() ?: 420,
            )
        )
    }

    /** "route=R,S,R side=R" */
    private fun parseRoute(rest: String): Event {
        var turns: List<Turn> = emptyList()
        var side = 'R'

        for (token in rest.split(' ')) {
            val i = token.indexOf('=')
            if (i <= 0) continue
            val key = token.substring(0, i)
            val value = token.substring(i + 1)

            when (key) {
                "route" -> turns = value.mapNotNull { Turn.of(it) }
                "side" -> side = value.firstOrNull() ?: 'R'
            }
        }

        return Event.Route(RouteInfo(turns, side))
    }

    private fun parseTuning(rest: String): Event {
        var kp = 0f
        var ki = 0f
        var kd = 0f
        var basePwm = 0

        for (token in rest.split(' ')) {
            val i = token.indexOf('=')
            if (i <= 0) continue
            val key = token.substring(0, i)
            val value = token.substring(i + 1)

            when (key) {
                "kp" -> kp = value.toFloatOrNull() ?: 0f
                "ki" -> ki = value.toFloatOrNull() ?: 0f
                "kd" -> kd = value.toFloatOrNull() ?: 0f
                "base" -> basePwm = value.toIntOrNull() ?: 0
            }
        }

        return Event.TuningEvent(Tuning(kp, ki, kd, basePwm))
    }

    private fun parseTimingConfig(rest: String): Event {
        var cfg = TimingConfig()
        for (token in rest.split(' ')) {
            val i = token.indexOf('=')
            if (i <= 0) continue
            val key = token.substring(0, i)
            val value = token.substring(i + 1)
            when (key) {
                "pre" -> cfg = cfg.copy(pre = value.toIntOrNull() ?: cfg.pre)
                "tmin" -> cfg = cfg.copy(tmin = value.toIntOrNull() ?: cfg.tmin)
                "brk" -> cfg = cfg.copy(brk = value.toIntOrNull() ?: cfg.brk)
                "tto" -> cfg = cfg.copy(tto = value.toIntOrNull() ?: cfg.tto)
                "lto" -> cfg = cfg.copy(lto = value.toIntOrNull() ?: cfg.lto)
                "cd" -> cfg = cfg.copy(cd = value.toIntOrNull() ?: cfg.cd)
                "umin" -> cfg = cfg.copy(umin = value.toIntOrNull() ?: cfg.umin)
                "pause" -> cfg = cfg.copy(pause = value.toIntOrNull() ?: cfg.pause)
                "rt" -> cfg = cfg.copy(roundTrip = value == "1")
                "turn" -> cfg = cfg.copy(turnPwm = value.toIntOrNull() ?: cfg.turnPwm)
                "tman" -> cfg = cfg.copy(turnManual = value == "1")
                "pbrk" -> cfg = cfg.copy(preBrake = value == "1")
                "pbrkms" -> cfg = cfg.copy(preBrakeMs = value.toIntOrNull() ?: cfg.preBrakeMs)
            }
        }
        return Event.TimingEvent(cfg)
    }

    private fun parseJunctionTiming(rest: String): Event {
        val trimmed = rest.trim()
        if (trimmed == "clear") return Event.JunctionTimingClear
        val map = trimmed.split(' ').mapNotNull { token ->
            val i = token.indexOf('=')
            if (i <= 0) null else token.substring(0, i) to token.substring(i + 1)
        }.toMap()
        val idx = map["i"]?.toIntOrNull() ?: return Event.Unknown("#J $rest")
        return Event.JunctionTimingRow(
            index = idx,
            timing = JunctionTiming(
                pre = map["pre"]?.toIntOrNull() ?: -1,
                tmin = map["tmin"]?.toIntOrNull() ?: -1,
                brk = map["brk"]?.toIntOrNull() ?: -1,
                tto = map["tto"]?.toIntOrNull() ?: -1,
                pwm = map["pwm"]?.toIntOrNull() ?: -1,
                pbrk = map["pbrk"]?.toIntOrNull() ?: -1,
            )
        )
    }
}