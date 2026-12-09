package com.example.zombieopenworld

import android.content.Context

enum class ScopeLevel(val label: String, val magnification: Float) {
    NONE("بدون سكوب", 1f),
    SCOPE_1("سكوب 1", 1.5f),
    SCOPE_2("سكوب 2", 2f),
    SCOPE_3("سكوب 3", 3f),
    SCOPE_8("سكوب 8", 8f)
}

/** البندقية تقبل سكوب 1 إلى 3، والسنايبر مركّب عليه سكوب 8 مباشرة. */
enum class Weapon(val label: String, val allowedScopes: Set<ScopeLevel>) {
    RIFLE(
        "بندقية",
        linkedSetOf(ScopeLevel.NONE, ScopeLevel.SCOPE_1, ScopeLevel.SCOPE_2, ScopeLevel.SCOPE_3)
    ),
    SNIPER("سنايبر", linkedSetOf(ScopeLevel.SCOPE_8))
}

data class SensitivitySettings(
    /** حساسية الكاميرا بدون سكوب */
    val camera: Float = 1.0f,
    /** حساسية كل سكوب على حدة */
    val scopes: Map<ScopeLevel, Float> = mapOf(
        ScopeLevel.SCOPE_1 to 0.8f,
        ScopeLevel.SCOPE_2 to 0.6f,
        ScopeLevel.SCOPE_3 to 0.45f,
        ScopeLevel.SCOPE_8 to 0.2f
    ),
    val gyroEnabled: Boolean = false,
    /** معامل الجيروسكوب */
    val gyro: Float = 1.0f
) {
    fun forScope(scope: ScopeLevel): Float =
        if (scope == ScopeLevel.NONE) camera else scopes[scope] ?: camera
}

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("sensitivity", Context.MODE_PRIVATE)

    fun load(): SensitivitySettings {
        val d = SensitivitySettings()
        return SensitivitySettings(
            camera = prefs.getFloat("camera", d.camera),
            scopes = ScopeLevel.entries
                .filter { it != ScopeLevel.NONE }
                .associateWith { prefs.getFloat(it.name, d.scopes[it] ?: 1f) },
            gyroEnabled = prefs.getBoolean("gyro_on", d.gyroEnabled),
            gyro = prefs.getFloat("gyro", d.gyro)
        )
    }

    fun save(s: SensitivitySettings) {
        prefs.edit().apply {
            putFloat("camera", s.camera)
            s.scopes.forEach { (k, v) -> putFloat(k.name, v) }
            putBoolean("gyro_on", s.gyroEnabled)
            putFloat("gyro", s.gyro)
        }.apply()
    }
}
