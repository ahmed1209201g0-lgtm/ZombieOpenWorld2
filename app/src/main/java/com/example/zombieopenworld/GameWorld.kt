package com.example.zombieopenworld

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

const val CHUNK_SIZE = 100f
const val EYE_HEIGHT = 1.7f
const val ZOMBIE_HEIGHT = 1.9f
const val ZOMBIE_HALF = 0.4f

class Zombie(var x: Float, var z: Float, var hp: Float) {
    val alive: Boolean get() = hp > 0f
}

class Building(
    val x: Float, val z: Float,
    val sx: Float, val sy: Float, val sz: Float,
    val r: Float, val g: Float, val b: Float
)

/** توليد العالم حسب الإحداثيات، فالنفس الخريطة تتكرر في كل مرة. */
object WorldGen {
    fun buildingsIn(cx: Int, cz: Int): List<Building> {
        val rnd = Random(cx * 73856093 xor cz * 19349663)
        val count = rnd.nextInt(0, 4)
        return List(count) {
            Building(
                x = cx * CHUNK_SIZE + rnd.nextFloat() * 70f + 10f,
                z = cz * CHUNK_SIZE + rnd.nextFloat() * 70f + 10f,
                sx = 12f + rnd.nextFloat() * 18f,
                sy = 8f + rnd.nextFloat() * 30f,
                sz = 12f + rnd.nextFloat() * 18f,
                r = 0.45f + rnd.nextFloat() * 0.2f,
                g = 0.42f + rnd.nextFloat() * 0.15f,
                b = 0.40f + rnd.nextFloat() * 0.15f
            )
        }
    }
}

class GameWorld {
    var px = 0f
    var pz = 0f
    var yaw = 0f
    var pitch = 0f

    var health = 100f
    var maxHealth = 100f
    var kills = 0
    var xp = 0
    var level = 1

    var weapon = Weapon.RIFLE
    var scope = ScopeLevel.NONE

    val zombies = ArrayList<Zombie>()

    private var fireCooldown = 0f
    private var spawnTimer = 0f
    private val rnd = Random(1234)

    /** كل 150 متر من نقطة البداية منطقة أصعب، والعالم بيتفتح تدريجياً. */
    val zone: Int get() = (sqrt(px * px + pz * pz) / 150f).toInt()

    fun update(dt: Float, moveX: Float, moveY: Float) {
        val speed = 6f
        val fx = sin(yaw)
        val fz = -cos(yaw)
        val rx = cos(yaw)
        val rz = sin(yaw)
        px += (rx * moveX + fx * moveY) * speed * dt
        pz += (rz * moveX + fz * moveY) * speed * dt

        fireCooldown = max(0f, fireCooldown - dt)
        spawnTimer -= dt
        if (spawnTimer <= 0f) {
            spawnTimer = 0.4f
            trySpawn()
        }

        val zombieSpeed = 1.6f + zone * 0.15f
        val dmgPerSec = 6f + zone * 2f
        for (z in zombies) {
            if (!z.alive) continue
            val dx = px - z.x
            val dz = pz - z.z
            val d = sqrt(dx * dx + dz * dz)
            if (d > 1.2f) {
                z.x += dx / d * zombieSpeed * dt
                z.z += dz / d * zombieSpeed * dt
            } else {
                health -= dmgPerSec * dt
            }
        }
        zombies.removeAll { z ->
            !z.alive || sqrt((z.x - px) * (z.x - px) + (z.z - pz) * (z.z - pz)) > 130f
        }

        if (health <= 0f) respawnPlayer()
    }

    private fun trySpawn() {
        val target = min(6 + zone * 3, 40)
        if (zombies.count { it.alive } >= target) return
        val a = rnd.nextFloat() * 2f * PI.toFloat()
        val r = 40f + rnd.nextFloat() * 25f
        zombies.add(Zombie(px + cos(a) * r, pz + sin(a) * r, 60f + zone * 15f))
    }

    private fun respawnPlayer() {
        health = maxHealth
        px = 0f
        pz = 0f
        zombies.clear()
    }

    /** إطلاق نار من نقطة وإتجاه معينين. يرجع true لو فيه إصابة. */
    fun tryFire(origin: FloatArray, dir: FloatArray): Boolean {
        if (fireCooldown > 0f) return false
        val sniper = weapon == Weapon.SNIPER
        fireCooldown = if (sniper) 1.1f else 0.12f
        val range = if (sniper) 300f else 90f
        val damage = if (sniper) 150f else 28f

        var best: Zombie? = null
        var bestT = range
        val lo = FloatArray(3)
        val hi = FloatArray(3)
        for (z in zombies) {
            if (!z.alive) continue
            lo[0] = z.x - ZOMBIE_HALF; lo[1] = 0f; lo[2] = z.z - ZOMBIE_HALF
            hi[0] = z.x + ZOMBIE_HALF; hi[1] = ZOMBIE_HEIGHT; hi[2] = z.z + ZOMBIE_HALF
            val t = rayBox(origin, dir, lo, hi) ?: continue
            if (t < bestT) {
                best = z
                bestT = t
            }
        }

        val target = best ?: return false
        target.hp -= damage
        if (!target.alive) {
            kills++
            xp += 10
            if (xp >= level * 50) {
                xp -= level * 50
                level++
                maxHealth += 10f
                health = maxHealth
            }
        }
        return true
    }

    fun setWeapon(w: Weapon) {
        weapon = w
        scope = if (w == Weapon.SNIPER) ScopeLevel.SCOPE_8 else ScopeLevel.NONE
    }

    /** يبدل بين السكوبات المسموحة للسلاح الحالي فقط. */
    fun cycleScope() {
        val opts = weapon.allowedScopes.toList()
        scope = opts[(opts.indexOf(scope) + 1) % opts.size]
    }
}

/** تقاطع شعاع مع صندوق محاذي للمحاور. يرجع المسافة أو null. */
fun rayBox(o: FloatArray, d: FloatArray, lo: FloatArray, hi: FloatArray): Float? {
    var tNear = 0f
    var tFar = Float.MAX_VALUE
    for (i in 0..2) {
        if (abs(d[i]) < 1e-6f) {
            if (o[i] < lo[i] || o[i] > hi[i]) return null
        } else {
            var t1 = (lo[i] - o[i]) / d[i]
            var t2 = (hi[i] - o[i]) / d[i]
            if (t1 > t2) {
                val t = t1
                t1 = t2
                t2 = t
            }
            tNear = max(tNear, t1)
            tFar = min(tFar, t2)
            if (tNear > tFar) return null
        }
    }
    return tNear
}
