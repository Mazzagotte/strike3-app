import dev.mazzagotte.strike3.render.CardFinder
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.File
import javax.imageio.ImageIO
import kotlin.math.*
fun px(b: BufferedImage) = b.getRGB(0, 0, b.width, b.height, null, 0, b.width)
fun turnQ(b: BufferedImage, q: Int): BufferedImage { var o=b; repeat(q){ val n=BufferedImage(o.height,o.width,1); for(y in 0 until o.height) for(x in 0 until o.width) n.setRGB(o.height-1-y,x,o.getRGB(x,y)); o=n }; return o }
fun level(b: BufferedImage, a: Float): Pair<BufferedImage, FloatArray> {
    val rad=abs(a)*PI/180; val W=(b.width*cos(rad)+b.height*sin(rad)); val H=(b.height*cos(rad)+b.width*sin(rad))
    val o=BufferedImage(W.toInt(),H.toInt(),1); val g=o.createGraphics(); g.color=Color(b.getRGB(2,2)); g.fillRect(0,0,o.width,o.height)
    g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_BILINEAR)
    g.translate(W/2,H/2); g.rotate(a*PI/180); g.translate(-b.width/2.0,-b.height/2.0); g.drawImage(b,0,0,null); return o to floatArrayOf(W.toFloat(),H.toFloat())
}
fun main() {
    var bad=0; var cut=0; var loose=0; var none=0; var tab=0; var tabs=0; val t0=System.currentTimeMillis(); var n=0
    for (line in File("testdata/list.txt").readLines().filter{it.isNotBlank()}) {
        val f=line.split(" "); val b=ImageIO.read(File("testdata/"+f[0])); n++
        val a=CardFinder.tilt(px(b),b.width,b.height); val err=a-f[1].toFloat(); if (abs(err)>.8f) { bad++; println("TILT ${f[0]} got $a want ${f[1]}") }
        val (lv,s)=level(b,a); val box=CardFinder.box(px(lv),lv.width,lv.height)
        val k=500f/900; val hw=f[4].toFloat()*k; val hh=f[5].toFloat()*k; val dx=(f[2].toFloat()*k+hw/2)-b.width/2; val dy=(f[3].toFloat()*k+hh/2)-b.height/2
        val r=a*PI/180; val X=(s[0]/2+dx*cos(r)-dy*sin(r)).toFloat(); val Y=(s[1]/2+dx*sin(r)+dy*cos(r)).toFloat()
        if (box==null) none++ else {
            val c=maxOf(box.l*s[0]-(X-hw/2), box.t*s[1]-(Y-hh/2), X+hw/2-box.r*s[0], Y+hh/2-box.b*s[1]); val lo=maxOf(X-hw/2-box.l*s[0], Y-hh/2-box.t*s[1], box.r*s[0]-X-hw/2, box.b*s[1]-Y-hh/2)
            if (c>.02*s[1]) { cut++; println("CUT ${f[0]} ${c.toInt()}px") }; if (lo>.05*s[1]) loose++
            if (f[6]=="1") { tabs++; val L=max(0,(box.l*lv.width).toInt()); val T=max(0,(box.t*lv.height).toInt()); val card=lv.getSubimage(L,T,min(lv.width-L,((box.r-box.l)*lv.width).toInt()),min(lv.height-T,((box.b-box.t)*lv.height).toInt()))
                val q=n%4; val side=CardFinder.tabSide(px(turnQ(card,q)),turnQ(card,q).width,turnQ(card,q).height); if (side==q) tab++ else if (side!=null) println("WRONG TAB ${f[0]} q$q got $side") }
        }
    }
    println("RESULT $n photos: tilt off $bad, holder cut $cut, loose $loose, left alone $none, tab right $tab of $tabs, ${(System.currentTimeMillis()-t0)/n} ms each")
    for (i in 0..3) { val b=ImageIO.read(File("testdata/r$i.jpg")); println("REAL $i tilt ${CardFinder.tilt(px(b),b.width,b.height)} box ${CardFinder.box(px(b),b.width,b.height)} tab ${CardFinder.tabSide(px(b),b.width,b.height)}") }
}
