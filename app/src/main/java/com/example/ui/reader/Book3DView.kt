package com.example.ui.reader

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.VelocityTracker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.example.audio.BookSoundEngine
import com.example.data.model.BookWithPages
import com.example.render.BookGLRenderer
import com.example.render.CameraAngleState
import kotlin.math.abs

class Book3DController(context: Context) {
    internal var renderer: BookGLRenderer? = null
    internal var surfaceView: GLSurfaceView? = null
    internal val soundEngine = BookSoundEngine(context.applicationContext)

    @Volatile
    var isOrbitMode: Boolean = false

    fun setMuted(muted: Boolean) {
        soundEngine.isMuted = muted
    }

    fun turnNext() {
        surfaceView?.queueEvent { renderer?.triggerTapTurn(forward = true) }
    }

    fun turnPrevious() {
        surfaceView?.queueEvent { renderer?.triggerTapTurn(forward = false) }
    }

    fun closeBook() {
        surfaceView?.queueEvent { renderer?.startClosingBook() }
    }

    fun setCameraPreset(yawDeg: Float, pitchDeg: Float, zoom: Float = 1.0f) {
        surfaceView?.queueEvent { renderer?.setCameraPreset(yawDeg, pitchDeg, zoom) }
    }

    fun adjustZoom(factor: Float) {
        surfaceView?.queueEvent { renderer?.zoomBy(factor) }
    }
}

@SuppressLint("ClickableViewAccessibility")
@Composable
fun Book3DSurfaceView(
    bookWithPages: BookWithPages,
    initialSpread: Int,
    controller: Book3DController,
    onSpreadChanged: (Int) -> Unit,
    onCameraAngleChanged: (CameraAngleState) -> Unit,
    onBookClosed: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val renderer = remember(bookWithPages.book.id) {
        BookGLRenderer(
            context = context,
            soundEngine = controller.soundEngine,
            onSpreadCommitted = onSpreadChanged,
            onBookClosedCompleted = onBookClosed,
            onCameraAngleChanged = onCameraAngleChanged
        )
    }

    LaunchedEffect(bookWithPages) {
        renderer.setBookData(bookWithPages, initialSpread)
    }

    DisposableEffect(renderer) {
        controller.renderer = renderer
        onDispose {
            controller.renderer = null
            controller.surfaceView = null
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            var downX = 0f
            var downY = 0f
            var lastX = 0f
            var lastY = 0f
            var draggingPage = false
            var orbiting = false
            var multiTouchUsed = false
            var dragFromRight = true
            var tracker: VelocityTracker? = null

            val scaleDetector = ScaleGestureDetector(
                ctx,
                object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                    override fun onScale(detector: ScaleGestureDetector): Boolean {
                        val factor = detector.scaleFactor
                        controller.surfaceView?.queueEvent { renderer.zoomBy(factor) }
                        return true
                    }
                }
            )

            GLSurfaceView(ctx).apply {
                setEGLContextClientVersion(3)
                setEGLConfigChooser(8, 8, 8, 8, 16, 0)
                setRenderer(renderer)
                renderMode = GLSurfaceView.RENDERMODE_CONTINUOUSLY
                controller.surfaceView = this

                setOnTouchListener { v, event ->
                    scaleDetector.onTouchEvent(event)

                    val w = v.width.coerceAtLeast(1).toFloat()
                    val h = v.height.coerceAtLeast(1).toFloat()
                    val normY = ((0.5f - (event.y / h)) * 2.0f).coerceIn(-1f, 1f)

                    when (event.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            downX = event.x
                            downY = event.y
                            lastX = event.x
                            lastY = event.y
                            draggingPage = false
                            orbiting = controller.isOrbitMode
                            multiTouchUsed = false
                            dragFromRight = event.x >= w * 0.5f
                            tracker?.recycle()
                            tracker = VelocityTracker.obtain().apply { addMovement(event) }
                            true
                        }
                        MotionEvent.ACTION_POINTER_DOWN -> {
                            // Two-finger gesture switches cleanly into 3D orbit & zoom
                            multiTouchUsed = true
                            if (draggingPage) {
                                queueEvent { renderer.endDrag(0f) }
                                draggingPage = false
                            }
                            orbiting = true
                            lastX = event.x
                            lastY = event.y
                            true
                        }
                        MotionEvent.ACTION_MOVE -> {
                            tracker?.addMovement(event)
                            val dxStep = event.x - lastX
                            val dyStep = event.y - lastY
                            lastX = event.x
                            lastY = event.y

                            if (event.pointerCount >= 2 || orbiting || controller.isOrbitMode) {
                                if (!scaleDetector.isInProgress) {
                                    val deltaYaw = (dxStep / w) * 140f
                                    val deltaPitch = (dyStep / h) * 110f
                                    queueEvent { renderer.orbitBy(deltaYaw, deltaPitch) }
                                }
                            } else if (!multiTouchUsed) {
                                val dx = event.x - downX
                                val dy = event.y - downY
                                if (!draggingPage && (abs(dx) > 14f || abs(dy) > 14f)) {
                                    draggingPage = true
                                    queueEvent { renderer.beginDrag(dragFromRight, normY) }
                                }
                                if (draggingPage) {
                                    val rawRatio = (1.0f - (event.x / w)).coerceIn(0f, 1f)
                                    queueEvent { renderer.updateDrag(rawRatio, normY) }
                                }
                            }
                            true
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            tracker?.addMovement(event)
                            tracker?.computeCurrentVelocity(1000)
                            val vxNorm = (tracker?.xVelocity ?: 0f) / w
                            tracker?.recycle()
                            tracker = null

                            if (draggingPage) {
                                queueEvent { renderer.endDrag(vxNorm) }
                            } else if (!orbiting && !multiTouchUsed && !controller.isOrbitMode &&
                                event.actionMasked == MotionEvent.ACTION_UP
                            ) {
                                val tapRight = event.x >= w * 0.5f
                                queueEvent { renderer.triggerTapTurn(forward = tapRight) }
                            }
                            draggingPage = false
                            orbiting = false
                            multiTouchUsed = false
                            true
                        }
                        else -> false
                    }
                }
            }
        }
    )
}
