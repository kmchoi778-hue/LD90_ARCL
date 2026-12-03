package com.plcstudy.arclld90

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), ArclClient.Listener {

    private val main = Handler(Looper.getMainLooper())
    private lateinit var prefs: SharedPreferences
    private val client = ArclClient(this)

    // 색상
    private val cPrimary = Color.parseColor("#1565C0")
    private val cPrimaryDark = Color.parseColor("#0D2F7A")
    private val cText = Color.parseColor("#111111")
    private val cSub = Color.parseColor("#555555")
    private val cBg = Color.parseColor("#EEF1F6")
    private val cOk = Color.parseColor("#2E9E44")
    private val cWarn = Color.parseColor("#D9A400")
    private val cErr = Color.parseColor("#C62828")

    // 상단
    private lateinit var topBar: LinearLayout
    private lateinit var tvConn: TextView
    private lateinit var btnConn: Button

    // 접속 설정
    private lateinit var edIp: EditText
    private lateinit var edPort: EditText
    private lateinit var edPw: EditText
    private lateinit var cbReconnect: CheckBox
    private lateinit var spPoll: Spinner

    // 상태
    private lateinit var tvStatus: TextView
    private lateinit var tvExt: TextView
    private lateinit var pbSoc: ProgressBar
    private lateinit var tvSoc: TextView
    private lateinit var tvLoc: TextView
    private lateinit var tvLocScore: TextView
    private lateinit var tvTemp: TextView
    private lateinit var tvDock: TextView
    private lateinit var tvLast: TextView

    // 맵
    private lateinit var map: TrackMapView
    private lateinit var tvMapInfo: TextView
    private lateinit var cbFollow: CheckBox

    // 제어
    private lateinit var goalBox: LinearLayout
    private lateinit var spRoute: Spinner
    private val routes = ArrayList<String>()
    private lateinit var routeAdapter: ArrayAdapter<String>
    private lateinit var edX: EditText
    private lateinit var edY: EditText
    private lateinit var edTh: EditText
    private lateinit var edSay: EditText

    // 터미널
    private lateinit var tvLog: TextView
    private lateinit var svLog: ScrollView
    private lateinit var edCmd: EditText
    private lateinit var cbHideStatus: CheckBox
    private var logLines = 0

    // 탭
    private val tabButtons = ArrayList<TextView>()
    private val tabPages = ArrayList<View>()

    // 목록 수집
    private var collectKind: String? = null
    private val collectList = ArrayList<String>()

    private var userDisconnect = false

    // 수동 조작 (누르는 동안 이동)
    private var jogCmd: String? = null
    private lateinit var spJogSpeed: Spinner
    private lateinit var tvJog: TextView
    private var jogKind = 0          // 0 없음, 1 전진, 2 후진, 3 좌회전, 4 우회전
    private var jogWarned = false
    private val jogSpeeds = intArrayOf(100, 200, 300, 500)          // mm/s
    private val JOG_REPEAT_MS = 800L
    private val jogRunnable = object : Runnable {
        override fun run() {
            val c = jogCmd ?: return
            if (client.state != ArclClient.State.CONNECTED) { jogCmd = null; return }
            client.send(c)
            main.postDelayed(this, JOG_REPEAT_MS)
        }
    }
    private var pollMs = 1000L
    private val pollIntervals = longArrayOf(500, 1000, 2000, 5000)

    private val statusKeys = listOf("Status:", "DockingState:", "ExtendedStatusForHumans:",
        "StateOfCharge:", "Location:", "LocalizationScore:", "Temperature:")

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (client.state == ArclClient.State.CONNECTED) {
                client.send("status")
                main.postDelayed(this, pollMs)
            }
        }
    }

    // =====================================================================
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("arcl", Context.MODE_PRIVATE)
        setContentView(buildUi())
        applyInsets()
        setConnUi(ArclClient.State.DISCONNECTED)
        selectTab(0)
        if (!prefs.getBoolean("noticeShown", false)) showSafetyNotice()
    }

    override fun onPause() {
        stopJog()          // 앱이 가려지면 수동 이동 즉시 정지
        super.onPause()
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        client.shutdown()
        super.onDestroy()
    }

    // =====================================================================
    // 화면 구성
    // =====================================================================
    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun lp(w: Int, h: Int, weight: Float = 0f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(w, h, weight)

    private val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
    private val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

    private fun text(s: String, size: Float = 15f, bold: Boolean = false, color: Int = cText): TextView =
        TextView(this).apply {
            text = s
            setTextSize(TypedValue.COMPLEX_UNIT_SP, size)
            setTextColor(color)
            if (bold) typeface = Typeface.DEFAULT_BOLD
        }

    private fun roundBg(color: Int, radiusDp: Int = 10, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(1), strokeColor)
        }

    private fun button(label: String, color: Int = cPrimary, textColor: Int = Color.WHITE,
                       onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(textColor)
            background = roundBg(color, 8)
            minHeight = dp(46)
            stateListAnimator = null
            setOnClickListener { onClick() }
        }

    private fun edit(hint: String, value: String, type: Int): EditText =
        EditText(this).apply {
            this.hint = hint
            setText(value)
            inputType = type
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            setTextColor(cText)
            setSingleLine(true)
            background = roundBg(Color.WHITE, 6, Color.parseColor("#B8BEC8"))
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }

    private fun card(title: String): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundBg(Color.WHITE, 12)
            elevation = dp(2).toFloat()
            setPadding(dp(14), dp(12), dp(14), dp(14))
            layoutParams = lp(MATCH, WRAP).apply { setMargins(dp(10), dp(8), dp(10), dp(4)) }
            addView(text(title, 16f, true, cPrimaryDark).apply { setPadding(0, 0, 0, dp(8)) })
        }

    private fun row(vararg views: View, gap: Int = 8): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            views.forEachIndexed { i, v ->
                val p = (v.layoutParams as? LinearLayout.LayoutParams) ?: lp(0, WRAP, 1f)
                if (i > 0) p.leftMargin = dp(gap)
                addView(v, p)
            }
            layoutParams = lp(MATCH, WRAP).apply { topMargin = dp(6) }
        }

    private fun kv(label: String, value: TextView): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
            addView(text(label, 15f, false, cSub), lp(dp(108), WRAP))
            addView(value, lp(0, WRAP, 1f))
        }

    private fun value(): TextView = text("-", 16f, true)

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(cBg)
        }

        // ---- 상단 바
        topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(cPrimaryDark)
            setPadding(dp(14), dp(10), dp(10), dp(10))
        }
        val titleBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        titleBox.addView(text("PLC STUDY", 12f, true, Color.parseColor("#FFD23F")))
        titleBox.addView(text("LD90 ARCL 모니터", 18f, true, Color.WHITE))
        tvConn = text("● 미접속", 14f, true, Color.parseColor("#FF8A80"))
        btnConn = button("접속", Color.parseColor("#FFC107"), cText) { toggleConnect() }
        topBar.addView(titleBox, lp(0, WRAP, 1f))
        topBar.addView(tvConn, lp(WRAP, WRAP).apply { rightMargin = dp(10) })
        topBar.addView(btnConn, lp(dp(96), dp(44)))
        root.addView(topBar, lp(MATCH, WRAP))

        // ---- 탭
        val tabs = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.WHITE)
        }
        listOf("상태", "맵", "제어", "터미널").forEachIndexed { i, name ->
            val t = text(name, 16f, true, cSub).apply {
                gravity = Gravity.CENTER
                setPadding(0, dp(12), 0, dp(12))
                setOnClickListener { selectTab(i) }
            }
            tabButtons.add(t)
            tabs.addView(t, lp(0, WRAP, 1f))
        }
        root.addView(tabs, lp(MATCH, WRAP))

        // ---- 페이지
        val pages = FrameLayout(this)
        tabPages.add(buildStatusPage())
        tabPages.add(buildMapPage())
        tabPages.add(buildControlPage())
        tabPages.add(buildTerminalPage())
        tabPages.forEach { pages.addView(it, FrameLayout.LayoutParams(MATCH, MATCH)) }
        root.addView(pages, lp(MATCH, 0, 1f))

        // ---- 하단 정지 버튼 (항상 표시)
        val stopBar = LinearLayout(this).apply {
            setBackgroundColor(Color.WHITE)
            setPadding(dp(10), dp(8), dp(10), dp(8))
        }
        val btnStop = button("■  정지 (stop)", cErr) { cmd("stop") }.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
        }
        stopBar.addView(btnStop, lp(MATCH, dp(60)))
        root.addView(stopBar, lp(MATCH, WRAP))
        root.addView(text("© PLC STUDY  |  youtube.com/@plcstudy", 11f, false, cSub).apply {
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            setPadding(0, 0, 0, dp(4))
        }, lp(MATCH, WRAP))
        return root
    }

    private fun scrollPage(vararg cards: View): ScrollView {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(12))
        }
        cards.forEach { col.addView(it) }
        return ScrollView(this).apply {
            isFillViewport = true
            addView(col)
        }
    }

    // ---------------- 상태 탭
    private fun buildStatusPage(): View {
        val conn = card("접속 설정")
        edIp = edit("로봇 IP", prefs.getString("ip", "192.168.1.100") ?: "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI)
        edPort = edit("포트", prefs.getInt("port", 7171).toString(), InputType.TYPE_CLASS_NUMBER)
        edPw = edit("비밀번호", prefs.getString("pw", "") ?: "", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        conn.addView(row(edIp.apply { layoutParams = lp(0, WRAP, 2.2f) }, edPort.apply { layoutParams = lp(0, WRAP, 1f) }))
        conn.addView(row(edPw))
        cbReconnect = CheckBox(this).apply {
            text = "끊기면 자동 재접속"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(cText)
            isChecked = prefs.getBoolean("reconnect", true)
        }
        spPoll = Spinner(this)
        spPoll.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            pollIntervals.map { "조회 ${it}ms" })
        spPoll.setSelection(prefs.getInt("pollIdx", 1).coerceIn(0, pollIntervals.size - 1))
        spPoll.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                pollMs = pollIntervals[pos]
                prefs.edit().putInt("pollIdx", pos).apply()
                restartPoll()
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        conn.addView(row(cbReconnect.apply { layoutParams = lp(0, WRAP, 1.3f) }, spPoll))

        val st = card("로봇 상태")
        tvStatus = text("-", 19f, true, cPrimaryDark)
        tvExt = value()
        pbSoc = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            minimumHeight = dp(18)
        }
        tvSoc = text("-", 16f, true)
        val socRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(pbSoc, lp(0, dp(18), 1f))
            addView(tvSoc, lp(dp(78), WRAP).apply { leftMargin = dp(8) })
        }
        tvLoc = value(); tvLocScore = value(); tvTemp = value(); tvDock = value(); tvLast = value()
        st.addView(kv("상태", tvStatus))
        st.addView(kv("상세", tvExt))
        st.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(5), 0, dp(5))
            addView(text("배터리", 15f, false, cSub), lp(dp(108), WRAP))
            addView(socRow, lp(0, WRAP, 1f))
        })
        st.addView(kv("위치 (x,y,θ)", tvLoc))
        st.addView(kv("위치추정 점수", tvLocScore))
        st.addView(kv("온도", tvTemp))
        st.addView(kv("도킹", tvDock))
        st.addView(kv("최근 이벤트", tvLast))
        return scrollPage(conn, st)
    }

    // ---------------- 맵 탭
    private fun buildMapPage(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(6))
        }
        map = TrackMapView(this)
        tvMapInfo = text("배율 - · 자동 맞춤", 14f, true, cSub)
        map.onViewChanged = { s ->
            tvMapInfo.text = s
            if (!map.follow && cbFollow.isChecked) cbFollow.isChecked = false
        }
        col.addView(map, lp(MATCH, 0, 1f))
        cbFollow = CheckBox(this).apply {
            text = "로봇 따라가기"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setTextColor(cText)
            setOnCheckedChangeListener { _, on -> if (on != map.follow) map.setFollow(on) }
        }
        col.addView(row(
            button("＋ 확대") { map.zoomCenter(1.5f) },
            button("－ 축소") { map.zoomCenter(1f / 1.5f) },
            button("전체 보기") { cbFollow.isChecked = false; map.fit() },
            gap = 6))
        col.addView(row(
            cbFollow,
            button("궤적 지우기", Color.parseColor("#607D8B")) { map.clearTrail() }))
        col.addView(tvMapInfo.apply { setPadding(0, dp(6), 0, 0) })
        return col
    }

    // ---------------- 제어 탭
    private fun buildControlPage(): View {
        val jog = card("수동 조작 조이스틱")
        spJogSpeed = Spinner(this)
        spJogSpeed.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item,
            jogSpeeds.map { "최대 속도 $it mm/s" })
        spJogSpeed.setSelection(prefs.getInt("jogIdx", 1).coerceIn(0, jogSpeeds.size - 1))
        spJogSpeed.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: android.widget.AdapterView<*>?, v: View?, pos: Int, id: Long) {
                prefs.edit().putInt("jogIdx", pos).apply()
            }
            override fun onNothingSelected(p: android.widget.AdapterView<*>?) {}
        }
        jog.addView(spJogSpeed, lp(MATCH, dp(48)))
        tvJog = text("조이스틱을 밀면 이동, 놓으면 정지", 15f, true, cPrimaryDark).apply { gravity = Gravity.CENTER }
        val joy = JoystickView(this)
        joy.onChange = { x, y, active -> onJoystick(x, y, active) }
        jog.addView(joy, lp(MATCH, WRAP).apply { topMargin = dp(8) })
        jog.addView(tvJog, lp(MATCH, WRAP).apply { topMargin = dp(4) })
        jog.addView(text("위아래: 전진/후진, 좌우: 제자리 회전. 많이 밀수록 빠릅니다(최대 = 위 속도). " +
            "누르는 동안 짧은 이동 명령을 반복해서 보내고 손을 떼면 stop 을 보냅니다. " +
            "통신이 끊겨도 마지막 명령 거리 이상은 움직이지 않습니다.", 13f, false, cSub).apply { setPadding(0, dp(8), 0, 0) })

        val goal = card("Goal  (눌러서 이동)")
        goalBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        goalBox.addView(text("접속하면 목록을 자동으로 불러옵니다.", 14f, false, cSub))
        goal.addView(goalBox)
        goal.addView(row(button("Goal 목록 갱신", Color.parseColor("#607D8B")) { cmd("getGoals") }))

        val route = card("Route")
        spRoute = Spinner(this)
        routeAdapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, routes)
        spRoute.adapter = routeAdapter
        route.addView(spRoute, lp(MATCH, dp(48)))
        route.addView(row(
            button("반복 순회") { routeCmd("patrol") },
            button("1회 순회") { routeCmd("patrolOnce") },
            button("목록 갱신", Color.parseColor("#607D8B")) { cmd("getRoutes") }, gap = 6))

        val pt = card("좌표 이동 (gotoPoint, mm / deg)")
        val numType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
        edX = edit("X", "0", numType); edY = edit("Y", "0", numType); edTh = edit("θ", "0", numType)
        pt.addView(row(text("X", 15f, true).apply { layoutParams = lp(WRAP, WRAP) }, edX,
            text("Y", 15f, true).apply { layoutParams = lp(WRAP, WRAP) }, edY,
            text("θ", 15f, true).apply { layoutParams = lp(WRAP, WRAP) }, edTh, gap = 6))
        pt.addView(row(button("이 좌표로 이동") {
            val x = edX.text.toString().toIntOrNull()
            val y = edY.text.toString().toIntOrNull()
            val th = edTh.text.toString().toIntOrNull() ?: 0
            if (x == null || y == null) toast("X, Y 를 숫자로 입력하세요") else cmd("gotoPoint $x $y $th")
        }))

        val act = card("동작")
        act.addView(row(
            button("도킹 (dock)") { cmd("dock") },
            button("언도킹 (undock)") { cmd("undock") }))
        act.addView(row(
            button("주행거리", Color.parseColor("#607D8B")) { cmd("odometer") },
            button("고장 조회", Color.parseColor("#607D8B")) { cmd("applicationFaultQuery") }))
        edSay = edit("로봇이 말할 문장 (영문 권장)", "", InputType.TYPE_CLASS_TEXT)
        act.addView(row(edSay.apply { layoutParams = lp(0, WRAP, 2.5f) },
            button("say") { val s = edSay.text.toString().trim(); if (s.isNotEmpty()) cmd("say $s") }))
        return scrollPage(jog, goal, route, pt, act)
    }

    // ---------------- 터미널 탭
    private fun buildTerminalPage(): View {
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), dp(10), dp(10), dp(6))
        }
        tvLog = TextView(this).apply {
            typeface = Typeface.MONOSPACE
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            setTextColor(Color.parseColor("#E6EAF2"))
            setTextIsSelectable(true)
            setPadding(dp(8), dp(8), dp(8), dp(8))
            setText("", TextView.BufferType.EDITABLE)
        }
        svLog = ScrollView(this).apply {
            background = roundBg(Color.parseColor("#1E2430"), 8)
            addView(tvLog)
        }
        col.addView(svLog, lp(MATCH, 0, 1f))
        edCmd = edit("ARCL 명령 (예: status, help)", "", InputType.TYPE_CLASS_TEXT).apply {
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) { sendManual(); true } else false
            }
        }
        col.addView(row(edCmd.apply { layoutParams = lp(0, WRAP, 3f) }, button("전송") { sendManual() }))
        col.addView(row(
            button("help", Color.parseColor("#607D8B")) { cmd("help") },
            button("status", Color.parseColor("#607D8B")) { cmd("status") },
            button("getGoals", Color.parseColor("#607D8B")) { cmd("getGoals") }, gap = 6))
        cbHideStatus = CheckBox(this).apply {
            text = "status 응답 숨김"
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(cText)
            isChecked = true
        }
        col.addView(row(cbHideStatus.apply { layoutParams = lp(0, WRAP, 1.4f) },
            button("지우기", Color.parseColor("#607D8B")) { tvLog.setText("", TextView.BufferType.EDITABLE); logLines = 0 },
            button("공유") { shareLog() }, gap = 6))
        return col
    }

    /**
     * Android 15 이상은 화면이 상태바·내비게이션바 밑까지 그려짐(edge-to-edge).
     * 상단 바는 상태바 높이만큼, 전체 화면은 내비게이션바·키보드 높이만큼 여백을 더함.
     */
    private fun applyInsets() {
        if (Build.VERSION.SDK_INT < 35) return
        val root = findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
        val topPad = topBar.paddingTop
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val ime = insets.getInsets(WindowInsets.Type.ime())
            topBar.setPadding(topBar.paddingLeft, topPad + bars.top, topBar.paddingRight, topBar.paddingBottom)
            v.setPadding(bars.left, 0, bars.right, maxOf(bars.bottom, ime.bottom))
            WindowInsets.CONSUMED
        }
        root.requestApplyInsets()
    }

    private fun selectTab(i: Int) {
        tabButtons.forEachIndexed { k, t ->
            val sel = k == i
            t.setTextColor(if (sel) cPrimary else cSub)
            t.setBackgroundColor(if (sel) Color.parseColor("#E3ECFA") else Color.WHITE)
        }
        tabPages.forEachIndexed { k, p -> p.visibility = if (k == i) View.VISIBLE else View.GONE }
    }

    private fun showSafetyNotice() {
        AlertDialog.Builder(this)
            .setTitle("안전 안내")
            .setMessage("이 앱은 ARCL 명령으로 실제 로봇을 움직입니다.\n\n" +
                "• 앱의 '정지' 버튼은 ARCL stop 명령일 뿐, 안전 정지 장치가 아닙니다.\n" +
                "• 비상 시에는 로봇의 E-STOP 버튼을 사용하세요.\n" +
                "• 로봇 주변의 안전을 확인한 뒤 사용하세요.")
            .setPositiveButton("확인") { _, _ -> prefs.edit().putBoolean("noticeShown", true).apply() }
            .setCancelable(false)
            .show()
    }

    // =====================================================================
    // 접속
    // =====================================================================
    private fun toggleConnect() {
        if (client.isActive) {
            userDisconnect = true
            client.disconnect()
            return
        }
        val ip = edIp.text.toString().trim()
        val port = edPort.text.toString().toIntOrNull()
        if (ip.isEmpty() || port == null) {
            toast("IP와 포트를 확인하세요")
            selectTab(0)
            return
        }
        prefs.edit()
            .putString("ip", ip).putInt("port", port)
            .putString("pw", edPw.text.toString())
            .putBoolean("reconnect", cbReconnect.isChecked)
            .apply()
        userDisconnect = false
        client.connect(ip, port, edPw.text.toString())
    }

    private fun setConnUi(s: ArclClient.State) {
        val (label, color) = when (s) {
            ArclClient.State.CONNECTING -> "● 접속 중" to Color.parseColor("#FFD54F")
            ArclClient.State.LOGIN -> "● 로그인 중" to Color.parseColor("#FFD54F")
            ArclClient.State.CONNECTED -> "● 접속됨" to Color.parseColor("#69F0AE")
            ArclClient.State.DISCONNECTED -> "● 미접속" to Color.parseColor("#FF8A80")
        }
        tvConn.text = label
        tvConn.setTextColor(color)
        btnConn.text = if (s == ArclClient.State.DISCONNECTED) "접속" else "해제"
        val editable = s == ArclClient.State.DISCONNECTED
        edIp.isEnabled = editable; edPort.isEnabled = editable; edPw.isEnabled = editable
        if (s == ArclClient.State.CONNECTED) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun restartPoll() {
        main.removeCallbacks(pollRunnable)
        if (client.state == ArclClient.State.CONNECTED) main.postDelayed(pollRunnable, pollMs)
    }

    // ---- ArclClient.Listener (백그라운드 스레드에서 호출됨)
    override fun onState(state: ArclClient.State) {
        main.post {
            setConnUi(state)
            addLog("--- ${tvConn.text.toString().removePrefix("● ")} ---", Color.parseColor("#9AA4B5"))
            when (state) {
                ArclClient.State.CONNECTED -> {
                    cmd("getGoals"); cmd("getRoutes")
                    restartPoll()
                }
                ArclClient.State.DISCONNECTED -> {
                    main.removeCallbacks(pollRunnable)
                    jogCmd = null
                    main.removeCallbacks(jogRunnable)
                    if (!userDisconnect && cbReconnect.isChecked && !isFinishing) {
                        addLog("3초 후 재접속...", Color.parseColor("#FFD54F"))
                        main.postDelayed({
                            if (!client.isActive && !userDisconnect && !isFinishing) {
                                val port = edPort.text.toString().toIntOrNull() ?: 7171
                                client.connect(edIp.text.toString().trim(), port, edPw.text.toString())
                            }
                        }, 3000)
                    }
                }
                else -> {}
            }
        }
    }

    override fun onError(message: String) {
        main.post {
            addLog("[오류] $message", Color.parseColor("#FF6E6E"))
            toast(message)
            if (message.contains("비밀번호")) userDisconnect = true
        }
    }

    override fun onLine(line: String) {
        main.post { handleLine(line) }
    }

    // =====================================================================
    // 송신
    // =====================================================================
    private fun cmd(c: String, quiet: Boolean = false) {
        if (client.state != ArclClient.State.CONNECTED) {
            if (!quiet) toast("로봇에 접속되어 있지 않습니다")
            return
        }
        if (client.send(c) && !quiet) addLog(">> $c", Color.parseColor("#64B5F6"))
    }

    private fun sendManual() {
        val c = edCmd.text.toString().trim()
        if (c.isNotEmpty()) {
            cmd(c)
            edCmd.setText("")
        }
    }

    private fun jogMaxSpeed(): Int = jogSpeeds[spJogSpeed.selectedItemPosition.coerceIn(0, jogSpeeds.size - 1)]

    /** 조이스틱 입력 → ARCL 명령. 데드존 안이면 null */
    private fun onJoystick(x: Float, y: Float, active: Boolean) {
        if (!active) {
            jogWarned = false
            tvJog.text = "조이스틱을 밀면 이동, 놓으면 정지"
            stopJog()
            return
        }
        if (client.state != ArclClient.State.CONNECTED) {
            if (!jogWarned) { toast("로봇에 접속되어 있지 않습니다"); jogWarned = true }
            return
        }
        val mag = minOf(1f, Math.hypot(x.toDouble(), y.toDouble()).toFloat())
        if (mag < 0.25f) {
            tvJog.text = "정지 (가운데)"
            if (jogCmd != null) stopJog()
            return
        }
        val level = (mag - 0.25f) / 0.75f                 // 0~1
        val kind: Int
        val c: String
        if (Math.abs(y) >= Math.abs(x)) {
            val speed = maxOf(50, ((jogMaxSpeed() * (0.2f + 0.8f * level)) / 10f).toInt() * 10)
            val dist = maxOf(150, (speed * 1.5f).toInt())  // 반복 주기(0.8초) + 여유
            kind = if (y > 0) 1 else 2
            c = "doTask move ${if (y > 0) dist else -dist} $speed"
            tvJog.text = (if (y > 0) "▲ 전진 " else "▼ 후진 ") + "$speed mm/s"
        } else {
            val deg = 30 + (30 * level).toInt()   // 0.8초마다 재전송, 그 전에 끝나지 않을 만큼
            kind = if (x < 0) 3 else 4
            c = "doTask deltaHeading ${if (x < 0) deg else -deg}"
            tvJog.text = (if (x < 0) "◀ 좌회전 " else "▶ 우회전 ") + "${deg}°씩"
        }
        if (jogCmd == null || kind != jogKind) {
            jogKind = kind
            startJog(c)                 // 새로 시작하거나 방향이 바뀌면 즉시 전송
        } else {
            jogCmd = c                  // 같은 방향이면 다음 반복 때 속도만 반영
        }
    }

    private fun startJog(c: String) {
        main.removeCallbacks(jogRunnable)
        jogCmd = c
        addLog(">> $c  (조이스틱, 반복)", Color.parseColor("#64B5F6"))
        jogRunnable.run()
    }

    private fun stopJog() {
        jogKind = 0
        if (jogCmd == null) return
        jogCmd = null
        main.removeCallbacks(jogRunnable)
        if (client.send("stop")) addLog(">> stop  (조이스틱 놓음)", Color.parseColor("#64B5F6"))
    }

    private fun routeCmd(c: String) {
        val r = spRoute.selectedItem as? String
        if (r.isNullOrEmpty()) toast("Route 목록이 없습니다") else cmd("$c $r")
    }

    // =====================================================================
    // 수신 해석
    // =====================================================================
    private fun handleLine(line: String) {
        val isStatus = statusKeys.any { line.startsWith(it) }
        if (!(isStatus && cbHideStatus.isChecked)) {
            val err = line.startsWith("CommandError") || line.startsWith("Error") ||
                line.startsWith("Failed") || line.startsWith("Fault")
            addLog("<< $line", if (err) Color.parseColor("#FF6E6E") else null)
        }

        // 목록 수집
        when {
            line.startsWith("Goal: ") -> {
                if (collectKind != "goals") { collectKind = "goals"; collectList.clear() }
                collectList.add(line.substring(6).trim()); return
            }
            line.startsWith("End of goals") -> {
                showGoals(if (collectKind == "goals") ArrayList(collectList) else ArrayList())
                collectKind = null; return
            }
            line.startsWith("Route: ") -> {
                if (collectKind != "routes") { collectKind = "routes"; collectList.clear() }
                collectList.add(line.substring(7).trim()); return
            }
            line.startsWith("End of routes") -> {
                routes.clear()
                if (collectKind == "routes") routes.addAll(collectList)
                routeAdapter.notifyDataSetChanged()
                collectKind = null; return
            }
        }

        try {
            when {
                line.startsWith("Status:") -> tvStatus.text = line.substring(7).trim()
                line.startsWith("ExtendedStatusForHumans:") -> tvExt.text = line.substringAfter(":").trim()
                line.startsWith("DockingState:") -> tvDock.text = line.substring(13).trim()
                line.startsWith("StateOfCharge:") -> {
                    val v = line.substringAfter(":").trim().split(" ")[0].toFloat()
                    pbSoc.progress = v.toInt().coerceIn(0, 100)
                    tvSoc.text = String.format(Locale.US, "%.1f %%", v)
                    val c = if (v >= 40) cOk else if (v >= 20) cWarn else cErr
                    pbSoc.progressTintList = ColorStateList.valueOf(c)
                }
                line.startsWith("Location:") -> {
                    val p = line.substringAfter(":").trim().split(Regex("\\s+"))
                    val x = p[0].toFloat(); val y = p[1].toFloat(); val th = p[2].toFloat()
                    tvLoc.text = String.format(Locale.US, "%.0f, %.0f mm, %.0f°", x, y, th)
                    map.setPose(x, y, th)
                }
                line.startsWith("LocalizationScore:") -> {
                    val v = line.substringAfter(":").trim().split(" ")[0].toFloat()
                    tvLocScore.text = String.format(Locale.US, "%.2f", v)
                    tvLocScore.setTextColor(if (v >= 0.5f) cText else cErr)
                }
                line.startsWith("Temperature:") -> tvTemp.text = line.substringAfter(":").trim() + " °C"
                listOf("Arrived at", "Going to", "Docked", "Docking", "Undock", "Stopped", "Stopping",
                    "Patrolling", "Failed", "Interrupted", "Error", "CommandError",
                    "Completed doing task", "Doing task").any { line.startsWith(it) } -> {
                    tvLast.text = SimpleDateFormat("HH:mm:ss ", Locale.KOREA).format(Date()) + line
                }
            }
        } catch (ignored: Exception) {
            // 형식이 다른 응답은 무시 (로그에는 남아 있음)
        }
    }

    private fun showGoals(goals: List<String>) {
        goalBox.removeAllViews()
        if (goals.isEmpty()) {
            goalBox.addView(text("Goal 이 없습니다.", 14f, false, cSub))
            return
        }
        goals.forEach { g ->
            val b = button("▶  $g", Color.parseColor("#E3ECFA"), cPrimaryDark) {
                AlertDialog.Builder(this)
                    .setMessage("'$g' (으)로 이동할까요?")
                    .setPositiveButton("이동") { _, _ -> cmd("goto $g") }
                    .setNegativeButton("취소", null)
                    .show()
            }.apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL; setPadding(dp(14), 0, dp(14), 0) }
            goalBox.addView(b, lp(MATCH, dp(48)).apply { topMargin = dp(6) })
        }
    }

    // =====================================================================
    // 로그
    // =====================================================================
    private fun addLog(textLine: String, color: Int? = null) {
        val ts = SimpleDateFormat("HH:mm:ss", Locale.KOREA).format(Date())
        val s = "$ts $textLine\n"
        if (color != null) {
            val sp = SpannableString(s)
            sp.setSpan(ForegroundColorSpan(color), 0, s.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            tvLog.append(sp)
        } else {
            tvLog.append(s)
        }
        logLines++
        if (logLines > 1500) {
            val ed = tvLog.editableText
            if (ed != null) {
                var cut = 0
                var removed = 0
                while (removed < 500 && cut < ed.length) {
                    val nl = ed.indexOf('\n', cut)
                    if (nl < 0) break
                    cut = nl + 1
                    removed++
                }
                ed.delete(0, cut)
                logLines -= removed
            }
        }
        svLog.post { svLog.fullScroll(View.FOCUS_DOWN) }
    }

    private fun shareLog() {
        val i = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "LD90 ARCL 로그 " +
                SimpleDateFormat("yyMMdd_HHmm", Locale.KOREA).format(Date()))
            putExtra(Intent.EXTRA_TEXT, tvLog.text.toString())
        }
        startActivity(Intent.createChooser(i, "로그 공유"))
    }

    private fun toast(msg: String) = Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}
