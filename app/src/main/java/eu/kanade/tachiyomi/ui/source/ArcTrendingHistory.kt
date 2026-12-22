package eu.kanade.tachiyomi.ui.source

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Local snapshots of successful, already-requested Popular page-one charts.
 * No reading history, user identifiers, network requests or invented ranks. */
internal object ArcTrendingHistory {
    data class Movement(val climb: Int = 0, val newEntry: Boolean = false) {
        // Entrants get a small boost without inventing a previous numeric rank.
        val score: Int get() = if (newEntry) 3 else climb.coerceAtLeast(0)
    }

    internal data class Snapshot(val at: Long, val chart: List<String>)
    private val week = TimeUnit.DAYS.toMillis(7)
    private val minimumGap = TimeUnit.HOURS.toMillis(6)
    private val day = TimeUnit.DAYS.toMillis(1)
    private const val PREFS = "arc_trending_history_v1"

    internal fun baseline(history: List<Snapshot>, now: Long): Snapshot? =
        history.filter { now - it.at in minimumGap..week }.minByOrNull { it.at }

    /** Compare the same source's successful first pages, before recommendation filtering. */
    fun movement(previous: List<String>, current: List<String>): Map<String, Movement> {
        if (previous.isEmpty() || current.isEmpty() ||
            minOf(previous.size, current.size) * 2 < maxOf(previous.size, current.size)) return emptyMap()
        val result = mutableMapOf<String, Movement>()
        current.forEachIndexed { index, url ->
            if (url.isBlank() || url in result) return@forEachIndexed
            val before = previous.indexOf(url)
            result[url] = when {
                before >= 0 -> Movement(climb = (before - index).coerceAtLeast(0))
                index < previous.size -> Movement(newEntry = true)
                else -> Movement()
            }
        }
        return result
    }

    /** Keep the first successful chart of each day for a stable rolling-week comparison. */
    @Synchronized
    fun observe(context: Context, charts: Map<Long, List<String>>, now: Long = System.currentTimeMillis()): Map<Pair<Long, String>, Movement> {
        val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val edit = prefs.edit()
        val result = mutableMapOf<Pair<Long, String>, Movement>()
        for ((source, chart) in charts) {
            val current = chart.take(100)
            if (current.isEmpty() || current.none(String::isNotBlank)) continue
            val key = source.toString()
            val saved = runCatching {
                val array = JSONArray(prefs.getString(key, "[]") ?: "[]")
                buildList {
                    for (i in 0 until array.length()) {
                        val row = array.optJSONObject(i) ?: continue
                        val entries = row.optJSONArray("chart") ?: continue
                        val at = row.optLong("at")
                        if (now - at !in 0L..week) continue
                        add(Snapshot(at, List(entries.length()) { entries.optString(it) }))
                    }
                }
            }.getOrDefault(emptyList()).sortedBy { it.at }
            baseline(saved, now)?.let { prior ->
                movement(prior.chart, current).forEach { (url, movement) ->
                    result[source to url] = movement
                }
            }
            val retained = if (saved.any { it.at / day == now / day }) saved
                else saved + Snapshot(now, current)
            val array = JSONArray()
            retained.takeLast(8).forEach { sample ->
                array.put(JSONObject().put("at", sample.at).put("chart", JSONArray(sample.chart)))
            }
            edit.putString(key, array.toString())
        }
        // Disabled sources can expire without being treated as missing chart entries.
        prefs.all.forEach { (key, raw) ->
            val sourceId = key.toLongOrNull()
            if ((sourceId == null || sourceId !in charts.keys) && raw is String) {
                val newest = runCatching {
                    val samples = JSONArray(raw)
                    samples.optJSONObject(samples.length() - 1)?.optLong("at") ?: 0L
                }.getOrDefault(0L)
                if (now - newest !in 0L..week) edit.remove(key)
            }
        }
        edit.apply()
        return result
    }
}
