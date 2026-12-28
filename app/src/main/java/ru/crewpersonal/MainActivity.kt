package ru.crewpersonal

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.net.Uri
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
    private lateinit var loginPanel: LinearLayout
    private lateinit var dashboard: LinearLayout
    private lateinit var status: TextView
    private lateinit var scheduleList: LinearLayout
    private lateinit var scheduleScroll: PullRefreshScrollView
    private lateinit var detailsPanel: LinearLayout
    private lateinit var detailsContent: LinearLayout
    private var detailsDeadhead: Boolean = false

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
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.databaseEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.addJavascriptInterface(Bridge(), "CrewBridge")
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                if (url.startsWith(origin)) startAuthWatcher(view)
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
        private var triggered = false

        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downY = event.y
                    triggered = false
                }
                MotionEvent.ACTION_MOVE -> {
                    if (!triggered && scrollY == 0 && event.y - downY > dp(92)) {
                        triggered = true
                        onRefresh()
                    }
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> triggered = false
            }
            return super.onTouchEvent(event)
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
                    return@runOnUiThread
                }
                try {
                    renderSchedule(JSONObject(json), meta)
                } catch (e: Exception) {
                    status.text = "Не удалось разобрать ответ календаря: ${e.message}\n\n" + meta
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
        detailsDeadhead = deadhead
        val turnout = parseInstant(f.optString("turnoutTime"))
        val start = formatTime(f.optString("startDateTime"))
        val end = formatTime(f.optString("endDateTime"))
        val depCity = cityForAirport(dep)
        val arrCity = cityForAirport(arr)

        val card = FrameLayout(this).apply {
            background = GradientDrawable().apply {
                setColor(Color.rgb(12, 55, 91))
                cornerRadius = dp(24).toFloat()
            }
            clipToOutline = true
            elevation = dp(5).toFloat()
        }
        val photoBackground = CitySplitBackgroundView(this)
        card.addView(photoBackground, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        ))

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(18), dp(20), dp(18))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.argb(105, 5, 31, 56), Color.argb(125, 9, 67, 103))
            ).apply { cornerRadius = dp(24).toFloat() }
        }
        val label = TextView(this).apply {
            text = "БЛИЖАЙШИЙ РЕЙС"
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val flight = TextView(this).apply {
            text = number
            textSize = 31f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            setPadding(0, dp(10), 0, 0)
        }
        val route = TextView(this).apply {
            text = "$dep  →  $arr"
            textSize = 24f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val kind = TextView(this).apply {
            text = if (deadhead) "Пассажирский перелёт" else "Рабочий рейс"
            textSize = 13f
            setTextColor(Color.rgb(230, 240, 248))
            setPadding(0, dp(5), 0, 
