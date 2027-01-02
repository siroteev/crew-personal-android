package ru.crewpersonal

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.graphics.Color
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.MotionEvent
import android.widget.FrameLayout
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.io.File
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ImageView
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : Activity() {
    private val origin = "https://crew-pers-area.aeroflot.ru"
    private lateinit var web: WebView
    private var webReady = false
    private lateinit var loginPanel: LinearLayout
    private lateinit var dashboard: LinearLayout
    private lateinit var status: TextView
    private lateinit var scheduleList: LinearLayout
    private lateinit var scheduleScroll: PullRefreshScrollView
    private lateinit var detailsPanel: LinearLayout
    private lateinit var detailsContent: LinearLayout

    private val moscow = ZoneId.of("Europe/Moscow")
    private val dateFmt = DateTimeFormatter.ofPattern("d MMMM, EEEE", Locale("ru"))
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CookieManager.getInstance().setAcceptCookie(true)
        
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(244, 246, 249))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
            setBackgroundColor(Color.WHITE)
        }
        val logo = ImageView(this).apply {
            setImageResource(R.drawable.crew_logo)
            scaleType = ImageView.ScaleType.FIT_CENTER
            contentDescription = "AF CREW"
        }
        header.addView(logo, LinearLayout.LayoutParams(dp(82), dp(54)))
        val brand = TextView(this).apply {
            text = "CREW\nPERSONAL"
            textSize = 18f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(20, 49, 76))
            setLineSpacing(-dp(2).toFloat(), 1f)
            setPadding(dp(10), 0, dp(6), 0)
        }
        header.addView(brand, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val timezone = TextView(this).apply {
            text = "МОСКВА ·\nUTC+3"
            textSize = 12f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setTextColor(Color.rgb(40, 91, 133))
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(9), dp(13), dp(9))
            background = GradientDrawable().apply {
                setColor(Color.rgb(231, 241, 250))
                cornerRadius = dp(18).toFloat()
            }
        }
        header.addView(timezone, LinearLayout.LayoutParams(dp(112), ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(header)

        loginPanel = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val loginText = TextView(this).apply {
            text = "Войдите в личный кабинет Аэрофлота. Авторизация проходит на официальном сайте, пароль остаётся на устройстве."
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(dp(18), dp(8), dp(18), dp(8))
        }
        loginPanel.addView(loginText)
        web = WebView(this)
        webReady = true
        web.settings.javaScriptEnabled = true
        web.settings.useWideViewPort = true
        web.settings.loadWithOverviewMode = true
        web.settings.textZoom = 95
        web.setInitialScale(0)
        web.settings.domStorageEnabled = true
        web.settings.databaseEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.addJavascriptInterface(Bridge(), "CrewBridge")
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                if (url.startsWith(origin)) {
                    view.evaluateJavascript("""(function(){
                      try {
                        var meta=document.querySelector('meta[name=viewport]');
                        if(!meta){meta=document.createElement('meta');meta.name='viewport';document.head.appendChild(meta);}
                        meta.content='width=device-width, initial-scale=0.90, maximum-scale=1.0, user-scalable=no';
                        document.documentElement.style.width='100%';
                        document.body.style.maxWidth='100%';
                        document.body.style.overflowX='hidden';
                        var fit=function(){
                          var w=document.documentElement.scrollWidth;
                          var vw=document.documentElement.clientWidth;
                          if(w>vw+2){document.documentElement.style.zoom=(vw/w).toString();}
                        };
                        setTimeout(fit,250); setTimeout(fit,900);
                      } catch(e){}
                    })();""", null)
                    startAuthWatcher(view)
                }
            }
        }
        loginPanel.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(loginPanel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        dashboard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
        }
        status = TextView(this).apply {
            text = "Ожидание синхронизации"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(Color.rgb(40, 112, 75))
            setPadding(dp(13), dp(7), dp(13), dp(7))
            background = GradientDrawable().apply {
                setColor(Color.rgb(226, 244, 233))
                cornerRadius = dp(12).toFloat()
            }
        }
        val statusWrap = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            setPadding(dp(18), dp(7), dp(18), dp(5))
            addView(status, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        dashboard.addView(statusWrap)
        scheduleScroll = PullRefreshScrollView(this) {
            loadSchedule()
        }
        scheduleList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(20))
        }
        scheduleScroll.addView(scheduleList)
        dashboard.addView(scheduleScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        detailsPanel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(16))
        }
        val detailBack = Button(this).apply {
            text = "← К расписанию"
            setOnClickListener { showScheduleList() }
        }
        detailsPanel.addView(detailBack)
        val detailScroll = ScrollView(this)
        detailsContent = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        detailScroll.addView(detailsContent)
        detailsPanel.addView(detailScroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        dashboard.addView(detailsPanel, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        root.addView(dashboard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.loadUrl("$origin/login")
    }

    private fun setStatus(message: String, warning: Boolean) {
        status.text = message
        status.visibility = View.VISIBLE
        if (warning) {
            status.setTextColor(Color.rgb(150, 67, 48))
            status.background = GradientDrawable().apply {
                setColor(Color.rgb(250, 235, 230))
                cornerRadius = dp(12).toFloat()
            }
        } else {
            status.setTextColor(Color.rgb(40, 112, 75))
            status.background = GradientDrawable().apply {
                setColor(Color.rgb(226, 244, 233))
                cornerRadius = dp(12).toFloat()
            }
            // A successful-sync toast is temporary; errors remain visible.
            if (message == "Успешная синхронизация") {
                Handler(Looper.getMainLooper()).postDelayed({
                    if (status.text == message) status.visibility = View.GONE
                }, 3500)
            }
        }
    }

    private fun displayFlightNumber(raw: String): String {
        val value = raw.trim()
        if (value.isBlank()) return "SU"
        return if (value.startsWith("SU", ignoreCase = true)) value.uppercase(Locale.ROOT)
        else "SU $value"
    }

    private inner class PullRefreshScrollView(
        context: android.content.Context,
        private val onRefresh: () -> Unit
    ) : ScrollView(context) {
        private var downY = 0f
        private var pullDistance = 0f
        private var refreshing = false
        private val maxPull = dp(76).toFloat()
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = dp(3).toFloat()
            strokeCap = Paint.Cap.ROUND
            color = Color.rgb(35, 111, 158)
        }

        init { overScrollMode = View.OVER_SCROLL_NEVER; clipToPadding = false }

        override fun dispatchDraw(canvas: Canvas) {
            if (pullDistance > 0f) canvas.save()
            if (pullDistance > 0f) canvas.translate(0f, pullDistance)
            super.dispatchDraw(canvas)
            if (pullDistance > 0f) canvas.restore()
            if (pullDistance > dp(5)) {
                val cx = width / 2f
                val cy = dp(30).toFloat()
                val radius = dp(10).toFloat()
                val startAngle = if (refreshing) ((android.os.SystemClock.uptimeMillis() / 4L) % 360L).toFloat() else -90f
                val sweep = if (refreshing) 260f else (pullDistance / maxPull * 275f).coerceAtLeast(35f)
                canvas.drawArc(cx-radius, cy-radius, cx+radius, cy+radius, startAngle, sweep, false, paint)
                if (refreshing) postInvalidateDelayed(16)
            }
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> downY = event.y
                MotionEvent.ACTION_MOVE -> {
                    if (scrollY == 0 && !refreshing) {
                        val dy = event.y - downY
                        if (dy > 0) {
                            pullDistance = (dy * 0.48f).coerceAtMost(maxPull)
                            invalidate()
                        }
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!refreshing && pullDistance >= dp(54)) {
                        refreshing = true
                        pullDistance = dp(58).toFloat()
                        invalidate()
                        onRefresh()
                    } else if (!refreshing) {
                        pullDistance = 0f
                        invalidate()
                    }
                }
            }
            return super.onTouchEvent(event)
        }

        fun finishRefresh() {
            refreshing = false
            pullDistance = 0f
            invalidate()
        }
    }

    private fun startAuthWatcher(view: WebView) {
        val js = """(function(){
          try {
            if (window.__crewAuthTimer) clearInterval(window.__crewAuthTimer);
            let reported = false;
            const check = function() {
              try {
                const token = localStorage.getItem('JWT_TOKEN');
                if (token && token.length > 20 && !reported) {
                  reported = true;
                  CrewBridge.onAuthDetected();
                }
              } catch(e) {}
            };
            check();
            window.__crewAuthTimer = setInterval(check, 1000);
          } catch(e) {}
        })();"""
        view.evaluateJavascript(js, null)
    }

    private fun showDashboard() {
        runOnUiThread {
            loginPanel.visibility = View.GONE
            dashboard.visibility = View.VISIBLE
            setStatus("Синхронизирую расписание…", false)
            loadSchedule()
        }
    }

    private fun loadSchedule() {
        setStatus("Синхронизирую расписание…", false)
        val js = """(function(){
          try {
            const token = localStorage.getItem('JWT_TOKEN');
            if (!token) { CrewBridge.onSchedule('', 'Не найден ключ авторизации. Войдите заново на сайте.', 'Путь API: запрос не выполнялся\nHTTP: —'); return; }
            const auth = token.startsWith('Bearer ') ? token : 'Bearer ' + token;
            let attempts = 0;
            const findAndFetch = function() {
              const entries = performance.getEntriesByType('resource').map(x => x.name);
              // Match the calendar endpoint exactly; do not accidentally select
              // sibling endpoints such as /calendar/pilots/timer.
              const calendarPath = '/gate/pers_area/api/v3/calendar/pilots';
              const matches = entries.filter(x => {
                try {
                  const u = new URL(x);
                  return u.origin === location.origin &&
                    (u.pathname === calendarPath || u.pathname === calendarPath + '/');
                } catch(e) { return false; }
              });
              const apiUrl = matches.length ? matches[matches.length - 1] : null;
              if (!apiUrl) {
                attempts++;
                if (attempts < 20) { setTimeout(findAndFetch, 1000); return; }
                CrewBridge.onSchedule('', 'Не найден запрос календаря в истории страницы. Открой календарь на сайте, затем вернись и нажми «Обновить расписание».', 'Путь API: не найден; HTTP: —');
                return;
              }
              const safePath = (function(){ try { return new URL(apiUrl).pathname; } catch(e) { return 'не удалось определить'; } })();
              fetch(apiUrl, { method:'GET', headers:{'Authorization':auth, 'Accept':'application/json'} })
                .then(r => {
                  const meta = 'Путь API: ' + safePath + '\nHTTP: ' + r.status + '\nContent-Type: ' + (r.headers.get('content-type') || 'не указан');
                  return r.text().then(t => ({text:t, meta:meta, ok:r.ok, status:r.status}));
                })
                .then(x => {
                  if (!x.ok) { CrewBridge.onSchedule('', 'Ошибка запроса календаря: HTTP ' + x.status, x.meta); return; }
                  CrewBridge.onSchedule(x.text, '', x.meta);
                })
                .catch(e => CrewBridge.onSchedule('', 'Ошибка запроса календаря: ' + e.message, 'Путь API: ' + safePath + '\nHTTP: ошибка сети'));
            };
            findAndFetch();
          } catch(e) { CrewBridge.onSchedule('', 'Ошибка: ' + e.message, 'Путь API: неизвестен\nHTTP: —'); }
        })();"""
        web.evaluateJavascript(js, null)
    }

    private fun finishScheduleRefresh() {
        if (this::scheduleScroll.isInitialized) scheduleScroll.finishRefresh()
    }

    private inner class Bridge {
        @JavascriptInterface
        fun onAuthDetected() {
            runOnUiThread { showDashboard() }
        }

        @JavascriptInterface
        fun onSchedule(json: String, error: String, meta: String) {
            runOnUiThread {
                if (error.isNotBlank()) {
                    status.text = error + "\n\n" + meta
                    finishScheduleRefresh()
                    return@runOnUiThread
                }
                try {
                    renderSchedule(JSONObject(json), meta)
                } catch (e: Exception) {
                    status.text = "Не удалось разобрать ответ календаря: ${e.message}\n\n" + meta
                } finally {
                    finishScheduleRefresh()
                }
            }
        }

        @JavascriptInterface
        fun onFlightInfo(json: String, error: String) {
            runOnUiThread {
                if (error.isNotBlank()) {
                    detailsContent.removeAllViews()
                    addDetailText("Не удалось загрузить подробности рейса", error, true)
                    return@runOnUiThread
                }
                try {
                    renderFlightDetails(JSONObject(json))
                } catch (e: Exception) {
                    detailsContent.removeAllViews()
                    addDetailText("Ошибка разбора ответа", e.message ?: "Неизвестная ошибка", true)
                }
            }
        }
    }

    private fun renderSchedule(root: JSONObject, meta: String) {
        scheduleList.removeAllViews()
        val payload = root.optJSONObject("payload") ?: root
        val activities = payload.optJSONArray("activities") ?: JSONArray()
        val flights = mutableListOf<JSONObject>()
        for (i in 0 until activities.length()) {
            val activity = activities.optJSONObject(i) ?: continue
            val items = activity.optJSONArray("flights") ?: continue
            for (j in 0 until items.length()) {
                val flight = items.optJSONObject(j) ?: continue
                flight.put("_activityName", activity.optString("name", ""))
                flights.add(flight)
            }
        }
        flights.sortBy { it.optString("startDateTime") }
        if (flights.isEmpty()) {
            setStatus("Календарь получен, рейсов нет", true)
            return
        }

        setStatus("Успешная синхронизация", false)
        val now = Instant.now()
        val next = flights.firstOrNull { parseInstant(it.optString("turnoutTime"))?.isAfter(now) == true }
            ?: flights.firstOrNull { parseInstant(it.optString("startDateTime"))?.isAfter(now) == true }

        if (next != null) scheduleList.addView(nextFlightCard(next))
        val monthAnchor = next ?: flights.first()
        val monthDate = parseInstant(monthAnchor.optString("startDateTime"))?.atZone(moscow)
        val monthTitle = monthDate?.format(DateTimeFormatter.ofPattern("LLLL yyyy", Locale("ru")))
            ?.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale("ru")) else it.toString() } ?: "Расписание"

        val section = TextView(this).apply {
            text = "Расписание"
            textSize = 25f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(25, 42, 62))
            setPadding(dp(4), dp(22), dp(4), dp(2))
        }
        scheduleList.addView(section)
        val monthLabel = TextView(this).apply {
            text = monthTitle
            textSize = 15f
            setTextColor(Color.rgb(115, 126, 139))
            setPadding(dp(4), 0, dp(4), dp(10))
        }
        scheduleList.addView(monthLabel)

        val grouped = flights.groupBy { dateKey(it.optString("startDateTime")) }
        for ((day, dayFlights) in grouped) {
            val heading = TextView(this).apply {
                text = day
                textSize = 16f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(28, 51, 76))
                setPadding(dp(8), dp(13), dp(8), dp(7))
            }
            scheduleList.addView(heading)
            for (f in dayFlights) scheduleList.addView(flightCard(f))
        }
        scheduleList.addView(monthlySummary(flights, monthDate))
    }

    private fun nextFlightCard(f: JSONObject): View {
        val number = displayFlightNumber(f.optString("flightNum", f.optString("name", "Рейс")))
        val dep = f.optString("departureAirport", "—").uppercase(Locale.ROOT)
        val arr = f.optString("arrivalAirport", "—").uppercase(Locale.ROOT)
        val deadhead = f.optBoolean("deadhead", false)
        val turnout = parseInstant(f.optString("turnoutTime"))
        val start = formatTime(f.optString("startDateTime"))
        val end = formatTime(f.optString("endDateTime"))

        val card = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.rgb(12, 55, 91))
                cornerRadius = dp(24).toFloat()
            }
            clipToOutline = true
            elevation = dp(5).toFloat()
        }

        // The illustration layer is explicitly full-size and drawn behind the text.
        val cityLayer = CitySplitBackgroundView(this, dep, arr, f.optString("startDateTime"), f.optString("endDateTime"))
        card.addView(cityLayer, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(16), dp(8), dp(14))
            setBackgroundColor(Color.TRANSPARENT)
        }
        val label = TextView(this).apply {
            text = "БЛИЖАЙШИЙ РЕЙС"
            textSize = 12f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val flight = TextView(this).apply {
            text = number
            textSize = 29f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(5), 0, 0)
        }
        val route = TextView(this).apply {
            text = "$dep  →  $arr"
            textSize = 22f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val kind = TextView(this).apply {
            text = if (deadhead) "Пассажирский перелёт" else "Рабочий рейс"
            textSize = 12f
            setTextColor(Color.rgb(230, 240, 248))
            setPadding(0, dp(3), 0, dp(7))
        }
        val countdown = TextView(this).apply {
            val remaining = turnout?.let { java.time.Duration.between(Instant.now(), it).coerceAtLeast(java.time.Duration.ZERO) }
            text = "До явки\n${remaining?.let { formatDurationCountdown(it) } ?: "Время явки уточняется"}"
            textSize = 17f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            // A little more breathing room before the scheduled departure/arrival time.
            setPadding(0, 0, 0, dp(7))
        }

        // Larger, legible digital time tiles instead of a thin text line.
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(11), 0, 0)
        }
        fun timeTile(value: String): TextView = TextView(this).apply {
            text = value
            textSize = 17f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            isSingleLine = true
            includeFontPadding = false
            minWidth = dp(70)
            setPadding(dp(5), dp(8), dp(5), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(30, 255, 255, 255))
                setStroke(dp(1), Color.argb(145, 205, 225, 242))
                cornerRadius = dp(13).toFloat()
            }
        }
        timeRow.addView(timeTile(start))
        val separator = TextView(this).apply {
            text = "–"
            textSize = 18f
            setTextColor(Color.WHITE)
            setPadding(dp(3), 0, dp(3), 0)
        }
        timeRow.addView(separator)
        timeRow.addView(timeTile(end))

        content.addView(label)
        content.addView(flight)
        content.addView(route)
        content.addView(kind)
        content.addView(countdown)
        content.addView(timeRow)
        card.addView(content, FrameLayout.LayoutParams(
            (resources.displayMetrics.widthPixels - dp(40)) * 58 / 100,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.START
        ))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(280))
        lp.setMargins(dp(2), dp(12), dp(2), dp(8))
        card.layoutParams = lp
        setFlightClickTarget(card, f)
        return card
    }

    private fun cityForAirport(code: String): String = when (code.trim().uppercase(Locale.ROOT)) {
        "SVO", "DME", "VKO", "ZIA" -> "Москва"
        "LED" -> "Санкт-Петербург"
        "AER" -> "Сочи"
        "IKT" -> "Иркутск"
        "OVB" -> "Новосибирск"
        "CXR", "KJA" -> "Красноярск"
        "SVX" -> "Екатеринбург"
        "KZN" -> "Казань"
        "KGD" -> "Калининград"
        "KHV" -> "Хабаровск"
        "VVO" -> "Владивосток"
        "MRV" -> "Минеральные Воды"
        "UFA" -> "Уфа"
        "ROV" -> "Ростов-на-Дону"
        "TJM" -> "Тюмень"
        "KRR" -> "Краснодар"
        "GDZ" -> "Геленджик"
        "REN" -> "Оренбург"
        "GOI", "GOX" -> "Гоа"
        "SYX" -> "Санья"
        "BKK" -> "Бангкок"
        "EVN" -> "Ереван"
        "BSZ", "FRU" -> "Бишкек"
        "TAS" -> "Ташкент"
        "GRV" -> "Грозный"
        "BHK" -> "Бухара"
        "IJK" -> "Ижевск"
        "HMA" -> "Ханты-Мансийск"
        "OSS" -> "Ош"
        "NUX" -> "Новый Уренгой"
        "ABA" -> "Абакан"
        "ASF" -> "Астрахань"
        "BAX" -> "Барнаул"
        "CEK" -> "Челябинск"
        "DLM" -> "Даламан"
        "DOH" -> "Доха"
        "DXB" -> "Дубай"
        "ESL" -> "Элиста"
        "GYD" -> "Баку"
        "HKT" -> "Пхукет"
        "KEJ" -> "Кемерово"
        "KVK" -> "Кировск"
        "MCX" -> "Махачкала"
        "MLE" -> "Мале"
        "MSQ" -> "Минск"
        "NBC" -> "Нижнекамск"
        "NJC" -> "Нижневартовск"
        "NOZ" -> "Новокузнецк"
        "NQZ" -> "Астана"
        "OGZ" -> "Владикавказ"
        "PEE" -> "Пермь"
        "PEZ" -> "Пенза"
        "PKC" -> "Петропавловск-Камчатский"
        "RGK" -> "Горно-Алтайск"
        "SCW" -> "Сыктывкар"
        "SGC" -> "Сургут"
        "SKD" -> "Самарканд"
        "STW" -> "Ставрополь"
        "TOF" -> "Томск"
        "ULY" -> "Ульяновск"
        "UUS" -> "Южно-Сахалинск"
        else -> code
    }

    private inner class CitySplitBackgroundView(
        context: android.content.Context,
        private val departureCode: String,
        private val arrivalCode: String,
        private val departureDateTime: String,
        private val arrivalDateTime: String
    ) : View(context) {
        private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), Color.argb(150, 0, 0, 0))
        }
        private val planePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = dp(2).toFloat()
            strokeCap = Paint.Cap.ROUND
            setShadowLayer(dp(3).toFloat(), 0f, dp(1).toFloat(), Color.argb(150, 0, 0, 0))
        }
        private val planeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = dp(27).toFloat()
            textAlign = Paint.Align.CENTER
            setShadowLayer(dp(3).toFloat(), 0f, dp(1).toFloat(), Color.argb(150, 0, 0, 0))
        }
        private val weatherIconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = dp(19).toFloat()
            setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), Color.argb(150, 0, 0, 0))
        }
        private val weatherTempPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.LEFT
            textSize = dp(13).toFloat()
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.BOLD)
            setShadowLayer(dp(2).toFloat(), 0f, dp(1).toFloat(), Color.argb(150, 0, 0, 0))
        }
        private val departureBitmap: Bitmap? = cityBitmap(departureCode)
        private val arrivalBitmap: Bitmap? = cityBitmap(arrivalCode)
        @Volatile private var departureWeatherIcon: String = ""
        @Volatile private var departureWeatherTemperature: String = ""
        @Volatile private var departureWeatherLoaded = false
        @Volatile private var arrivalWeatherIcon: String = ""
        @Volatile private var arrivalWeatherTemperature: String = ""
        @Volatile private var arrivalWeatherLoaded = false

        init {
            setWillNotDraw(false)
            loadWeather(departureCode, departureDateTime, true)
            loadWeather(arrivalCode, arrivalDateTime, false)
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            if (w <= 0f || h <= 0f) return

            // Both city illustrations use identical viewports. Their displayed size
            // therefore does not depend on which airport is above or below.
            // The lower city remains deliberately offset to the right.
            val imageWidth = w * 0.345f
            val imageHeight = h * 0.315f
            val topBounds = RectF(w * 0.555f, h * 0.055f, w * 0.555f + imageWidth, h * 0.055f + imageHeight)
            val bottomBounds = RectF(w * 0.635f, h * 0.525f, w * 0.635f + imageWidth, h * 0.525f + imageHeight)
            drawCityImage(canvas, departureBitmap, topBounds)
            drawCityImage(canvas, arrivalBitmap, bottomBounds)

            textPaint.textSize = dp(10).toFloat()
            drawWeather(canvas, topBounds, departureWeatherLoaded, departureWeatherIcon, departureWeatherTemperature, dp(8).toFloat())
            drawWeather(canvas, bottomBounds, arrivalWeatherLoaded, arrivalWeatherIcon, arrivalWeatherTemperature, dp(8).toFloat())

            // A fine, fading contrail that follows the aircraft from the upper city
            // toward the lower city; the tail is transparent and the plane end is bright.
            // Keep the contrail exactly where it is; move only the aircraft slightly
            // down and right so the end of the fading line meets the tail.
            val trailEndX = w * 0.855f
            val trailEndY = h * 0.505f
            val planeX = w * 0.850f
            val planeY = h * 0.545f
            val path = Path().apply {
                moveTo(w * 0.735f, h * 0.425f)
                cubicTo(w * 0.775f, h * 0.445f, w * 0.815f, h * 0.475f, trailEndX - dp(7), trailEndY - dp(3))
            }
            planePaint.strokeWidth = dp(2).toFloat()
            planePaint.shader = android.graphics.LinearGradient(
                w * 0.735f, h * 0.425f, trailEndX, trailEndY,
                intArrayOf(Color.argb(0, 255, 255, 255), Color.argb(90, 255, 255, 255), Color.WHITE),
                floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP
            )
            canvas.drawPath(path, planePaint)
            planePaint.shader = null
            canvas.save()
            canvas.rotate(43f, planeX, planeY)
            canvas.drawText("✈", planeX, planeY, planeTextPaint)
            canvas.restore()
        }

        private fun drawWeather(canvas: Canvas, bounds: RectF, loaded: Boolean, icon: String, temperature: String, verticalOffset: Float) {
            if (loaded && temperature.isNotBlank()) {
                val weatherY = bounds.bottom + verticalOffset
                canvas.drawText(icon, bounds.centerX() - dp(18), weatherY, weatherIconPaint)
                canvas.drawText(temperature, bounds.centerX() + dp(3), weatherY, weatherTempPaint)
            } else {
                canvas.drawText("Погода", bounds.centerX(), bounds.bottom + verticalOffset, textPaint)
            }
        }

        private fun loadWeather(airportCode: String, dateTime: String, departure: Boolean) {
            val point = airportWeatherPoint(airportCode) ?: return
            val instant = parseInstant(dateTime) ?: return
            Thread {
                var connection: HttpURLConnection? = null
                try {
                    val (lat, lon, zoneName) = point
                    val localFlightTime = instant.atZone(ZoneId.of(zoneName))
                    val date = localFlightTime.toLocalDate().toString()
                    val targetHour = localFlightTime.hour
                    val url = URL("https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&hourly=temperature_2m,weather_code&forecast_days=16&timezone=${URLEncoder.encode(zoneName, "UTF-8")}")
                    connection = (url.openConnection() as HttpURLConnection).apply {
                        connectTimeout = 8000
                        readTimeout = 8000
                        requestMethod = "GET"
                    }
                    val body = connection.inputStream.bufferedReader().use { it.readText() }
                    val hourly = JSONObject(body).optJSONObject("hourly") ?: return@Thread
                    val times = hourly.optJSONArray("time") ?: return@Thread
                    val temperatures = hourly.optJSONArray("temperature_2m") ?: return@Thread
                    val codes = hourly.optJSONArray("weather_code") ?: return@Thread
                    val target = String.format(Locale.ROOT, "%sT%02d:00", date, targetHour)
                    var chosen = -1
                    for (i in 0 until times.length()) {
                        if (times.optString(i) == target) { chosen = i; break }
                    }
                    if (chosen < 0 || chosen >= temperatures.length() || chosen >= codes.length()) return@Thread
                    val temp = temperatures.optDouble(chosen, Double.NaN)
                    if (temp.isNaN()) return@Thread
                    val icon = weatherSymbol(codes.optInt(chosen, -1))
                    val tempText = "${temp.toInt()}°"
                    runOnUiThread {
                        if (departure) {
                            departureWeatherIcon = icon
                            departureWeatherTemperature = tempText
                            departureWeatherLoaded = true
                        } else {
                            arrivalWeatherIcon = icon
                            arrivalWeatherTemperature = tempText
                            arrivalWeatherLoaded = true
                        }
                        invalidate()
                    }
                } catch (_: Exception) {
                    // Keep the discreet placeholder if forecast is unavailable.
                } finally {
                    connection?.disconnect()
                }
            }.start()
        }

        private fun weatherSymbol(code: Int): String = when (code) {
            0 -> "☀"
            1, 2 -> "🌤"
            3 -> "☁"
            45, 48 -> "🌫"
            51, 53, 55, 56, 57 -> "🌦"
            61, 63, 65, 66, 67, 80, 81, 82 -> "🌧"
            71, 73, 75, 77, 85, 86 -> "❄"
            95, 96, 99 -> "⛈"
            else -> "☁"
        }

        private fun airportWeatherPoint(code: String): Triple<String, String, String>? = when (code.trim().uppercase(Locale.ROOT)) {
            "SVO", "DME", "VKO", "ZIA" -> Triple("55.97", "37.41", "Europe/Moscow")
            "LED" -> Triple("59.80", "30.26", "Europe/Moscow")
            "KUF" -> Triple("53.50", "50.15", "Europe/Samara")
            "GOJ" -> Triple("56.23", "43.79", "Europe/Moscow")
            "AER" -> Triple("43.45", "39.94", "Europe/Moscow")
            "MRV" -> Triple("44.22", "43.08", "Europe/Moscow")
            "IKT" -> Triple("52.27", "104.39", "Asia/Irkutsk")
            "OVB" -> Triple("55.01", "82.65", "Asia/Novosibirsk")
            "KJA", "CXR" -> Triple("56.17", "92.49", "Asia/Krasnoyarsk")
            "MMK" -> Triple("68.78", "32.75", "Europe/Moscow")
            "UUD" -> Triple("51.81", "107.44", "Asia/Irkutsk")
            "VVO" -> Triple("43.40", "132.15", "Asia/Vladivostok")
            "KHV" -> Triple("48.53", "135.19", "Asia/Vladivostok")
            "GSV" -> Triple("51.56", "46.05", "Europe/Saratov")
            "VOG" -> Triple("48.78", "44.35", "Europe/Volgograd")
            "ASF" -> Triple("46.28", "48.01", "Europe/Astrakhan")
            "ARH" -> Triple("64.60", "40.72", "Europe/Moscow")
            "YKS" -> Triple("62.09", "129.77", "Asia/Yakutsk")
            "SYX" -> Triple("18.30", "109.41", "Asia/Shanghai")
            "BKK" -> Triple("13.69", "100.75", "Asia/Bangkok")
            "CAI" -> Triple("30.12", "31.40", "Africa/Cairo")
            "HRG" -> Triple("27.18", "33.80", "Africa/Cairo")
            "SSH" -> Triple("27.98", "34.39", "Africa/Cairo")
            // Newly added destinations
            "KRR" -> Triple("45.03", "39.17", "Europe/Moscow")
            "SVX" -> Triple("56.74", "60.80", "Asia/Yekaterinburg")
            "GDZ" -> Triple("44.57", "38.01", "Europe/Moscow")
            "REN" -> Triple("51.80", "55.46", "Asia/Yekaterinburg")
            "GOI", "GOX" -> Triple("15.38", "73.83", "Asia/Kolkata")
            else -> null
        }

        private fun cityBitmap(code: String): Bitmap? {
            val airport = code.trim().uppercase(Locale.ROOT)
            val resourceName = when (airport) {
                // Moscow airports share one illustration.
                "SVO", "DME", "VKO", "ZIA" -> "city_moscow"
                // Existing illustrations with legacy descriptive filenames.
                "OVB" -> "city_novosibirsk"
                "LED" -> "city_led"
                "KUF" -> "city_kuf"
                "GOJ" -> "city_goj"
                "AER" -> "city_aer"
                "MRV" -> "city_mrv"
                "IKT" -> "city_ikt"
                "KJA" -> "city_kja"
                "MMK" -> "city_mmk"
                "UUD" -> "city_uud"
                "VVO" -> "city_vvo"
                "KHV" -> "city_khv"
                "GSV" -> "city_gsv"
                "VOG" -> "city_vog"
                "ASF" -> "city_asf"
                "ARH" -> "city_arm"
                "YKS" -> "city_yks"
                "SYX" -> "city_syx"
                "BKK" -> "city_bkk"
                "CAI" -> "city_cai"
                "HRG" -> "city_hrg"
                "SSH" -> "city_ssh"
                "KRR" -> "city_krr"
                "SVX" -> "city_svx"
                "GDZ" -> "city_gdz"
                "REN" -> "city_ren"
                "GOI", "GOX" -> "city_goi"
                // City illustrations named by their IATA airport code.
                "KZN", "ALA", "AUH", "BAX", "BHK", "BSZ", "CEK", "CXR",
                "DLM", "DOH", "DXB", "ESL", "EVN", "FRU", "GRV", "GYD",
                "HKT", "HMA", "IJK", "KEJ", "KGD", "KVK", "MCX", "MLE",
                "MSQ", "NBC", "NJC", "NOZ", "NQZ", "NUX", "OGZ", "OSS",
                "PEE", "PEZ", "PKC", "RGK", "SCW", "SGC", "SKD", "STW",
                "TAS", "TJM", "TOF", "UFA", "ULY", "UUS", "ABA" ->
                    "city_${airport.lowercase(Locale.ROOT)}"
                else -> return null
            }
            val resource = resources.getIdentifier(resourceName, "drawable", packageName)
            if (resource == 0) return null
            return try {
                BitmapFactory.decodeResource(resources, resource)?.let { trimWhiteMargins(it) }
            } catch (_: Exception) { null }
        }

        private fun trimWhiteMargins(source: Bitmap): Bitmap {
            var left = source.width
            var top = source.height
            var right = -1
            var bottom = -1
            for (y in 0 until source.height) {
                for (x in 0 until source.width) {
                    val pixel = source.getPixel(x, y)
                    val r = Color.red(pixel)
                    val g = Color.green(pixel)
                    val b = Color.blue(pixel)
                    if (!(r > 246 && g > 246 && b > 246)) {
                        if (x < left) left = x
                        if (x > right) right = x
                        if (y < top) top = y
                        if (y > bottom) bottom = y
                    }
                }
            }
            if (right < left || bottom < top) return source
            val marginX = (source.width * 0.015f).toInt()
            val marginY = (source.height * 0.015f).toInt()
            left = (left - marginX).coerceAtLeast(0)
            top = (top - marginY).coerceAtLeast(0)
            right = (right + marginX).coerceAtMost(source.width - 1)
            bottom = (bottom + marginY).coerceAtMost(source.height - 1)
            return Bitmap.createBitmap(source, left, top, right - left + 1, bottom - top + 1)
        }

        private fun drawCityImage(canvas: Canvas, bitmap: Bitmap?, bounds: RectF) {
            if (bitmap == null) return
            // Normalize every source image to the same fixed viewport. This avoids
            // apparent size changes when departure and arrival airports swap places.
            // The artwork files are already composed for this compact city badge.
            canvas.save()
            canvas.clipRect(bounds)
            canvas.drawBitmap(bitmap, null, bounds, imagePaint)
            canvas.restore()
        }
    }

    private fun monthlySummary(flights: List<JSONObject>, monthDate: java.time.ZonedDateTime?): View {
        val sameMonth = if (monthDate == null) flights else flights.filter {
            parseInstant(it.optString("startDateTime"))?.atZone(moscow)?.let {
                it.year == monthDate.year && it.month == monthDate.month
            } == true
        }
        var workMinutes = 0L
        var passengerMinutes = 0L
        for (f in sameMonth) {
            val start = parseInstant(f.optString("startDateTime")) ?: continue
            val end = parseInstant(f.optString("endDateTime")) ?: continue
            val mins = java.time.Duration.between(start, end).toMinutes().coerceAtLeast(0)
            if (f.optBoolean("deadhead", false)) passengerMinutes += mins else workMinutes += mins
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable(
                GradientDrawable.Orientation.LEFT_RIGHT,
                intArrayOf(Color.rgb(16, 91, 143), Color.rgb(33, 132, 180))
            ).apply { cornerRadius = dp(18).toFloat() }
        }
        val title = TextView(this).apply {
            text = "✈  ПЛАНОВЫЙ НАЛЁТ ЗА МЕСЯЦ"
            textSize = 16f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val work = TextView(this).apply {
            text = formatHoursMinutes(workMinutes)
            textSize = 30f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(8), 0, 0)
        }
        val passenger = TextView(this).apply {
            text = "+ пассажиром ${formatHoursMinutes(passengerMinutes)}"
            textSize = 13f
            setTextColor(Color.rgb(225, 239, 249))
        }
        box.addView(title)
        box.addView(work)
        box.addView(passenger)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(dp(2), dp(20), dp(2), dp(22))
        box.layoutParams = lp
        return box
    }

    // Reports JSON structure only. Never displays field values, tokens, names, or other personal data.
    private fun describeStructure(root: JSONObject): String {
        val out = StringBuilder()
        out.append("Корневые поля: ").append(root.keys().asSequence().toList().joinToString(", ")).append("\n")
        val payload = root.opt("payload")
        if (payload is JSONObject) {
            out.append("payload: object; поля: ")
                .append(payload.keys().asSequence().toList().joinToString(", ")).append("\n")
            appendArrayInfo(out, "payload.activities", payload.opt("activities"))
            appendArrayInfo(out, "payload.flights", payload.opt("flights"))
            appendArrayInfo(out, "payload.monthGraphPlans", payload.opt("monthGraphPlans"))
            for (key in payload.keys()) {
                val value = payload.opt(key)
                if (value is JSONArray) appendArrayInfo(out, "payload.$key", value)
                if (value is JSONObject) {
                    out.append("payload.").append(key).append(": object; поля: ")
                        .append(value.keys().asSequence().toList().joinToString(", ")).append("\n")
                    for (nestedKey in value.keys()) {
                        val nested = value.opt(nestedKey)
                        if (nested is JSONArray) appendArrayInfo(out, "payload.$key.$nestedKey", nested)
                    }
                }
            }
        } else if (payload is JSONArray) {
            appendArrayInfo(out, "payload", payload)
        } else {
            out.append("Тип payload: ").append(payload?.javaClass?.simpleName ?: "отсутствует").append("\n")
        }
        if (out.length > 6000) return out.substring(0, 6000)
        return out.toString()
    }

    private fun appendArrayInfo(out: StringBuilder, path: String, value: Any?) {
        if (value !is JSONArray) return
        out.append(path).append(": array, элементов=").append(value.length())
        val first = value.optJSONObject(0)
        if (first != null) {
            out.append(", поля первого объекта=")
                .append(first.keys().asSequence().toList().joinToString(", "))
            val flights = first.opt("flights")
            if (flights is JSONArray) out.append(", flights элементов=").append(flights.length())
        }
        out.append("\n")
    }

    private fun flightDuration(f: JSONObject): String {
        val startInstant = parseInstant(f.optString("startDateTime"))
        val endInstant = parseInstant(f.optString("endDateTime"))
        if (startInstant == null || endInstant == null) return "—:—"
        val minutes = java.time.Duration.between(startInstant, endInstant).toMinutes().coerceAtLeast(0)
        return String.format(Locale.ROOT, "%d:%02d", minutes / 60, minutes % 60)
    }

    private fun flightCard(f: JSONObject): View {
        val deadhead = f.optBoolean("deadhead", false)
        val number = displayFlightNumber(f.optString("flightNum", f.optString("name", "Рейс")))
        val dep = f.optString("departureAirport", "—")
        val arr = f.optString("arrivalAirport", "—")
        val start = formatTime(f.optString("startDateTime"))
        val end = formatTime(f.optString("endDateTime"))

        val card = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(18).toFloat()
                setStroke(dp(1), Color.rgb(225, 231, 236))
            }
            elevation = dp(2).toFloat()
            clipChildren = false
            clipToPadding = false
            minimumHeight = dp(164)
        }

        // Left side: flight number, route and times. The illustration itself
        // identifies a working flight (yoke) or a passenger flight (window).
        val leftColumn = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(9), 0, dp(27))
        }
        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val numberView = TextView(this).apply {
            text = number
            textSize = 21f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(20, 43, 72))
            includeFontPadding = false
        }
        headerRow.addView(numberView)

        val route = TextView(this).apply {
            text = "$dep  →  $arr"
            textSize = 26f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(17, 39, 68))
            includeFontPadding = false
            setPadding(0, dp(8), 0, dp(5))
        }
        val cityNames = TextView(this).apply {
            text = "${cityForAirport(dep)} — ${cityForAirport(arr)}"
            textSize = 14f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setTextColor(Color.rgb(112, 128, 145))
            includeFontPadding = false
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            setPadding(0, dp(1), 0, dp(7))
        }
        val timeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val clock = TextView(this).apply {
            text = "◷"
            textSize = 21f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
            setTextColor(Color.rgb(91, 111, 130))
            includeFontPadding = false
            setPadding(0, 0, dp(7), 0)
        }
        val times = TextView(this).apply {
            text = "$start — $end"
            textSize = 18f
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
            setTextColor(Color.rgb(65, 83, 104))
            includeFontPadding = false
        }
        timeRow.addView(clock)
        timeRow.addView(times)
        leftColumn.addView(headerRow)
        leftColumn.addView(route)
        leftColumn.addView(cityNames)
        leftColumn.addView(timeRow)

        val icon = ImageView(this).apply {
            setImageResource(if (deadhead) R.drawable.window_art else R.drawable.yoke_art)
            contentDescription = if (deadhead) "Иллюминатор" else "Штурвал Boeing 737"
            scaleType = ImageView.ScaleType.FIT_CENTER
            adjustViewBounds = true
        }

        // A dedicated right-hand column keeps the illustration and the duration
        // tab on one centre line, regardless of their different widths.
        val durationBadge = TextView(this).apply {
            text = "✈  ${flightDuration(f)}"
            textSize = 18f
            typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.BOLD)
            setTextColor(Color.rgb(22, 61, 96))
            gravity = Gravity.CENTER
            includeFontPadding = false
            setPadding(dp(17), dp(9), dp(17), dp(10))
            background = GradientDrawable().apply {
                setColor(Color.rgb(226, 241, 251))
                setStroke(dp(1), Color.rgb(91, 166, 211))
                val r = dp(15).toFloat()
                cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }

        val screenWidthDp = (resources.displayMetrics.widthPixels / resources.displayMetrics.density).toInt()
        val leftWidth = (screenWidthDp * 0.53f).toInt()
        card.addView(leftColumn, FrameLayout.LayoutParams(dp(leftWidth), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.START or Gravity.CENTER_VERTICAL))

        val rightColumn = FrameLayout(this).apply {
            clipChildren = false
            clipToPadding = false
        }
        val iconWidth = if (deadhead) 116 else 104
        val iconHeight = if (deadhead) 100 else 88
        rightColumn.addView(icon, FrameLayout.LayoutParams(dp(iconWidth), dp(iconHeight), Gravity.TOP or Gravity.CENTER_HORIZONTAL).apply {
            topMargin = dp(if (deadhead) 7 else 10)
        })
        rightColumn.addView(durationBadge, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL))
        card.addView(rightColumn, FrameLayout.LayoutParams(dp(142), ViewGroup.LayoutParams.MATCH_PARENT, Gravity.END).apply {
            rightMargin = dp(8)
        })

        setFlightClickTarget(card, f)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(164))
        lp.setMargins(0, 0, 0, dp(10))
        card.layoutParams = lp
        return card
    }

    // Route taps from the card and all of its visual children to the same handler.
    // This avoids a child view/background layer swallowing the touch event.
    private fun setFlightClickTarget(view: View, flight: JSONObject) {
        view.isClickable = true
        view.isFocusable = true
        view.setOnClickListener { openFlightDetails(flight) }
        if (view is ViewGroup) {
            for (i in 0 until view.childCount) {
                setFlightClickTarget(view.getChildAt(i), flight)
            }
        }
    }

    private fun showScheduleList() {
        detailsPanel.visibility = View.GONE
        scheduleScroll.visibility = View.VISIBLE
        status.visibility = View.VISIBLE
        scheduleScroll.requestLayout()
    }

    private fun openFlightDetails(f: JSONObject) {
        val pairingId = f.optString("pairingId", "")
        detailsContent.removeAllViews()
        scheduleScroll.visibility = View.GONE
        detailsPanel.visibility = View.VISIBLE
        detailsPanel.bringToFront()
        detailsPanel.requestLayout()
        status.visibility = View.GONE

        val title = TextView(this).apply {
            text = "Подробности рейса ${displayFlightNumber(f.optString("flightNum", f.optString("name", "")))}"
            textSize = 22f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(25, 42, 62))
            setPadding(dp(8), dp(12), dp(8), dp(12))
        }
        detailsContent.addView(title)
        addDetailText("Маршрут", "${f.optString("departureAirport", "—")} → ${f.optString("arrivalAirport", "—")}")
        addDetailText("Время", "${formatTime(f.optString("startDateTime"))} — ${formatTime(f.optString("endDateTime"))} · МСК")
        addDetailText("Статус", f.optString("status", "Не указан"))
        addDetailText("Тип", if (f.optBoolean("deadhead", false)) "Пассажирский перелёт" else "Рабочий рейс")

        if (pairingId.isBlank() || pairingId == "null") {
            addDetailText("Дополнительные сведения", "Для этого рейса в календаре не найден pairingId. Подробный запрос выполнить нельзя.", true)
            return
        }
        addDetailText("Загрузка", "Получаю подробности рейса и состав экипажа…")
        val flightId = f.optString("id", "")
        if (flightId.isBlank() || flightId == "null") {
            addDetailText("Дополнительные сведения", "Для этого рейса в календаре не найден flightId. Подробный запрос выполнить нельзя.", true)
            return
        }
        val safePairingId = pairingId
        val safeFlightId = flightId
        val js = """(function(){
          try {
            const token = localStorage.getItem('JWT_TOKEN');
            if (!token) { CrewBridge.onFlightInfo('', 'Не найдена авторизованная сессия. Войдите заново.'); return; }
            const auth = token.startsWith('Bearer ') ? token : 'Bearer ' + token;
            const url = '/gate/pers_area/api/v3/calendar/pilots/flight_info?pairingId=' + encodeURIComponent(${org.json.JSONObject.quote(safePairingId)}) + '&flightId=' + encodeURIComponent(${org.json.JSONObject.quote(safeFlightId)});
            fetch(url, {method:'GET', headers:{'Authorization':auth, 'Accept':'application/json'}})
              .then(r => r.text().then(t => ({ok:r.ok, status:r.status, text:t})))
              .then(x => {
                if (!x.ok) { CrewBridge.onFlightInfo('', 'HTTP ' + x.status); return; }
                try {
                  const data = JSON.parse(x.text);
                  const keys = data && typeof data === 'object' ? Object.keys(data).join(', ') : typeof data;
                  const payload = data && data.payload;
                  const payloadInfo = payload && typeof payload === 'object'
                    ? (Array.isArray(payload) ? 'array, элементов=' + payload.length : 'object, поля=' + Object.keys(payload).join(', '))
                    : (payload === undefined ? 'отсутствует' : typeof payload);
                  if (data.empty === true || !payload || (typeof payload === 'object' && !Array.isArray(payload) && Object.keys(payload).length === 0)) {
                    const bodyStatus = data && data.status !== undefined ? String(data.status).slice(0, 120) : 'не указан';
                    const bodyError = data && data.error !== undefined
                      ? (typeof data.error === 'string' ? data.error : JSON.stringify(data.error)).slice(0, 500)
                      : 'не указан';
                    const bodyPath = data && data.path !== undefined ? String(data.path).split('?')[0].slice(0, 180) : 'не указан';
                    CrewBridge.onFlightInfo('', 'HTTP ' + x.status + '. Статус сервера: ' + bodyStatus + '. Ошибка: ' + bodyError + '. Путь: ' + bodyPath + '. Корневые поля: ' + keys + '. payload: ' + payloadInfo);
                    return;
                  }
                } catch(e) {
                  CrewBridge.onFlightInfo('', 'HTTP 200, ответ не является корректным JSON.');
                  return;
                }
                CrewBridge.onFlightInfo(x.text, '');
              })
              .catch(e => CrewBridge.onFlightInfo('', 'Ошибка сети: ' + e.message));
          } catch(e) { CrewBridge.onFlightInfo('', 'Ошибка: ' + e.message); }
        })();"""
        web.evaluateJavascript(js, null)
    }

    private fun renderFlightDetails(root: JSONObject) {
        detailsContent.removeAllViews()
        val payload = root.optJSONObject("payload") ?: JSONObject()
        if (root.optBoolean("empty", false) || payload.length() == 0) {
            addDetailText("Подробности недоступны", "Сервер не вернул данные по этому рейсу.", true)
            return
        }

        val flight = payload.optJSONObject("flight") ?: JSONObject()
        val assignment = payload.optJSONObject("assignment") ?: JSONObject()
        val flightNum = displayFlightNumber(
            flight.optString("flightNum", flight.optString("name", "Рейс"))
        )
        val departure = flight.optString("departureAirport", "—")
        val arrival = flight.optString("arrivalAirport", "—")
        val departureTime = formatTime(flight.optString("departureDateTime",
            flight.optString("startDateTime", "—")))
        val arrivalTime = formatTime(flight.optString("arrivalDateTime",
            flight.optString("endDateTime", "—")))
        val dateRaw = flight.optString("departureDateTime",
            flight.optString("startDateTime", ""))
        val dateLabel = formatDate(dateRaw)

        val heading = TextView(this).apply {
            text = "Рейс $flightNum"
            textSize = 24f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(30, 42, 58))
            setPadding(dp(6), dp(10), dp(6), dp(8))
        }
        detailsContent.addView(heading)
        if (dateLabel.isNotBlank()) addDetailText("Дата", dateLabel)
        addDetailText("Время", "$departureTime — $arrivalTime")
        addDetailText("Маршрут", "$departure → $arrival")

        // For passenger flights show the aircraft type; working flights are on the user's regular type.
        if (flight.optBoolean("deadhead", false)) {
            val aircraft = flight.optString("aircraftType",
                flight.optString("aircraft", ""))
            if (aircraft.isNotBlank()) addDetailText("Тип ВС", aircraft)
        }

        val crewAdded = addCrewSection("Экипаж", payload.optJSONArray("pilots"),
            payload.optJSONArray("stewards"))
        if (!crewAdded) addDetailText("Экипаж", "Состав экипажа пока не предоставлен.")
    }

    private fun addCrewSection(title: String, pilots: JSONArray?, stewards: JSONArray?): Boolean {
        val total = (pilots?.length() ?: 0) + (stewards?.length() ?: 0)
        if (total == 0) return false
        addSectionTitle(title)
        addCrewPeople(pilots)
        addCrewPeople(stewards)
        return true
    }

    private fun addCrewPeople(crew: JSONArray?) {
        if (crew == null) return
        for (i in 0 until crew.length()) {
            val person = crew.optJSONObject(i) ?: continue
            val name = person.optString("fullName", "Сотрудник")
            val role = person.optString("role", "Должность не указана")
            val phone = sequenceOf("personalPhone", "phone", "phoneNumber", "mobilePhone")
                .map { person.optString(it, "") }
                .firstOrNull { it.isNotBlank() }
                ?: ""

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(14), dp(10), dp(14), dp(10))
                background = detailCardBackground()
            }
            val nameView = TextView(this).apply {
                text = name
                textSize = 16f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(25, 42, 62))
            }
            val roleView = TextView(this).apply {
                text = role
                textSize = 14f
                setTextColor(Color.rgb(90, 103, 118))
                setPadding(0, dp(3), 0, 0)
            }
            card.addView(nameView)
            card.addView(roleView)

            if (phone.isNotBlank()) {
                val phoneView = TextView(this).apply {
                    text = "Телефон: $phone"
                    textSize = 14f
                    setTextColor(Color.rgb(25, 95, 145))
                    setPadding(0, dp(5), 0, 0)
                    paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
                    isClickable = true
                    isFocusable = true
                    setOnClickListener {
                        try {
                            startActivity(android.content.Intent(
                                android.content.Intent.ACTION_DIAL,
                                android.net.Uri.parse("tel:" + phone.replace(Regex("[^+0-9]"), ""))
                            ))
                        } catch (_: Exception) { }
                    }
                }
                card.addView(phoneView)
            }

            val lp = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
            lp.setMargins(dp(2), dp(4), dp(2), dp(6))
            detailsContent.addView(card, lp)
        }
    }

    private fun formatDate(value: String): String {
        if (value.isBlank()) return ""
        return try {
            val instant = java.time.Instant.parse(value)
            val date = instant.atZone(java.time.ZoneOffset.UTC).toLocalDate()
            val formatter = java.time.format.DateTimeFormatter.ofPattern(
                "d MMMM yyyy", java.util.Locale("ru")
            )
            date.format(formatter)
        } catch (_: Exception) {
            value.substringBefore("T")
        }
    }

    private fun addJsonFields(title: String, obj: JSONObject) {
        addSectionTitle(title)
        val skip = setOf("id", "employeeId", "pairingId")
        for (key in obj.keys().asSequence().toList()) {
            if (key in skip) continue
            val value = obj.opt(key) ?: continue
            if (value == JSONObject.NULL) continue
            val rendered = when (value) {
                is JSONObject -> value.keys().asSequence().toList().joinToString(", ")
                is JSONArray -> "${value.length()} элементов"
                else -> value.toString()
            }
            if (rendered.isBlank()) continue
            addDetailText(humanFieldName(key), rendered)
        }
    }

    private fun addSectionTitle(text: String) {
        val view = TextView(this).apply {
            this.text = text
            textSize = 18f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(25, 83, 125))
            setPadding(dp(6), dp(16), dp(6), dp(8))
        }
        detailsContent.addView(view)
    }

    private fun addDetailText(label: String, value: String, warning: Boolean = false) {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = detailCardBackground()
        }
        val labelView = TextView(this).apply {
            text = label
            textSize = 12f
            setTextColor(Color.rgb(112, 124, 137))
        }
        val valueView = TextView(this).apply {
            text = value
            textSize = 15f
            setTextColor(if (warning) Color.rgb(160, 65, 45) else Color.rgb(30, 42, 58))
            setPadding(0, dp(3), 0, 0)
        }
        card.addView(labelView); card.addView(valueView)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(dp(2), dp(3), dp(2), dp(5))
        detailsContent.addView(card, lp)
    }

    private fun detailCardBackground(): GradientDrawable = GradientDrawable().apply {
        setColor(Color.WHITE)
        cornerRadius = dp(12).toFloat()
        setStroke(dp(1), Color.rgb(225, 231, 236))
    }

    private fun humanFieldName(key: String): String {
        val known = mapOf(
            "flightNum" to "Номер рейса", "carrier" to "Перевозчик",
            "departureAirport" to "Аэропорт вылета", "arrivalAirport" to "Аэропорт прилёта",
            "startDateTime" to "Вылет", "endDateTime" to "Прилёт", "turnoutTime" to "Явка",
            "deadhead" to "Пассажирский перелёт", "status" to "Статус", "type" to "Тип",
            "name" to "Название", "fullName" to "ФИО", "role" to "Должность",
            "phone" to "Телефон", "phoneNumber" to "Телефон", "email" to "Электронная почта",
            "aircraft" to "Воздушное судно", "aircraftType" to "Тип ВС", "registration" to "Регистрация ВС",
            "duration" to "Продолжительность", "crew" to "Экипаж", "base" to "База"
        )
        return known[key] ?: key.replace(Regex("([a-z])([A-Z])"), "\$1 \$2").replaceFirstChar { it.uppercase(Locale("ru")) }
    }

    private fun formatDurationCountdown(duration: java.time.Duration): String {
        val days = duration.toDays()
        val hours = duration.toHours() % 24
        val minutes = duration.toMinutes() % 60
        return if (days > 0) "${days} д ${hours} ч ${minutes} мин" else "${hours} ч ${minutes} мин"
    }

    private fun formatHoursMinutes(minutes: Long): String = "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"

    private fun dateKey(value: String): String = try {
        Instant.parse(value).atZone(moscow).format(dateFmt)
    } catch (_: Exception) { value.take(10) }

    private fun parseInstant(value: String): Instant? {
        if (value.isBlank()) return null
        try { return Instant.parse(value) } catch (_: Exception) { }
        try {
            val normalized = value.replace(Regex("([+-]\\d{2})(\\d{2})$"), "$1:$2")
            return java.time.OffsetDateTime.parse(normalized).toInstant()
        } catch (_: Exception) { }
        try { return java.time.LocalDateTime.parse(value).atZone(moscow).toInstant() }
        catch (_: Exception) { }
        return null
    }

    private fun formatTime(value: String): String = parseInstant(value)?.atZone(moscow)?.format(timeFmt) ?: "—"

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (webReady && web.canGoBack() && loginPanel.visibility == View.VISIBLE) web.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        if (webReady) web.destroy()
        super.onDestroy()
    }
}
