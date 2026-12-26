package ru.crewpersonal

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.graphics.Color
import android.view.Gravity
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
            status.text = "Календарь получен, но рейсы не найдены.\n\n$meta\n\nДиагностика структуры ответа (только названия полей и количества):\n" + describeStructure(root)
            return
        }
        status.text = "Загружено рейсов: ${flights.size}. Время отображается по Москве.\n$meta"
        val grouped = flights.groupBy { dateKey(it.optString("startDateTime")) }
        for ((day, dayFlights) in grouped) {
            val heading = TextView(this).apply {
                text = day
                textSize = 17f
                typeface = android.graphics.Typeface.DEFAULT_BOLD
                setTextColor(Color.rgb(28, 51, 76))
                setPadding(dp(8), dp(14), dp(8), dp(6))
            }
            scheduleList.addView(heading)
            for (f in dayFlights) scheduleList.addView(flightCard(f))
        }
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
            setPadding(dp(14), dp(12), dp(14), dp(12))
            setBackgroundColor(Color.WHITE)
            elevation = dp(2).toFloat()
        }
        val type = if (deadhead) "ПАССАЖИРСКИЙ" else "РАБОЧИЙ"
        val top = TextView(this).apply {
            text = "$type  ·  $number"
            textSize = 13f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(if (deadhead) Color.rgb(100, 105, 120) else Color.rgb(25, 95, 155))
        }
        val route = TextView(this).apply {
            text = "$dep  →  $arr"
            textSize = 21f
            typeface = android.graphics.Typeface.DEFAULT_BOLD
            setTextColor(Color.rgb(30, 42, 58))
            setPadding(0, dp(5), 0, dp(4))
        }
        val times = TextView(this).apply {
            text = "$start — $end   ·   Явка $turnout МСК"
            textSize = 14f
            setTextColor(Color.rgb(75, 85, 98))
        }
        card.addView(top)
        card.addView(route)
        card.addView(times)
        val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        lp.setMargins(0, 0, 0, dp(9))
        card.layoutParams = lp
        return card
    }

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
