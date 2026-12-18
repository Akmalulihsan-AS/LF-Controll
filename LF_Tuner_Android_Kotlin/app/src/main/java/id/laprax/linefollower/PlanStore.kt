package id.laprax.linefollower

import android.content.Context
import id.laprax.linefollower.ble.Protocol.JunctionTiming
import id.laprax.linefollower.ble.Protocol.Turn
import org.json.JSONArray
import org.json.JSONObject

data class SavedPlan(
    val id: String,
    val name: String,
    val side: Char,
    val route: List<Turn>,
    val junctionTimings: Map<Int, JunctionTiming> = emptyMap(),
)

class PlanStore(context: Context) {

    private val prefs = context.getSharedPreferences("lf_saved_plans", Context.MODE_PRIVATE)

    fun loadAll(): List<SavedPlan> {
        val raw = prefs.getString(KEY_PLANS, null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optString("id")
                    if (id.isBlank()) continue
                    val name = o.optString("name").ifBlank { "Plan ${i + 1}" }
                    val side = o.optString("side", "R").firstOrNull() ?: 'R'
                    val routeStr = o.optString("route", "")
                    val route = routeStr.mapNotNull { Turn.of(it) }
                    if (route.isEmpty()) continue

                    val jMap = mutableMapOf<Int, JunctionTiming>()
                    val jObj = o.optJSONObject("jtim")
                    if (jObj != null) {
                        val keys = jObj.keys()
                        while (keys.hasNext()) {
                            val k = keys.next()
                            val idx = k.toIntOrNull() ?: continue
                            val t = jObj.optJSONObject(k) ?: continue
                            val jt = JunctionTiming(
                                pre = t.optInt("pre", -1),
                                tmin = t.optInt("tmin", -1),
                                brk = t.optInt("brk", -1),
                                tto = t.optInt("tto", -1),
                                pwm = t.optInt("pwm", -1),
                                pbrk = t.optInt("pbrk", -1),
                            )
                            if (jt.isCustom) jMap[idx] = jt
                        }
                    }

                    add(SavedPlan(id = id, name = name, side = side, route = route, junctionTimings = jMap))
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun saveAll(plans: List<SavedPlan>) {
        val arr = JSONArray()
        plans.forEach { p ->
            val o = JSONObject()
            o.put("id", p.id)
            o.put("name", p.name)
            o.put("side", p.side.toString())
            o.put("route", p.route.joinToString(",") { it.code.toString() })
            val jObj = JSONObject()
            p.junctionTimings.forEach { (idx, jt) ->
                if (jt.isCustom) {
                    val t = JSONObject()
                    t.put("pre", jt.pre)
                    t.put("tmin", jt.tmin)
                    t.put("brk", jt.brk)
                    t.put("tto", jt.tto)
                    t.put("pwm", jt.pwm)
                    t.put("pbrk", jt.pbrk)
                    jObj.put(idx.toString(), t)
                }
            }
            o.put("jtim", jObj)
            arr.put(o)
        }
        prefs.edit().putString(KEY_PLANS, arr.toString()).apply()
    }

    companion object {
        private const val KEY_PLANS = "plans_json"
    }
}
