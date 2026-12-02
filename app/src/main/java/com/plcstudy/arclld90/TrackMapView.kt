package com.plcstudy.arclld90

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * 로봇 위치 궤적 맵 (단위 mm)
 * - 두 손가락: 확대/축소,  한 손가락 드래그: 이동,  두 번 탭: 전체 보기
 */
class TrackMapView(context: Context) : View(context) {

    var onViewChanged: ((String) -> Unit)? = null

    private val trail = ArrayList<FloatArray>()
    private var pose: FloatArray? = null       // x, y, th(deg)

    var autoFit = true
        private set
    var follow = false
        private set
    private var cx = 0f
    private var cy = 0f
    private var scale = 0.05f                  // px / mm

    private val density = context.resources.displayMetrics.density
    private val gridSteps = floatArrayOf(100f, 200f, 500f, 1000f, 2000f, 5000f, 10000f, 20000f, 50000f)

    private val pGrid = Paint().apply { color = Color.parseColor("#2C3444"); strokeWidth = 1f * density }
    private val pAxis = Paint().apply { color = Color.parseColor("#6B7B98"); strokeWidth = 1.5f * density }
    private val pTrail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#4FA3FF"); strokeWidth = 2.5f * density; style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND
    }
    private val pRobot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#FF9F1C") }
    private val pRobotEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE; style = Paint.Style.STROKE; strokeWidth = 1.5f * density
    }
    private val pText = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#C8D0DE"); textSize = 13f * density
        isFakeBoldText = true
    }

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                zoom(d.scaleFactor, d.focusX, d.focusY)
                return true
            }
        })

    private val gestureDetector = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent): Boolean = true

            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (scaleDetector.isInProgress) return true
                leaveAuto()
                if (follow) { follow = false }
                cx += dx / scale
                cy -= dy / scale
                invalidate()
                emit()
                return true
            }

            override fun onDoubleTap(e: MotionEvent): Boolean {
                fit()
                return true
            }
        })

    // ---------------- 데이터 ----------------
    fun setPose(x: Float, y: Float, th: Float) {
        pose = floatArrayOf(x, y, th)
        val last = trail.lastOrNull()
        if (last == null || hypot(x - last[0], y - last[1]) > 30f) {
            trail.add(floatArrayOf(x, y))
            if (trail.size > 5000) trail.subList(0, trail.size - 5000).clear()
        }
        invalidate()
    }

    fun clearTrail() {
        trail.clear()
        invalidate()
    }

    // ---------------- 보기 조작 ----------------
    fun fit() {
        autoFit = true
        follow = false
        invalidate()
        emit()
    }

    fun zoomCenter(factor: Float) = zoom(factor, width / 2f, height / 2f)

    fun zoom(factor: Float, ax: Float, ay: Float) {
        if (width == 0) return
        leaveAuto()
        val mx = cx + (ax - width / 2f) / scale
        val my = cy - (ay - height / 2f) / scale
        scale = min(max(scale * factor, 0.002f), 5f)
        cx = mx - (ax - width / 2f) / scale
        cy = my + (ay - height / 2f) / scale
        invalidate()
        emit()
    }

    fun setFollow(on: Boolean) {
        follow = on
        if (on) leaveAuto()
        invalidate()
        emit()
    }

    private fun leaveAuto() {
        if (autoFit) {
            computeAuto()
            autoFit = false
        }
    }

    private fun computeAuto() {
        var minX = 0f; var maxX = 0f; var minY = 0f; var maxY = 0f
        fun add(x: Float, y: Float) {
            minX = min(minX, x); maxX = max(maxX, x); minY = min(minY, y); maxY = max(maxY, y)
        }
        for (p in trail) add(p[0], p[1])
        pose?.let { add(it[0], it[1]) }
        val span = max(max(maxX - minX, maxY - minY), 2000f) * 1.2f
        cx = (minX + maxX) / 2f
        cy = (minY + maxY) / 2f
        val side = min(width, height).toFloat()
        scale = if (side > 0) side / span else 0.05f
    }

    private fun emit() {
        val mode = when {
            autoFit -> "자동 맞춤"
            follow -> "로봇 따라가기"
            else -> "수동"
        }
        onViewChanged?.invoke(String.format("배율 %.1f px/m · %s", scale * 1000f / density, mode))
    }

    private fun px(x: Float) = width / 2f + (x - cx) * scale
    private fun py(y: Float) = height / 2f - (y - cy) * scale

    override fun onTouchEvent(event: MotionEvent): Boolean {
        parent?.requestDisallowInterceptTouchEvent(true)
        scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        return true
    }

    // ---------------- 그리기 ----------------
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(Color.parseColor("#1E2430"))
        val w = width.toFloat()
        val h = height.toFloat()
        val pad = 10f * density

        if (trail.isEmpty() && pose == null) {
            val msg = "위치 데이터 없음"
            canvas.drawText(msg, (w - pText.measureText(msg)) / 2f, h / 2f, pText)
            return
        }
        if (autoFit) computeAuto()
        else if (follow) pose?.let { cx = it[0]; cy = it[1] }

        // 격자 (화면상 60dp 이상 간격)
        var step = gridSteps.last()
        for (s in gridSteps) {
            if (s * scale >= 60f * density) { step = s; break }
        }
        val x0 = cx - w / 2f / scale
        val x1 = cx + w / 2f / scale
        val y0 = cy - h / 2f / scale
        val y1 = cy + h / 2f / scale
        var gx = floor(x0 / step) * step
        while (gx <= x1) { canvas.drawLine(px(gx), 0f, px(gx), h, pGrid); gx += step }
        var gy = floor(y0 / step) * step
        while (gy <= y1) { canvas.drawLine(0f, py(gy), w, py(gy), pGrid); gy += step }

        // 원점
        val ox = px(0f); val oy = py(0f); val a = 12f * density
        canvas.drawLine(ox - a, oy, ox + a, oy, pAxis)
        canvas.drawLine(ox, oy - a, ox, oy + a, pAxis)

        // 궤적
        if (trail.size > 1) {
            val path = Path()
            path.moveTo(px(trail[0][0]), py(trail[0][1]))
            for (i in 1 until trail.size) path.lineTo(px(trail[i][0]), py(trail[i][1]))
            canvas.drawPath(path, pTrail)
        }

        // 로봇 (실제 크기 약 700mm, 최소 12dp)
        pose?.let {
            val rx = px(it[0]); val ry = py(it[1])
            val r = max(12f * density, 350f * scale)
            val t = Math.toRadians(it[2].toDouble())
            val tri = Path()
            tri.moveTo(rx + r * cos(t).toFloat(), ry - r * sin(t).toFloat())
            tri.lineTo(rx + r * 0.7f * cos(t + 2.4).toFloat(), ry - r * 0.7f * sin(t + 2.4).toFloat())
            tri.lineTo(rx + r * 0.7f * cos(t - 2.4).toFloat(), ry - r * 0.7f * sin(t - 2.4).toFloat())
            tri.close()
            canvas.drawPath(tri, pRobot)
            canvas.drawPath(tri, pRobotEdge)
        }

        val unit = if (step >= 1000f) "${(step / 1000f).toInt()} m" else "${step.toInt()} mm"
        canvas.drawText("격자 $unit", pad, h - pad, pText)
        canvas.drawText("두 손가락: 확대/축소 · 드래그: 이동 · 두 번 탭: 전체", pad, pad + pText.textSize, pText)
    }
}
