package com.plcstudy.arclld90

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import kotlin.math.hypot
import kotlin.math.min

/**
 * 가상 조이스틱.
 * onChange(x, y, active): x=-1(왼쪽)~1(오른쪽), y=-1(뒤)~1(앞), active=false 는 손을 뗀 상태.
 */
class JoystickView(context: Context) : View(context) {

    var onChange: ((Float, Float, Boolean) -> Unit)? = null

    private val density = context.resources.displayMetrics.density
    private var kx = 0f      // 노브 위치 (-1~1)
    private var ky = 0f
    private var touching = false

    private val pBase = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pRing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3f * density; color = Color.parseColor("#90A4C8")
    }
    private val pDead = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1.5f * density; color = Color.parseColor("#B0BCD4")
    }
    private val pArrow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#5C6F94") }
    private val pArrowOn = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FFA000") }
    private val pKnob = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pKnobEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f * density; color = Color.WHITE
    }
    private val pLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#33415C"); textSize = 13f * density; isFakeBoldText = true
        textAlign = Paint.Align.CENTER
    }

    /** 데드존 반경 (전체 반경 대비) */
    val deadZone = 0.25f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val side = min(w, (260 * density).toInt())
        setMeasuredDimension(w, side)
    }

    private fun radius(): Float = min(width, height) / 2f - 22f * density

    override fun onTouchEvent(e: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        val r = radius()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                var dx = (e.x - width / 2f) / r
                var dy = -(e.y - height / 2f) / r
                val m = hypot(dx, dy)
                if (m > 1f) { dx /= m; dy /= m }
                kx = dx; ky = dy
                touching = true
                onChange?.invoke(kx, ky, true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                kx = 0f; ky = 0f
                touching = false
                onChange?.invoke(0f, 0f, false)
            }
        }
        invalidate()
        return true
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val cx = width / 2f
        val cy = height / 2f
        val r = radius()

        pBase.shader = RadialGradient(cx, cy, r, Color.parseColor("#F4F7FC"), Color.parseColor("#D6DEEC"),
            Shader.TileMode.CLAMP)
        c.drawCircle(cx, cy, r, pBase)
        c.drawCircle(cx, cy, r, pRing)
        c.drawCircle(cx, cy, r * deadZone, pDead)

        // 방향 화살표 (현재 방향은 주황색)
        val fwd = touching && ky > 0 && ky >= kotlin.math.abs(kx) && hypot(kx, ky) > deadZone
        val back = touching && ky < 0 && -ky >= kotlin.math.abs(kx) && hypot(kx, ky) > deadZone
        val left = touching && kx < 0 && -kx > kotlin.math.abs(ky) && hypot(kx, ky) > deadZone
        val right = touching && kx > 0 && kx > kotlin.math.abs(ky) && hypot(kx, ky) > deadZone
        val a = 14f * density
        val d = r - 18f * density
        drawArrow(c, cx, cy - d, 0, a, if (fwd) pArrowOn else pArrow)
        drawArrow(c, cx, cy + d, 2, a, if (back) pArrowOn else pArrow)
        drawArrow(c, cx - d, cy, 3, a, if (left) pArrowOn else pArrow)
        drawArrow(c, cx + d, cy, 1, a, if (right) pArrowOn else pArrow)
        c.drawText("전진", cx, cy - d + a + 16f * density, pLabel)
        c.drawText("후진", cx, cy + d - a - 6f * density, pLabel)
        c.drawText("좌회전", cx - d + a + 24f * density, cy + 5f * density, pLabel)
        c.drawText("우회전", cx + d - a - 24f * density, cy + 5f * density, pLabel)

        // 노브
        val nx = cx + kx * r
        val ny = cy - ky * r
        val kr = r * 0.32f
        pKnob.shader = RadialGradient(nx - kr * 0.3f, ny - kr * 0.3f, kr * 1.2f,
            if (touching) Color.parseColor("#FFC24D") else Color.parseColor("#4F86E8"),
            if (touching) Color.parseColor("#E08600") else Color.parseColor("#0D2F7A"),
            Shader.TileMode.CLAMP)
        c.drawCircle(nx, ny, kr, pKnob)
        c.drawCircle(nx, ny, kr, pKnobEdge)
    }

    /** dir: 0=위, 1=오른쪽, 2=아래, 3=왼쪽 */
    private fun drawArrow(c: Canvas, x: Float, y: Float, dir: Int, s: Float, p: Paint) {
        val path = Path()
        when (dir) {
            0 -> { path.moveTo(x, y - s * 0.6f); path.lineTo(x - s * 0.7f, y + s * 0.4f); path.lineTo(x + s * 0.7f, y + s * 0.4f) }
            2 -> { path.moveTo(x, y + s * 0.6f); path.lineTo(x - s * 0.7f, y - s * 0.4f); path.lineTo(x + s * 0.7f, y - s * 0.4f) }
            3 -> { path.moveTo(x - s * 0.6f, y); path.lineTo(x + s * 0.4f, y - s * 0.7f); path.lineTo(x + s * 0.4f, y + s * 0.7f) }
            else -> { path.moveTo(x + s * 0.6f, y); path.lineTo(x - s * 0.4f, y - s * 0.7f); path.lineTo(x - s * 0.4f, y + s * 0.7f) }
        }
        path.close()
        c.drawPath(path, p)
    }
}
