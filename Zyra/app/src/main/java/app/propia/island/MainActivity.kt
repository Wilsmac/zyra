package app.propia.island

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private lateinit var status: TextView

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(32), dp(20), dp(32))
        }

        col.addView(TextView(this).apply {
            text = "Zyra"
            textSize = 26f
            typeface = Typeface.DEFAULT_BOLD
        })
        col.addView(TextView(this).apply {
            text = "Zyra, tu isla para HyperOS: muestra mensajes, música, temporizadores, llamadas y descargas."
            setPadding(0, dp(6), 0, dp(14))
        })

        status = TextView(this).apply { textSize = 15f; setPadding(0, 0, 0, dp(10)) }
        col.addView(status)

        add(col, btn("1. Permitir mostrar sobre otras apps") {
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
        })
        add(col, btn("2. Permitir acceso a notificaciones") {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        })
        add(col, btn("3. Batería: sin restricciones") {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        })
        add(col, btn("Info de la app (autoinicio y ajustes restringidos)") {
            startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))
            )
        })

        col.addView(TextView(this).apply {
            text = "Si el paso 2 aparece en gris: en Info de la app, menú ⋮ → \"Permitir ajustes restringidos\"."
            textSize = 12f
            setPadding(0, dp(8), 0, dp(16))
        })

        col.addView(sw("Isla activada", Prefs.ENABLED, true))
        col.addView(sw("Quitar la notificación original al mostrarla en la isla", Prefs.HIDE_ORIGINALS, true))
        col.addView(sw("Dejar los mensajes también en la barra de notificaciones", Prefs.KEEP_MESSAGES, false))
        col.addView(sw("Ocultar la isla en horizontal (juegos y video)", Prefs.HIDE_LANDSCAPE, false))

        add(col, btn("Apps que NO usarán la isla") { pickExcluded() })
        add(col, btn("Probar la isla") {
            val c = IslandListenerService.instance?.controller
            if (c == null) {
                Toast.makeText(this, "Primero activa el acceso a notificaciones (paso 2)", Toast.LENGTH_LONG).show()
            } else if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Primero activa el permiso del paso 1", Toast.LENGTH_LONG).show()
            } else {
                c.demo()
            }
        })

        col.addView(TextView(this).apply {
            text = "Para evitar que se duplique con la isla de Xiaomi: Ajustes → Notificaciones → Super Isla, y desactiva las apps que ya muestre la isla nativa."
            textSize = 12f
            setPadding(0, dp(16), 0, 0)
        })

        setContentView(ScrollView(this).apply { addView(col) })
    }

    override fun onResume() {
        super.onResume()
        val overlay = Settings.canDrawOverlays(this)
        val listener = Settings.Secure.getString(contentResolver, "enabled_notification_listeners")
            ?.contains(packageName) == true
        val battery = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        fun mark(b: Boolean) = if (b) "✓" else "✗"
        status.text = "${mark(overlay)} Mostrar sobre otras apps\n" +
            "${mark(listener)} Acceso a notificaciones\n" +
            "${mark(battery)} Batería sin restricciones"
    }

    private fun add(col: LinearLayout, b: Button) {
        col.addView(b, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            topMargin = dp(8)
        })
    }

    private fun btn(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setOnClickListener { onClick() }
    }

    private fun sw(label: String, key: String, def: Boolean) = Switch(this).apply {
        text = label
        isChecked = Prefs.bool(this@MainActivity, key, def)
        setPadding(0, dp(10), 0, dp(10))
        setOnCheckedChangeListener { _, v ->
            Prefs.setBool(this@MainActivity, key, v)
            IslandListenerService.instance?.controller?.onConfig()
        }
    }

    private fun pickExcluded() {
        val pm = packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val apps = pm.queryIntentActivities(intent, 0)
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }
            .distinctBy { it.first }
            .sortedBy { it.second.lowercase() }
        val excluded = Prefs.excluded(this).toMutableSet()
        val checked = BooleanArray(apps.size) { apps[it].first in excluded }
        AlertDialog.Builder(this)
            .setTitle("Apps que NO usarán la isla")
            .setMultiChoiceItems(apps.map { it.second }.toTypedArray(), checked) { _, i, on ->
                if (on) excluded.add(apps[i].first) else excluded.remove(apps[i].first)
            }
            .setPositiveButton("Guardar") { _, _ -> Prefs.setExcluded(this, excluded) }
            .setNegativeButton("Cancelar", null)
            .show()
    }
}
