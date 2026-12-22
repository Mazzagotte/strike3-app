package dev.mazzagotte.strike3.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Collections
import java.util.WeakHashMap

/** Everything needed to redraw a post exactly as it was saved. */
data class EditParams(
    val mode: PhotoMode = PhotoMode.BLACK,
    val tag: String = "",
    val feather: Float = 100f,
    val enhance: Boolean = true,
    val sharpen: Boolean = true,
    /** Clockwise turn applied to the photo: 0, 90, 180 or 270 */
    val rotation: Int = 0,
    val brightness: Float = 1f,
    val lighten: Boolean = true,
    val reflect: Boolean = false,
    val placement: Placement = Placement(),
    /** Card badges shown on the post, e.g. AUTO, RELIC, RC, 1ST, 25/50 */
    val badges: List<String> = emptyList(),
) {
    fun toJson(): String = JSONObject().apply {
        put("mode", mode.name)
        put("tag", tag)
        put("feather", feather.toDouble())
        put("enhance", enhance)
        put("sharpen", sharpen)
        put("rotation", rotation)
        put("brightness", brightness.toDouble())
        put("lighten", lighten)
        put("reflect", reflect)
        put("scale", placement.scale.toDouble())
        put("dx", placement.dx.toDouble())
        put("dy", placement.dy.toDouble())
        put("badges", JSONArray(badges))
    }.toString()

    companion object {
        fun fromJson(s: String?): EditParams {
            if (s.isNullOrBlank()) return EditParams()
            return try {
                val o = JSONObject(s)
                EditParams(
                    mode = runCatching { PhotoMode.valueOf(o.optString("mode")) }.getOrDefault(PhotoMode.BLACK),
                    tag = o.optString("tag"),
                    feather = o.optDouble("feather", 100.0).toFloat(),
                    enhance = o.optBoolean("enhance", true),
                    sharpen = o.optBoolean("sharpen", false),
                    rotation = o.optInt("rotation", 0),
                    brightness = o.optDouble("brightness", 1.0).toFloat(),
                    lighten = o.optBoolean("lighten", true),
                    reflect = o.optBoolean("reflect", false),
                    placement = Placement(
                        scale = o.optDouble("scale", 1.0).toFloat(),
                        dx = o.optDouble("dx", 0.0).toFloat(),
                        dy = o.optDouble("dy", 0.0).toFloat(),
                    ),
                    badges = o.optJSONArray("badges")?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList(),
                )
            } catch (_: Exception) {
                EditParams()
            }
        }
    }
}

/** App-private photo copies (not in the gallery) used for re-editing and exports. */
object SourceStore {
    private fun dir(context: Context) = File(context.filesDir, "sources").apply { mkdirs() }

    fun save(context: Context, bmp: Bitmap, name: String, png: Boolean = false): String {
        val file = File(dir(context), if (png) "$name.png" else "$name.jpg")
        file.outputStream().use {
            bmp.compress(if (png) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG, 95, it)
        }
        crops.remove(bmp)?.let { saveAdjust(file.absolutePath, it) }
        return file.absolutePath
    }

    /** Where the holder is in a new photo that isn't saved yet; [save] writes it down. */
    private val crops = Collections.synchronizedMap(WeakHashMap<Bitmap, Adjust>())
    fun remember(bmp: Bitmap, a: Adjust) { crops[bmp] = a }

    /** The photo for a post: squared up, with the space around the holder that posts fade out and size from. */
    fun loadForPost(path: String?): Bitmap? = loadRaw(path)?.let { b ->
        adjustOf(path)?.let { PhotoFix.apply(b, it, if (it.old || it.q == Adjust.WHOLE) 0f else PhotoTools.TRIM_MARGIN) } ?: b
    }

    fun load(path: String?): Bitmap? = loadRaw(path)?.let { b -> adjustOf(path)?.let { PhotoFix.apply(b, it) } ?: b }

    /** The photo as it was saved, without its adjustment. */
    fun loadRaw(path: String?): Bitmap? {
        if (path.isNullOrBlank()) return null
        val f = File(path)
        if (!f.exists()) return null
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inMutable = true })
    }

    // ---- Turn, level and crop, kept in a small file beside the photo ----

    /** Goes up whenever an adjustment changes, so pictures on screen know to reload. */
    var version by mutableIntStateOf(0)
        private set

    private fun adjustFile(path: String) = File("$path.fix")

    fun adjustOf(path: String?): Adjust? {
        if (path.isNullOrBlank()) return null
        val f = adjustFile(path)
        return if (f.exists()) runCatching { Adjust.fromJson(f.readText()) }.getOrNull() else null
    }

    fun saveAdjust(path: String, a: Adjust) {
        if (a.isNothing) adjustFile(path).delete() else adjustFile(path).writeText(a.toJson())
        version++
    }

    /** Smaller copy for thumbnails (decodes at roughly [maxSide] instead of full size). */
    fun loadScaled(path: String?, maxSide: Int): Bitmap? =
        loadRawScaled(path, maxSide)?.let { b -> adjustOf(path)?.let { PhotoFix.apply(b, it) } ?: b }

    fun loadRawScaled(path: String?, maxSide: Int): Bitmap? {
        if (path.isNullOrBlank() || !File(path).exists()) return null
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
        return BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    fun delete(path: String?) {
        if (!path.isNullOrBlank()) {
            File(path).delete()
            adjustFile(path).delete()
        }
    }
}
