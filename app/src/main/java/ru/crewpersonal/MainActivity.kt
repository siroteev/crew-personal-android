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
import android.widget.FrameLayout
import java.net.HttpURLConnection
import java.net.URLEncoder
import java.net.URL
import java.io.File
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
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
    private lateinit var syncButton: Button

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
        val header = TextView(this).apply {
            text = "CREW PERSONAL"
            textSize = 23f
            setTextColor(Color.rgb(25, 42, 62))
            setPadding(dp(20), dp(18), dp(20), dp(12))
            typeface = android.graphics.Typeface.DEFAULT_BOLD
        }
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
            text = "Авторизация обнаружена. Загрузи расписание."
            textSize = 14f
            setTextColor(Color.rgb(70, 82, 96))
            setPadding(dp(18), dp(6), dp(18), dp(10))
        }
        syncButton = Button(this).apply {
            text = "Обновить расписание"
            setOnClickListener { loadSchedule() }
        }
        dashboard.addView(status)
        dashboard.addView(syncButton)
        val scroll = ScrollView(this)
        scheduleList = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(20))
        }
        scroll.addView(scheduleList)
        dashboard.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(dashboard, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.loadUrl("$origin/login")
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
            status.text = "Сессия найдена на устройстве. Загружаю календарь…"
            loadSchedule()
        }
    }

    private fun loadSchedule() {
        syncButton.isEnabled = false
        status.text = "Запрашиваю календарь из личного кабинета…"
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
                syncButton.isEnabled = true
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
            status.text = "Календарь получен, но рейсы не найдены."
            return
        }

        status.text = "Загружено рейсов: ${flights.size} · Москва, UTC+3"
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
        val number = f.optString("flightNum", f.optString("name", "Рейс"))
        val dep = f.optString("departureAirport", "—").uppercase(Locale.ROOT)
        val arr = f.optString("arrivalAirport", "—").uppercase(Locale.ROOT)
        val deadhead = f.optBoolean("deadhead", false)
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
            setPadding(0, dp(5), 0, dp(14))
        }
        val countdown = TextView(this).apply {
            val remaining = turnout?.let { java.time.Duration.between(Instant.now(), it).coerceAtLeast(java.time.Duration.ZERO) }
            text = "До явки · Москва\n${remaining?.let { formatDurationCountdown(it) } ?: "Время явки уточняется"}"
            textSize = 19f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
        }
        val times = TextView(this).apply {
            text = "Вылет $start   ·   Прилёт $end"
            textSize = 14f
            setTextColor(Color.rgb(235, 243, 250))
            setPadding(0, dp(14), 0, 0)
        }
        content.addView(label)
        content.addView(flight)
        content.addView(route)
        content.addView(kind)
        content.addView(countdown)
        content.addView(times)
        card.addView(content, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM
        ))
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(dp(2), dp(12), dp(2), dp(8))
        card.layoutParams = lp
        card.minimumHeight = dp(250)
        loadCityPhotos(dep, depCity, arr, arrCity, photoBackground)
        return card
    }

    private fun cityForAirport(code: String): String = when (code) {
        "SVO", "DME", "VKO", "ZIA" -> "Moscow"
        "LED" -> "Saint Petersburg"
        "AER" -> "Sochi"
        "IKT" -> "Irkutsk"
        "OVB" -> "Novosibirsk"
        "CXR" -> "Krasnoyarsk"
        "SVX" -> "Yekaterinburg"
        "KZN" -> "Kazan"
        "KGD" -> "Kaliningrad"
        "KHV" -> "Khabarovsk"
        "VVO" -> "Vladivostok"
        "MRV" -> "Mineralnye Vody"
        "UFA" -> "Ufa"
        "ROV" -> "Rostov-on-Don"
        "TJM" -> "Tyumen"
        "KJA" -> "Krasnoyarsk"
        else -> code
    }

    private fun loadCityPhotos(depCode: String, depCity: String, arrCode: String, arrCity: String,
                               target: CitySplitBackgroundView) {
        Thread {
            val left = loadOrFindCityPhoto(depCode, depCity)
            val right = loadOrFindCityPhoto(arrCode, arrCity)
            runOnUiThread { target.setBitmaps(left, right) }
        }.start()
    }

    // Stable per-airport cache: once selected, the city photo remains the same on later launches.
    private fun loadOrFindCityPhoto(code: String, city: String): Bitmap? {
        val dir = File(filesDir, "city_backgrounds").apply { mkdirs() }
        val cached = File(dir, "$code.jpg")
        if (cached.exists() && cached.length() > 2048) {
            BitmapFactory.decodeFile(cached.absolutePath)?.let { return it }
        }

        // Commons search can return weak or empty matches for a long phrase.
        // Try a few focused queries and accept only actual image thumbnails.
        val queries = listOf(
            "$city landmark panorama",
            "$city skyline",
            "$city cityscape"
        )

        for (searchText in queries) {
            var connection: HttpURLConnection? = null
            try {
                val params = listOf(
                    "action=query",
                    "generator=search",
                    "gsrsearch=" + URLEncoder.encode(searchText, "UTF-8"),
                    "gsrnamespace=6",
                    "gsrwhat=text",
                    "gsrlimit=20",
                    "prop=imageinfo",
                    "iiprop=url|mime|size",
                    "iiurlwidth=1100",
                    "format=json"
                ).joinToString("&")
                val api = "https://commons.wikimedia.org/w/api.php?$params"
                connection = (URL(api).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12000
                    readTimeout = 15000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty(
                        "User-Agent",
                        "CrewPersonalAndroid/1.0 (https://github.com/siroteev/crew-personal-android)"
                    )
                }

                val codeHttp = connection.responseCode
                if (codeHttp !in 200..299) {
                    connection.disconnect()
                    connection = null
                    continue
                }

                val jsonText = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                connection.disconnect()
                connection = null

                val pages = JSONObject(jsonText).optJSONObject("query")?.optJSONObject("pages")
                    ?: continue
                val candidates = mutableListOf<String>()
                val keys = pages.keys()
                while (keys.hasNext()) {
                    val page = pages.optJSONObject(keys.next()) ?: continue
                    val info = page.optJSONArray("imageinfo")?.optJSONObject(0) ?: continue
                    val mime = info.optString("mime", "")
                    if (mime.isNotBlank() && !mime.startsWith("image/")) continue
                    val thumb = info.optString("thumburl", "")
                    if (thumb.startsWith("https://upload.wikimedia.org/")) {
                        candidates.add(thumb)
                    }
                }

                // Try candidates until a decodable bitmap is obtained.
                for (imageUrl in candidates) {
                    var imageConnection: HttpURLConnection? = null
                    try {
                        imageConnection = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                            connectTimeout = 12000
                            readTimeout = 20000
                            instanceFollowRedirects = true
                            setRequestProperty(
                                "User-Agent",
                                "CrewPersonalAndroid/1.0 (https://github.com/siroteev/crew-personal-android)"
                            )
                        }
                        if (imageConnection.responseCode !in 200..299) continue
                        val bytes = imageConnection.inputStream.use { it.readBytes() }
                        if (bytes.isEmpty()) continue
                        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: continue
                        // Cache the successfully decoded image only; never cache an error/HTML response.
                        cached.writeBytes(bytes)
                        return bitmap
                    } catch (_: Exception) {
                        // Try the next Commons result.
                    } finally {
                        imageConnection?.disconnect()
                    }
                }
            } catch (_: Exception) {
                // Try the next search phrase.
            } finally {
                connection?.disconnect()
            }
        }
        return null
    }

    private inner class CitySplitBackgroundView(context: android.content.Context) : View(context) {
        private var leftBitmap: Bitmap? = null
        private var rightBitmap: Bitmap? = null
        private val imagePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(105, 5, 30, 52) }
        private val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 220, 238, 248)
            strokeWidth = dp(2).toFloat()
        }
        private val planePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = dp(25).toFloat()
            textAlign = Paint.Align.CENTER
        }

        fun setBitmaps(left: Bitmap?, right: Bitmap?) {
            leftBitmap = left
            rightBitmap = right
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat(); val h = height.toFloat()
            val split = Path().apply {
                moveTo(w * 0.68f, 0f); lineTo(w, 0f); lineTo(w, h); lineTo(w * 0.32f, h); close()
            }
            drawCover(canvas, leftBitmap, RectF(0f, 0f, w, h))
            canvas.save()
            canvas.clipPath(split)
            drawCover(canvas, rightBitmap, RectF(0f, 0f, w, h))
            canvas.restore()
            canvas.drawRect(0f, 0f, w, h, shadePaint)
            canvas.drawLine(w * 0.68f, 0f, w * 0.32f, h, dividerPaint)
            canvas.drawText("✈", w * 0.5f, h * 0.57f, planePaint)
        }

        private fun drawCover(canvas: Canvas, bitmap: Bitmap?, bounds: RectF) {
            if (bitmap == null) return
            val scale = maxOf(bounds.width() / bitmap.width, bounds.height() / bitmap.height)
            val dw = bitmap.width * scale; val dh = bitmap.height * scale
            val left = bounds.centerX() - dw / 2f; val top = bounds.centerY() - dh / 2f
            canvas.drawBitmap(bitmap, null, RectF(left, top, left + dw, top + dh), imagePaint)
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

    private fun flightCard(f: JSONObject): View {
        val deadhead = f.optBoolean("deadhead", false)
        val number = f.optString("flightNum", f.optString("name", "Рейс"))
        val dep = f.optString("departureAirport", "—")
        val arr = f.optString("arrivalAirport", "—")
        val start = formatTime(f.optString("startDateTime"))
        val end = formatTime(f.optString("endDateTime"))
        val turnout = formatTime(f.optString("turnoutTime"))

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(17).toFloat()
                setStroke(dp(1), Color.rgb(225, 231, 236))
            }
            elevation = dp(2).toFloat()
        }
        val type = TextView(this).apply {
            text = (if (deadhead) "ПАССАЖИРСКИЙ" else "РАБОЧИЙ") + "  ·  $number"
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(if (deadhead) Color.rgb(145, 155, 165) else Color.rgb(25, 95, 145))
        }
        val route = TextView(this).apply {
            text = "$dep  →  $arr"
            textSize = 23f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(30, 42, 58))
            setPadding(0, dp(7), 0, dp(5))
        }
        val times = TextView(this).apply {
            text = "$start — $end   ·   Явка $turnout МСК"
            textSize = 14f
            setTextColor(Color.rgb(95, 105, 118))
        }
        card.addView(type)
        card.addView(route)
        card.addView(times)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 0, 0, dp(9))
        card.layoutParams = lp
        return card
    }

    private fun parseInstant(value: String): Instant? = try {
        Instant.parse(value)
    } catch (_: Exception) { null }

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

    private fun formatTime(value: String): String = try {
        Instant.parse(value).atZone(moscow).format(timeFmt)
    } catch (_: Exception) { "—" }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack() && loginPanel.visibility == View.VISIBLE) web.goBack()
        else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}
