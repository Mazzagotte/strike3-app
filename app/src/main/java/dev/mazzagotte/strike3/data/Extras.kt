package dev.mazzagotte.strike3.data

import android.content.Context
import dev.mazzagotte.strike3.util.Duplicates
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A card you're hunting. Blank fields mean "any". */
data class Wanted(
    val id: Long = System.currentTimeMillis(),
    val player: String = "",
    val year: String = "",
    val setName: String = "",
    val cardNumber: String = "",
    val parallel: String = "",
    val note: String = "",
) {
    val title: String get() = player.ifBlank { "Any player" }
    val subtitle: String
        get() = listOf(year, setName, cardNumber.takeIf { it.isNotBlank() }?.let { "#$it" }.orEmpty(), parallel)
            .filter { it.isNotBlank() }.joinToString(" ")

    /**
     * Is [c] this card? true = everything asked for agrees, false = it could be, but [c] doesn't say
     * (no year read, for example), null = no.
     */
    fun matches(c: Card): Boolean? {
        var sure = true
        fun agrees(want: String, have: String, same: (String, String) -> Boolean): Boolean {
            if (want.isBlank()) return true
            if (have.isBlank()) { sure = false; return true }
            return same(want, have)
        }
        val words = { s: String -> s.lowercase().split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() } }
        // Player or card number has to really match, or everything would "maybe" match
        val anchor = (player.isNotBlank() && Duplicates.name(player) == Duplicates.name(c.player)) ||
            (cardNumber.isNotBlank() && Duplicates.number(cardNumber) == Duplicates.number(c.cardNumber))
        if (!anchor) return null
        val ok = agrees(player, c.player) { a, b -> Duplicates.name(a) == Duplicates.name(b) } &&
            agrees(year, c.year) { a, b -> a.trim() == b.trim() } &&
            agrees(setName, c.setName) { a, b -> words(b).containsAll(words(a)) } &&
            agrees(cardNumber, c.cardNumber) { a, b -> Duplicates.number(a) == Duplicates.number(b) } &&
            agrees(parallel, c.parallel) { a, b -> words(b).containsAll(words(a)) }
        return if (ok) sure else null
    }
}

/**
 * The display case (up to nine cards, in order) and the chase list. Kept apart from the card log,
 * and included in the Drive backup.
 */
class Extras(context: Context, private val changed: () -> Unit) {
    private val prefs = context.getSharedPreferences("extras", Context.MODE_PRIVATE)

    private val _case = MutableStateFlow(readIds(prefs.getString("case", null)))
    val displayCase: StateFlow<List<Long>> = _case

    private val _chase = MutableStateFlow(readWanted(prefs.getString("chase", null)))
    val chase: StateFlow<List<Wanted>> = _chase

    fun setCase(ids: List<Long>) {
        val v = ids.distinct().take(CASE_SIZE)
        _case.value = v
        prefs.edit().putString("case", JSONArray(v).toString()).apply()
        changed()
    }

    fun saveWanted(w: Wanted) = setChase(
        if (_chase.value.any { it.id == w.id }) _chase.value.map { if (it.id == w.id) w else it } else listOf(w) + _chase.value,
    )

    fun removeWanted(w: Wanted) = setChase(_chase.value.filter { it.id != w.id })

    private fun setChase(v: List<Wanted>) {
        _chase.value = v
        prefs.edit().putString("chase", toJson(v).toString()).apply()
        changed()
    }

    fun toBackup(root: JSONObject) {
        root.put("displayCase", JSONArray(_case.value))
        root.put("chaseList", toJson(_chase.value))
    }

    /** Puts back what a backup has; anything already here is kept. */
    fun restore(root: JSONObject) {
        val ids = readIds(root.optJSONArray("displayCase")?.toString())
        if (_case.value.isEmpty() && ids.isNotEmpty()) setCase(ids)
        val have = _chase.value.map { it.id }.toSet()
        val more = readWanted(root.optJSONArray("chaseList")?.toString()).filter { it.id !in have }
        if (more.isNotEmpty()) setChase(_chase.value + more)
    }

    private fun readIds(s: String?): List<Long> = runCatching {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).map { a.getLong(it) }
    }.getOrDefault(emptyList())

    private fun readWanted(s: String?): List<Wanted> = runCatching {
        val a = JSONArray(s ?: "[]")
        (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Wanted(
                o.getLong("id"), o.optString("player"), o.optString("year"), o.optString("setName"),
                o.optString("cardNumber"), o.optString("parallel"), o.optString("note"),
            )
        }
    }.getOrDefault(emptyList())

    private fun toJson(list: List<Wanted>) = JSONArray().apply {
        list.forEach { w ->
            put(
                JSONObject().put("id", w.id).put("player", w.player).put("year", w.year).put("setName", w.setName)
                    .put("cardNumber", w.cardNumber).put("parallel", w.parallel).put("note", w.note),
            )
        }
    }

    companion object {
        const val CASE_SIZE = 9
    }
}
