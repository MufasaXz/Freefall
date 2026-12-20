package dev.mufasaxz.skydive

import android.content.Context
import android.graphics.*
import android.view.View
import android.animation.ValueAnimator
import kotlin.math.*

fun Context.dp(v:Int)=(resources.displayMetrics.density*v).roundToInt()
val spectrum=intArrayOf(0xff6edfff.toInt(),0xff6887ff.toInt(),0xffb879ff.toInt(),
    0xffff8ad5.toInt(),0xffffbb99.toInt(),0xff8a83ff.toInt(),0xff6edfff.toInt())

abstract class Motion(c:Context):View(c) {
    val paint=Paint(Paint.ANTI_ALIAS_FLAG)
    var time=0f
    override fun onDraw(canvas:Canvas) {
        if(ValueAnimator.areAnimatorsEnabled()) {
            time=(android.os.SystemClock.uptimeMillis()%600000L)/1000f
            postInvalidateOnAnimation()
        }
        drawFrame(canvas,width.toFloat(),height.toFloat())
    }
    abstract fun drawFrame(canvas:Canvas,w:Float,h:Float)
}

class Aurora(c:Context):Motion(c) {
    var live=false
    override fun drawFrame(canvas:Canvas,w:Float,h:Float) {
        val x=w/2
        val y=h/2
        val r=min(x,y)*.68f
        if(r<1) return
        paint.style=Paint.Style.FILL
        paint.shader=RadialGradient(x,y,r*1.62f,intArrayOf(0x99373377.toInt(),0x55282465,0x0012165c),null,Shader.TileMode.CLAMP)
        canvas.drawCircle(x,y,r*1.62f,paint)
        val t=time*(if(live) 1.7f else .62f)
        paint.shader=SweepGradient(x,y,spectrum,null).apply {
            setLocalMatrix(Matrix().apply { setRotate(t*39,x,y) })
        }
        paint.style=Paint.Style.STROKE
        val path=Path()
        for(i in 0..25) {
            path.rewind()
            val u=i/25f
            for(j in 0..140) {
                val a=j*.044879895f
                val d=r*(.85f+u*.22f+.14f*sin(3*a+t+u*3)+.065f*cos(a*5-t*1.38f+u))
                val px=x+cos(a)*d
                val py=y+sin(a)*d
                if(j==0) path.moveTo(px,py) else path.lineTo(px,py)
            }
            path.close()
            paint.alpha=if(i%8==0) 220 else 78
            paint.strokeWidth=r*.009f
            canvas.drawPath(path,paint)
        }
        paint.shader=null
        paint.color=Color.WHITE
        paint.strokeCap=Paint.Cap.ROUND
        paint.strokeWidth=r*.055f
        for(i in -3..3) {
            val length=r*(.07f+(.24f-.065f*abs(i))*(.6f+.4f*sin(t*5+i*1.5f)))
            canvas.drawLine(x+i*r*.105f,y-length,x+i*r*.105f,y+length,paint)
        }
        paint.strokeCap=Paint.Cap.BUTT
    }
}

class Edge(c:Context):Motion(c) {
    var box:Rect?=null
    var caption=""
    var ink: String?=null
    override fun drawFrame(canvas:Canvas,w:Float,h:Float) {
        val s=resources.displayMetrics.density
        val p=paint
        p.shader=SweepGradient(w/2,h/2,spectrum,null).apply {
            setLocalMatrix(Matrix().apply { setRotate(time*72,w/2,h/2) })
        }
        p.style=Paint.Style.STROKE
        for(i in 10 downTo 1) {
            p.alpha=if(i==1) 255 else 10+(10-i)*3
            p.strokeWidth=s*i*(3.7f+sin(time*4)*.8f)
            canvas.drawRoundRect(0f,0f,w,h,28*s,28*s,p)
        }
        p.alpha=255
        p.strokeWidth=s*3
        box?.let {
            val rect=RectF(it).apply { inset(-5*s,-5*s) }
            canvas.drawRoundRect(rect,14*s,14*s,p)
            val y=if(rect.top>125*s) rect.top-10*s else rect.bottom+10*s
            val dir=if(rect.top>125*s) -1 else 1
            val x=rect.centerX().coerceIn(50*s,w-50*s)
            canvas.drawLine(x,y,x+23*s,y+dir*(50+sin(time*4)*4)*s,p)
            canvas.drawLine(x,y,x+18*s,y+dir*10*s,p)
            canvas.drawLine(x,y,x-5*s,y+dir*19*s,p)
        }
        ink?.let {
            p.style=Paint.Style.FILL
            p.textAlign=Paint.Align.CENTER
            p.textSize=28*s
            p.textSize*=min(1f,(w-52*s)/p.measureText(it).coerceAtLeast(1f))
            canvas.drawText(it,w/2,h*.45f,p)
        }
        p.shader=null
        if(caption.isNotBlank()) {
            p.style=Paint.Style.FILL
            p.textAlign=Paint.Align.CENTER
            p.textSize=14*s
            val line=caption.take(40)
            val dx=p.measureText(line)/2+18*s
            p.color=0xee151423.toInt()
            val y=if((box?.centerY()?:0)>h*.7f) 90*s else h-96*s
            canvas.drawRoundRect(w/2-dx,y-21*s,w/2+dx,y+21*s,22*s,22*s,p)
            p.color=Color.WHITE
            canvas.drawText(line,w/2,y+5*s,p)
        }
    }
}
