package org.milo.prototype

import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.widget.LinearLayout
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

internal object SharingMode {
    private const val KEY="confirm_each_send"
    private fun prefs(c:Context)=c.getSharedPreferences("preferences",0)
    fun chosen(c:Context)=prefs(c).contains(KEY)
    fun manual(c:Context)=prefs(c).getBoolean(KEY,true)

    fun choose(c:Context,overlay:Boolean,done:()->Unit):Ui.Sheet {
        fun save(manual:Boolean) {
            prefs(c).edit().putBoolean(KEY,manual).apply()
            done()
        }
        val sheet=Ui.sheet(c,null,overlay=overlay)
        fun dp(n:Int)=Ui.dp(c,n)
        fun option(ask:Boolean,title:String,description:String,art:Int)=LinearLayout(c).apply {
            gravity=Gravity.CENTER_VERTICAL
            layoutParams=LinearLayout.LayoutParams(-1,-2).apply { topMargin=dp(12) }
            background=Ui.pressable(c,if(ask) Ui.pale else Color.rgb(252,239,204),20)
            setPadding(dp(10),dp(16),dp(10),dp(16))
            addView(Ui.artwork(c,art,58),LinearLayout.LayoutParams(dp(58),dp(58)))
            addView(LinearLayout(c).apply {
                orientation=LinearLayout.VERTICAL
                addView(Ui.text(c,title,21f,true).apply { setPadding(0,0,0,0) })
                addView(Ui.text(c,description,17f).apply { setPadding(0,dp(4),0,0) })
            },LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(10); marginEnd=dp(4) })
            addView(Ui.artwork(c,R.drawable.figma_7868f,18))
            contentDescription="$title. $description"
            isFocusable=true
            setOnClickListener { sheet.dismiss(); save(ask) }
        }
        sheet.content(LinearLayout(c).apply {
            gravity=Gravity.CENTER_VERTICAL
            setPadding(0,dp(24),0,dp(4))
            addView(Ui.text(c,"Sharing with AI",26f,true),LinearLayout.LayoutParams(0,-2,1f))
            addView(Ui.companionScene(c,R.drawable.figma_ef7e6,76,70,56,62,4f),
                LinearLayout.LayoutParams(dp(76),dp(76)))
        })
        return sheet.content(option(true,"Ask me first","Ask before sharing each step.",R.drawable.privacy_tap))
            .content(option(false,"Auto-send","Send after 4 seconds. Pause for sensitive details.",R.drawable.privacy_timer))
            .content(LinearLayout(c).apply {
                gravity=Gravity.CENTER_VERTICAL
                setPadding(dp(4),dp(14),dp(4),0)
                addView(Ui.artwork(c,R.drawable.ic_privacy,26))
                addView(Ui.mutedText(c,"Tap “Your privacy” to pause and review.",16f),
                    LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(10) })
            })
            .footer("Cancel" to {})
    }
}

/** Wait only on the network worker. All decisions and dismissals run on the main thread. */
internal class SharingApproval(private val c:Context,private val current:(Int)->Boolean,private val stop:()->Unit) {
    private val main=Handler(Looper.getMainLooper())
    private var pending:Dialog?=null
    val showing get()=pending!=null
    fun cancel() { pending?.dismiss(); pending=null }

    @Volatile private var approvedVersion:Int?=null

    fun approve(version:Int,data:JSONObject,step:JSONObject?=null):Boolean {
        check(Looper.myLooper()!=Looper.getMainLooper())
        if(!current(version)) return false
        // All internal model calls share the same immutable screen capture and request version.
        if(approvedVersion==version) return true
        val ready=CountDownLatch(1)
        var allowed=false
        val snapshot=JSONObject((step ?: data).toString()).apply { remove("session") }
        val sections=SharingUi.sections(snapshot)+if(step!=null) SharingUi.modelSections(data) else emptyList()
        val raw=if(step==null) snapshot.toString(2) else JSONObject()
            .put("step",snapshot).put("context",data).toString(2)
        // Calendar dates in the request metadata are not phone numbers.
        val sensitive=ScreenPolicy.sensitive(listOf(raw)) || privateDetails.containsMatchIn(raw.replace(isoDate,""))
        main.post {
            if(!current(version) || showing) { ready.countDown(); return@post }
            val accessibility=c.getSystemService(android.view.accessibility.AccessibilityManager::class.java)
            val automatic=!SharingMode.manual(c) && !sensitive && !accessibility.isTouchExplorationEnabled
            val title="Ask AI for help?"
            val sheet=Ui.sheet(c,null,overlay=true)
            val dialog=sheet.dialog
            pending=dialog
            var settled=false
            fun finish(send:Boolean) {
                if(settled) return
                settled=true
                if(pending===dialog) pending=null
                allowed=send && current(version)
                if(allowed) approvedVersion=version
                dialog.dismiss()
                ready.countDown()
                if(!send && current(version)) stop()
            }
            try {
                fun dp(n:Int)=Ui.dp(c,n)
                sheet.content(LinearLayout(c).apply {
                    gravity=Gravity.CENTER_VERTICAL
                    setPadding(0,dp(22),0,dp(10))
                    addView(Ui.text(c,title,25f,true),LinearLayout.LayoutParams(0,-2,1f))
                    addView(Ui.companionScene(c,R.drawable.figma_ef7e6,78,72,58,64,4f),
                        LinearLayout.LayoutParams(dp(78),dp(78)))
                })
                val focus=sections.firstOrNull { it.title=="Your request" }
                focus?.lines?.firstOrNull()?.let { summary ->
                    sheet.content(LinearLayout(c).apply {
                        gravity=Gravity.CENTER_VERTICAL
                        background=Ui.bg(Color.rgb(252,239,204),dp(18).toFloat())
                        setPadding(dp(12),dp(10),dp(12),dp(10))
                        addView(Ui.artwork(c,R.drawable.ic_task,38))
                        addView(LinearLayout(c).apply {
                            orientation=LinearLayout.VERTICAL
                            addView(Ui.mutedText(c,focus.title,16f).apply { setPadding(0,0,0,0) })
                            addView(Ui.text(c,summary,20f,true).apply {
                                setPadding(0,dp(3),0,0)
                                maxLines=3
                                ellipsize=android.text.TextUtils.TruncateAt.END
                            })
                        },LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(12) })
                    })
                }
                val note=Ui.text(c,when {
                    automatic -> "Sending in 4s · Tap Your privacy to pause"
                    sensitive -> "Private details? Check before sending."
                    else -> "Waiting for your OK"
                },17f,true)
                val badge=Ui.artwork(c,if(automatic) R.drawable.privacy_timer else R.drawable.ic_privacy,30)
                sheet.content(LinearLayout(c).apply {
                    gravity=Gravity.CENTER_VERTICAL
                    setPadding(dp(6),dp(10),dp(4),0)
                    addView(badge)
                    addView(note,LinearLayout.LayoutParams(0,-2,1f).apply { marginStart=dp(10) })
                })
                fun paused() {
                    note.text=if(sensitive) "Check for private details" else "Paused · Waiting for you"
                    badge.setImageResource(R.drawable.ic_privacy)
                }
                val timer=object:Runnable {
                    var remaining=4
                    override fun run() {
                        if(pending!==dialog || !dialog.isShowing) return
                        if(--remaining>0) {
                            note.text="Sending in ${remaining}s · Tap Your privacy to pause"
                            main.postDelayed(this,1000)
                            return
                        }
                        if(dialog.window?.decorView?.hasWindowFocus()==true &&
                            c.getSystemService(android.os.PowerManager::class.java).isInteractive &&
                            !c.getSystemService(android.app.KeyguardManager::class.java).isDeviceLocked) finish(true)
                        else paused()
                    }
                }
                dialog.setOnDismissListener {
                    main.removeCallbacks(timer)
                    if(!settled) finish(false)
                }
                sheet.content(SharingUi.preview(c,sections,raw) {
                    main.removeCallbacks(timer)
                    paused()
                })
                sheet.action("Send now",Ui.Style.PRIMARY,keepOpen=true) { finish(true) }
                    .action("Stop task",keepOpen=true) { finish(false) }
                    .onCancel { finish(false) }.show()
                if(automatic) main.postDelayed(timer,1000)
            } catch(_:Exception) { finish(false) }
        }
        return try {
            while(!ready.await(250,TimeUnit.MILLISECONDS)) if(!current(version)) return false
            allowed && current(version)
        } catch(_:InterruptedException) { false }
    }

    private val isoDate=Regex("""\b\d{4}-\d{2}-\d{2}\b""")
    private val privateDetails=Regex("""(?i)\[private value]|[\w.+-]+@[\w.-]+\.\w+|\b\d[\d ()+.-]{7,}\d\b|\b(address|phone number|birthday|passport|credit card|verification code|account number|prescription)\b""")
}
