package ru.crewpersonal

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.view.ViewGroup
import android.graphics.Color
import android.view.Gravity

class MainActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var status: TextView
    private val origin = "https://crew-pers-area.aeroflot.ru"

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        CookieManager.getInstance().setAcceptCookie(true)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.rgb(242, 245, 251))
        }
        val header = TextView(this).apply {
            text = "CREW PERSONAL  ·  Android"
            textSize = 20f
            setTextColor(Color.rgb(24, 42, 64))
            gravity = Gravity.CENTER_VERTICAL
            setPadding(20, 18, 20, 12)
        }
        status = TextView(this).apply {
            text = "Войди в официальный личный кабинет ниже. Пароль вводится только на сайте Аэрофлота."
            textSize = 14f
            setPadding(20, 8, 20, 12)
        }
        web = WebView(this)
        web.settings.javaScriptEnabled = true
        web.settings.domStorageEnabled = true
        web.settings.databaseEnabled = true
        web.settings.allowFileAccess = false
        web.settings.allowContentAccess = false
        web.webChromeClient = WebChromeClient()
        web.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String) {
                status.text = if (url.startsWith(origin)) "Страница Аэрофлота открыта. После входа нажми «Проверить сессию»." else "Открыта страница сайта."
            }
        }
        val check = Button(this).apply {
            text = "Проверить сессию (без показа секретов)"
            setOnClickListener {
                web.evaluateJavascript("""(function(){
                  const keys=[]; for(let i=0;i<localStorage.length;i++) keys.push(localStorage.key(i));
                  const ss=[]; for(let i=0;i<sessionStorage.length;i++) ss.push(sessionStorage.key(i));
                  return JSON.stringify({url:location.href, origin:location.origin, localStorageKeys:keys, sessionStorageKeys:ss});
                })()""") { result -> status.text = "Диагностика (названия ключей без значений): $result" }
            }
        }
        root.addView(header)
        root.addView(status)
        root.addView(check)
        root.addView(web, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        web.loadUrl("$origin/login")
    }

    @Deprecated("Deprecated in Android API")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    override fun onDestroy() {
        if (::web.isInitialized) web.destroy()
        super.onDestroy()
    }
}
