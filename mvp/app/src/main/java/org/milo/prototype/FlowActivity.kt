package org.milo.prototype

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager

/** Ordinary app page for full-screen forms, including forms opened by screen help. */
class FlowActivity:Activity() {
    companion object {
        private val pages=mutableMapOf<String,PageHandle>()
        private var attachedPages=0
        internal val hasOpenPages get()=pages.isNotEmpty() || attachedPages>0
        internal fun open(context:Context,page:PageHandle,key:String) {
            pages[key]=page
            AmelivoService.instance?.refreshOverlay()
            val intent=Intent(context,FlowActivity::class.java).putExtra("page",key)
            val parent=pages.values.lastOrNull { it.hostActivity!=null }?.hostActivity
            if(parent!=null) parent.startActivity(intent)
            else context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        internal fun remove(key:String) { pages.remove(key) }
    }
    private var page:PageHandle?=null
    override fun onCreate(state:Bundle?) {
        super.onCreate(state)
        val handle=pages[intent.getStringExtra("page")] ?: run { finish(); return }
        page=handle
        attachedPages++
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable(Ui.cream))
        window.decorView.systemUiVisibility=View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
        handle.attach(this)
    }
    @Deprecated("Delegates system Back to the existing form cancellation action")
    override fun onBackPressed() { page?.cancel() ?: finish() }
    override fun onDestroy() {
        if(page!=null) attachedPages--
        page?.detach(this,isChangingConfigurations)
        page=null
        super.onDestroy()
        AmelivoService.instance?.refreshOverlay()
        if(!isChangingConfigurations && !hasOpenPages) closed?.invoke()
    }
    internal var closed:(()->Unit)?=null
}

/** Compatibility handle: existing form callbacks stay intact; no Dialog window is shown. */
internal class PageHandle(context:Context,private val onCancel:()->Unit):Dialog(context,R.style.AppTheme) {
    private val key=java.util.UUID.randomUUID().toString()
    private var host:FlowActivity?=null
    internal val hostActivity get()=host?.takeUnless { it.isFinishing || it.isDestroyed }
    private var pageView:View?=null
    private var opened=false
    override fun show() {
        if(opened) return
        AmelivoService.instance?.preservePageScreen()
        opened=true
        FlowActivity.open(context,this,key)
    }
    override fun isShowing()=opened
    fun afterClose(run:()->Unit) {
        val activity=host ?: return
        activity.closed=run
        dismiss()
    }
    fun attach(activity:FlowActivity) {
        if(!opened) { activity.finish(); return }
        host=activity
        val root=pageView ?: findViewById<ViewGroup>(android.R.id.content).getChildAt(0).also { pageView=it }
        (root.parent as? ViewGroup)?.removeView(root)
        root.visibility=View.VISIBLE
        activity.setContentView(root,ViewGroup.LayoutParams(-1,-1))
        root.requestApplyInsets()
    }
    fun detach(activity:FlowActivity,recreating:Boolean) {
        if(host!==activity) return
        host=null
        if(!recreating && opened) cancel()
    }
    override fun cancel() {
        if(!opened) return
        onCancel()
        dismiss()
    }
    override fun dismiss() {
        opened=false
        FlowActivity.remove(key)
        val activity=host; host=null
        activity?.finish()
    }
}
