package cz.notepad

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Process
import android.widget.ScrollView
import android.widget.TextView
import kotlin.system.exitProcess

// Ladicí pomůcka: po pádu ukáže výpis chyby. Až bude vše fungovat, lze smazat i s CrashActivity v manifestu.
class NotepadApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Thread.setDefaultUncaughtExceptionHandler { _, e ->
            runCatching {
                startActivity(Intent(this, CrashActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                    .putExtra("trace", e.stackTraceToString()))
            }
            Process.killProcess(Process.myPid())
            exitProcess(10)
        }
    }
}

class CrashActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tv = TextView(this).apply {
            text = tr("The app crashed:", "Aplikace spadla:") + "\n\n" + intent.getStringExtra("trace")
            textSize = 11f; typeface = Typeface.MONOSPACE; setTextColor(Color.BLACK)
            setTextIsSelectable(true); setPadding(24, 110, 24, 24)
        }
        setContentView(ScrollView(this).apply { setBackgroundColor(Color.WHITE); addView(tv) })
    }
}
