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
        web.settings.textZoom = 100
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
                        meta.content='width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no';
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
            te
