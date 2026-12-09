package com.example.zombieopenworld

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.roundToInt

class MainActivity : Activity() {

    private lateinit var store: SettingsStore
    private lateinit var renderer: GameRenderer
    private lateinit var surface: GameSurfaceView
    private lateinit var hud: TextView
    private lateinit var gyroBtn: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        store = SettingsStore(this)
        renderer = GameRenderer(this, store.load())
        surface = GameSurfaceView(this, renderer)
        renderer.onHud = { text -> runOnUiThread { hud.text = text } }

        val root = FrameLayout(this)
        root.addView(surface)

        hud = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            setBackgroundColor(0x66000000)
        }
        root.addView(
            hud,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.START
            ).apply { setMargins(20, 20, 20, 20) }
        )

        val side = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        side.addView(btn("إطلاق") { surface.queueEvent { renderer.fire() } })
        side.addView(btn("السكوب") { surface.queueEvent { renderer.world.cycleScope() } })
        side.addView(btn("السلاح") {
            surface.queueEvent {
                val w = renderer.world
                w.equipWeapon(if (w.weapon == Weapon.RIFLE) Weapon.SNIPER else Weapon.RIFLE)

            }
        })
        gyroBtn = btn("") { toggleGyro() }
        side.addView(gyroBtn)
        side.addView(btn("الحساسية") { showSettings() })
        root.addView(
            side,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.END or Gravity.BOTTOM
            ).apply { setMargins(20, 20, 20, 20) }
        )

        updateGyroLabel()
        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        surface.onResume()
        renderer.gyro.start()
    }

    override fun onPause() {
        renderer.gyro.stop()
        surface.onPause()
        super.onPause()
    }

    private fun btn(label: String, onClick: () -> Unit): Button =
        Button(this).apply {
            text = label
            setOnClickListener { onClick() }
        }

    private fun toggleGyro() {
        applySettings(renderer.settings.copy(gyroEnabled = !renderer.settings.gyroEnabled))
        updateGyroLabel()
    }

    private fun updateGyroLabel() {
        gyroBtn.text = if (renderer.settings.gyroEnabled) "جيرو: ON" else "جيرو: OFF"
    }

    private fun applySettings(s: SensitivitySettings) {
        store.save(s)
        renderer.settings = s
    }

    private fun showSettings() {
        val s = renderer.settings
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 24)
        }
        val bars = linkedMapOf<String, SeekBar>()

        fun slider(key: String, label: String, value: Float) {
            container.addView(TextView(this).apply { text = label })
            val bar = SeekBar(this).apply {
                max = 200
                progress = (value * 100f).roundToInt().coerceIn(1, 200)
            }
            bars[key] = bar
            container.addView(bar)
        }

        slider("camera", "حساسية الكاميرا (بدون سكوب)", s.camera)
        ScopeLevel.entries
            .filter { it != ScopeLevel.NONE }
            .forEach { slider(it.name, "حساسية ${it.label}", s.scopes[it] ?: 1f) }
        slider("gyro", "معامل الجيروسكوب", s.gyro)

        AlertDialog.Builder(this)
            .setTitle("الحساسية")
            .setView(container)
            .setPositiveButton("حفظ") { _, _ ->
                fun v(key: String): Float =
                    (bars[key]!!.progress / 100f).coerceAtLeast(0.01f)
                applySettings(
                    SensitivitySettings(
                        camera = v("camera"),
                        scopes = ScopeLevel.entries
                            .filter { it != ScopeLevel.NONE }
                            .associateWith { v(it.name) },
                        gyroEnabled = renderer.settings.gyroEnabled,
                        gyro = v("gyro")
                    )
                )
                updateGyroLabel()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }
}
