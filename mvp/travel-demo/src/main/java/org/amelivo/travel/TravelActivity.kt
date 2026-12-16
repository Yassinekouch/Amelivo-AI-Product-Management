package org.amelivo.travel

import android.app.Activity
import android.os.Bundle
import android.webkit.*
import android.widget.LinearLayout
import android.widget.TextView

/** A real, local web page with fictional journeys and a simulated payment. */
class TravelActivity : Activity() {
    private lateinit var web: WebView
    private lateinit var stage: TextView
    private var kind = "train"
    private var step = 0
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        kind = savedInstanceState?.getString("kind") ?: intent.getStringExtra("kind") ?: "train"
        step = savedInstanceState?.getInt("step") ?: 0
        val cream=android.graphics.Color.rgb(246,243,235)
        fun dp(n:Int)=(n*resources.displayMetrics.density).toInt()
        val outer = LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setBackgroundColor(cream) }
        outer.setOnApplyWindowInsetsListener { v,insets -> v.setPadding(insets.systemWindowInsetLeft,insets.systemWindowInsetTop,insets.systemWindowInsetRight,insets.systemWindowInsetBottom); insets }
        stage = TextView(this).apply { text=if(kind=="flight") "FLIGHTS" else "TRAIN TICKETS"; contentDescription="Daytrip journey • $kind • $step"; textSize=13f; setTextColor(android.graphics.Color.rgb(29,51,46)); setPadding(dp(20),dp(8),dp(20),0) }
        outer.addView(stage)
        web = WebView(this).apply {
            setBackgroundColor(cream)
            settings.javaScriptEnabled=true
            settings.allowFileAccess=false; settings.allowContentAccess=false
            settings.domStorageEnabled=false
            settings.textZoom=intent.getIntExtra("textZoom",100).coerceIn(100,140)
            addJavascriptInterface(object {
                @JavascriptInterface fun stageChanged(value:Int) { if(value in 0..5) runOnUiThread { step=value; stage.contentDescription="Daytrip journey • $kind • $step" } }
            },"DaytripDemo")
            webViewClient=object:WebViewClient() {
                override fun shouldInterceptRequest(view:WebView?,request:WebResourceRequest?):WebResourceResponse? {
                    if(request?.url?.toString()?.substringBefore('?')=="https://daytrip.demo/booking") return WebResourceResponse("text/html","UTF-8",assets.open("booking.html"))
                    return WebResourceResponse("text/plain","UTF-8",java.io.ByteArrayInputStream(ByteArray(0)))
                }
                override fun shouldOverrideUrlLoading(view:WebView?,request:WebResourceRequest?)=true
                override fun onPageFinished(view:WebView?,url:String?) { web.evaluateJavascript("startDemo('$kind',$step)",null) }
            }
        }
        outer.addView(web,LinearLayout.LayoutParams(-1,0,1f))
        // Reserve room for the compact assistant so it never covers the website's next button.
        val space=android.view.View(this)
        outer.addView(space,LinearLayout.LayoutParams(-1,if(intent.getBooleanExtra("guidanceSpace",false)) dp(245) else 0))
        setContentView(outer)
        web.loadUrl("https://daytrip.demo/booking")
    }
    override fun onSaveInstanceState(outState:Bundle) { super.onSaveInstanceState(outState); outState.putString("kind",kind); outState.putInt("step",step) }
    @Deprecated("Platform back compatibility") override fun onBackPressed() { if(step in 1..4) web.evaluateJavascript("go(${step-1})",null) else finish() }
    override fun onDestroy() { web.removeJavascriptInterface("DaytripDemo"); web.destroy(); super.onDestroy() }
}
