package com.example.zombieopenworld

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent

/**
 * النص الأيسر من الشاشة: عصا التحرك (joystick افتراضي).
 * النص الأيمن: تدوير الكاميرا بالسحب.
 */
class GameSurfaceView(context: Context, private val renderer: GameRenderer) : GLSurfaceView(context) {

    private var movePtr = -1
    private var originX = 0f
    private var originY = 0f

    private var lookPtr = -1
    private var lastX = 0f
    private var lastY = 0f

    private val joyRadius = resources.displayMetrics.density * 80f

    init {
        setEGLContextClientVersion(2)
        setRenderer(renderer)
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val i = e.actionIndex
                val id = e.getPointerId(i)
                val x = e.getX(i)
                val y = e.getY(i)
                if (x < width / 2f && movePtr == -1) {
                    movePtr = id
                    originX = x
                    originY = y
                } else if (lookPtr == -1) {
                    lookPtr = id
                    lastX = x
                    lastY = y
                }
            }
            MotionEvent.ACTION_MOVE -> {
                for (i in 0 until e.pointerCount) {
                    val id = e.getPointerId(i)
                    val x = e.getX(i)
                    val y = e.getY(i)
                    if (id == movePtr) {
                        renderer.moveX = ((x - originX) / joyRadius).coerceIn(-1f, 1f)
                        renderer.moveY = ((originY - y) / joyRadius).coerceIn(-1f, 1f)
                    } else if (id == lookPtr) {
                        val dx = x - lastX
                        val dy = y - lastY
                        lastX = x
                        lastY = y
                        queueEvent {
                            val w = renderer.world
                            val k = LOOK_RAD_PER_PX * renderer.settings.forScope(w.scope)
                            w.yaw += dx * k
                            w.pitch = (w.pitch - dy * k).coerceIn(-1.4f, 1.4f)
                        }
                    }
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                val id = e.getPointerId(e.actionIndex)
                if (id == movePtr) {
                    movePtr = -1
                    renderer.moveX = 0f
                    renderer.moveY = 0f
                }
                if (id == lookPtr) lookPtr = -1
            }
            MotionEvent.ACTION_CANCEL -> {
                movePtr = -1
                lookPtr = -1
                renderer.moveX = 0f
                renderer.moveY = 0f
            }
        }
        return true
    }

    companion object {
        /** زاوية الدوران لكل بكسل سحب قبل ضرب الحساسية. */
        const val LOOK_RAD_PER_PX = 0.0035f
    }
}
