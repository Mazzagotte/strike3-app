package dev.mazzagotte.strike3
import android.app.Activity
import android.graphics.*
import android.hardware.HardwareBuffer
import android.media.ImageReader
import android.os.Bundle
import android.util.Log
import dev.mazzagotte.strike3.data.Card
import dev.mazzagotte.strike3.render.*
import java.io.File
class TestFrames : Activity() {
    override fun onCreate(b: Bundle?) { super.onCreate(b); Thread { try { run() } catch (e: Throwable) { Log.e("FRAMES", "FAILED", e); File(filesDir, "frames/done").writeText("failed " + Log.getStackTraceString(e)) } }.start() }
    private fun run() {
        val dir = File(filesDir, "frames").apply { mkdirs() }
        val f = BitmapFactory.decodeFile(File(filesDir, "sources/f0.jpg").path); val k = BitmapFactory.decodeFile(File(filesDir, "sources/b0.jpg").path)
        val gold = PackRip.Painter(this, listOf(f, k), PackRip.text(Card(player = "Sample Slugger", year = "2024", setName = "Topps Chrome", parallel = "Superfractor", serial = "1/1", isAuto = true)))
        val long = PackRip.Painter(this, listOf(f), PackRip.text(Card(player = "Bartholomew Longname-Rodriguez Jr.", year = "2025", setName = "Topps Chrome Platinum Anniversary", parallel = "Black/Gold 70th Anniversary", isRookie = true, isAuto = false)))
        val r = ImageReader.newInstance(1080, 1920, PixelFormat.RGBA_8888, 2, HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE or HardwareBuffer.USAGE_GPU_COLOR_OUTPUT)
        val hr = HardwareRenderer(); val node = RenderNode("x").apply { setPosition(0, 0, 1080, 1920) }; hr.setSurface(r.surface); hr.setContentRoot(node); hr.setOpaque(true); hr.start()
        var n = 0
        for ((p, ts) in listOf(gold to listOf(.6f, 1.3f, 2.4f, 2.8f, 3.1f, 3.5f, 4.0f, 4.7f, 6.02f, 7.5f, 8.8f, 11f), long to listOf(1.3f, 2.5f, 3.3f, 3.8f, 5.9f, 7.5f))) for (t in ts) {
            val t0 = System.currentTimeMillis(); val c = node.beginRecording(); p.draw(c, t); node.endRecording()
            hr.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            val im = r.acquireNextImage(); val hb = im.hardwareBuffer!!; val bm = Bitmap.wrapHardwareBuffer(hb, null)!!.copy(Bitmap.Config.ARGB_8888, false); hb.close(); im.close()
            File(dir, "%02d.jpg".format(n++)).outputStream().use { bm.compress(Bitmap.CompressFormat.JPEG, 88, it) }; Log.i("FRAMES", "t=$t ${System.currentTimeMillis() - t0} ms")
        }
        File(dir, "done").writeText("ok " + n + " seconds " + gold.seconds + " " + long.seconds)
    }
}
