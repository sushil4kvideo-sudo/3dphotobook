package com.example.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import com.example.audio.BookSoundEngine
import com.example.data.model.BookWithPages
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

data class CameraAngleState(
    val yawDeg: Float = -14f,
    val pitchDeg: Float = 44f,
    val zoom: Float = 1.0f
)

class BookGLRenderer(
    private val context: Context,
    private val soundEngine: BookSoundEngine,
    private val onSpreadCommitted: (Int) -> Unit,
    private val onBookClosedCompleted: () -> Unit,
    private val onCameraAngleChanged: (CameraAngleState) -> Unit
) : GLSurfaceView.Renderer {

    private val pageBitmapRenderer = PageBitmapRenderer(context)

    private var programId = 0
    private var uMVPLoc = 0
    private var uModelLoc = 0
    private var uRenderModeLoc = 0
    private var uSideSignLoc = 0
    private var uPageWidthLoc = 0
    private var uPageHeightLoc = 0
    private var uBaseZLoc = 0
    private var uArchScaleLoc = 0
    private var uTurnProgressLoc = 0
    private var uGrabYLoc = 0
    private var uOpenProgressLoc = 0
    private var uFrontTexLoc = 0
    private var uBackTexLoc = 0
    private var uMaterialKindLoc = 0
    private var uFoldXLoc = 0
    private var uGlossStrengthLoc = 0
    private var uLightPosLoc = 0
    private var uCameraPosLoc = 0
    private var uTintColorLoc = 0

    private var pageVao = 0
    private var pageIndexCount = 0
    private var boxVao = 0
    private var boxIndexCount = 0

    private val projMatrix = FloatArray(16)
    private val viewMatrix = FloatArray(16)
    private val modelMatrix = FloatArray(16)
    private val mvpMatrix = FloatArray(16)
    private val vpMatrix = FloatArray(16)

    private val textureCache = mutableMapOf<String, Int>()
    private var paperBlankTexId = 0
    private var stackEdgeTexId = 0
    private var coverFrontTexId = 0
    private var coverBackTexId = 0

    @Volatile
    private var bookData: BookWithPages? = null
    @Volatile
    private var pendingRebuildTextures = false

    private val stateLock = Any()
    private var currentSpread = 0
    private var openProgress = 0.0f
    private var targetOpenProgress = 1.0f
    private var notifyClosePending = false

    // Interactive 3D Orbit Camera (degrees + zoom)
    private var targetYawDeg = -14f
    private var targetPitchDeg = 44f
    private var targetZoom = 1.0f
    private var currentYawDeg = -14f
    private var currentPitchDeg = 44f
    private var currentZoom = 1.0f

    // Page turn physics state
    private var turnDirection = 0
    private var turnProgress = 0.0f
    private var grabY = -0.55f
    private var isUserDragging = false
    private var animatingTurn = false
    private var turnTargetProgress = 0.0f
    private var turnVelocity = 0.0f

    private var lastFrameNanos = 0L

    private val pageWidth = 1.0f
    private val pageHeight = 1.25f

    fun setBookData(data: BookWithPages, initialSpread: Int) {
        synchronized(stateLock) {
            val bookChanged = bookData?.book?.id != data.book.id
            bookData = data
            val maxSpread = (data.totalSpreads - 1).coerceAtLeast(0)
            if (bookChanged) {
                currentSpread = initialSpread.coerceIn(0, maxSpread)
                openProgress = 0.02f
                targetOpenProgress = 1.0f
                turnDirection = 0
                turnProgress = 0f
                animatingTurn = false
                notifyClosePending = false
                targetYawDeg = -14f
                targetPitchDeg = 44f
                targetZoom = 1.0f
            } else {
                currentSpread = currentSpread.coerceIn(0, maxSpread)
            }
            pendingRebuildTextures = true
        }
    }

    fun orbitBy(deltaYawDeg: Float, deltaPitchDeg: Float) {
        val snapshot: CameraAngleState
        synchronized(stateLock) {
            targetYawDeg = (targetYawDeg + deltaYawDeg).coerceIn(-68f, 68f)
            targetPitchDeg = (targetPitchDeg + deltaPitchDeg).coerceIn(10f, 78f)
            snapshot = CameraAngleState(targetYawDeg, targetPitchDeg, targetZoom)
        }
        onCameraAngleChanged(snapshot)
    }

    fun zoomBy(scaleFactor: Float) {
        val snapshot: CameraAngleState
        synchronized(stateLock) {
            targetZoom = (targetZoom * scaleFactor).coerceIn(0.68f, 1.65f)
            snapshot = CameraAngleState(targetYawDeg, targetPitchDeg, targetZoom)
        }
        onCameraAngleChanged(snapshot)
    }

    fun setCameraPreset(yawDeg: Float, pitchDeg: Float, zoom: Float) {
        val snapshot: CameraAngleState
        synchronized(stateLock) {
            targetYawDeg = yawDeg.coerceIn(-68f, 68f)
            targetPitchDeg = pitchDeg.coerceIn(10f, 78f)
            targetZoom = zoom.coerceIn(0.68f, 1.65f)
            snapshot = CameraAngleState(targetYawDeg, targetPitchDeg, targetZoom)
        }
        onCameraAngleChanged(snapshot)
    }

    fun startClosingBook() {
        synchronized(stateLock) {
            animatingTurn = false
            turnDirection = 0
            targetOpenProgress = 0.0f
            notifyClosePending = true
        }
        soundEngine.playCoverClose()
    }

    fun beginDrag(isForwardFromRight: Boolean, normalizedY: Float) {
        var started = false
        synchronized(stateLock) {
            val data = bookData ?: return
            if (openProgress < 0.80f) return
            val maxSpread = (data.totalSpreads - 1).coerceAtLeast(0)
            if (isForwardFromRight && currentSpread >= maxSpread) return
            if (!isForwardFromRight && currentSpread <= 0) return

            isUserDragging = true
            animatingTurn = false
            turnDirection = if (isForwardFromRight) 1 else -1
            turnProgress = if (isForwardFromRight) 0.04f else 0.96f
            grabY = normalizedY.coerceIn(-1f, 1f)
            started = true
        }
        if (started) {
            soundEngine.playPageLift()
        }
    }

    fun updateDrag(progressDeltaRightToLeft: Float, normalizedY: Float) {
        synchronized(stateLock) {
            if (!isUserDragging || turnDirection == 0) return
            val target = if (turnDirection == 1) {
                progressDeltaRightToLeft.coerceIn(0.01f, 0.99f)
            } else {
                (1.0f - progressDeltaRightToLeft).coerceIn(0.01f, 0.99f)
            }
            turnProgress = target
            grabY = normalizedY.coerceIn(-1f, 1f)
        }
    }

    fun endDrag(velocityXNormalized: Float) {
        var playFlip = false
        synchronized(stateLock) {
            if (!isUserDragging || turnDirection == 0) return
            isUserDragging = false
            animatingTurn = true

            if (turnDirection == 1) {
                val shouldCommit = turnProgress > 0.30f || velocityXNormalized < -0.45f
                turnTargetProgress = if (shouldCommit) 1.0f else 0.0f
                turnVelocity = if (shouldCommit) 2.5f else -2.7f
                playFlip = shouldCommit
            } else {
                val shouldCommit = turnProgress < 0.70f || velocityXNormalized > 0.45f
                turnTargetProgress = if (shouldCommit) 0.0f else 1.0f
                turnVelocity = if (shouldCommit) -2.5f else 2.7f
                playFlip = shouldCommit
            }
        }
        if (playFlip) {
            soundEngine.playPageFlip()
        }
    }

    fun triggerTapTurn(forward: Boolean) {
        var started = false
        synchronized(stateLock) {
            val data = bookData ?: return
            if (openProgress < 0.80f || animatingTurn || isUserDragging) return
            val maxSpread = (data.totalSpreads - 1).coerceAtLeast(0)
            if (forward && currentSpread >= maxSpread) return
            if (!forward && currentSpread <= 0) return

            turnDirection = if (forward) 1 else -1
            turnProgress = if (forward) 0.02f else 0.98f
            turnTargetProgress = if (forward) 1.0f else 0.0f
            turnVelocity = if (forward) 2.2f else -2.2f
            grabY = -0.48f
            animatingTurn = true
            started = true
        }
        if (started) {
            soundEngine.playPageFlip()
        }
    }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES30.glClearColor(0.92f, 0.86f, 0.78f, 1.0f)
        GLES30.glEnable(GLES30.GL_DEPTH_TEST)
        GLES30.glEnable(GLES30.GL_BLEND)
        GLES30.glBlendFunc(GLES30.GL_SRC_ALPHA, GLES30.GL_ONE_MINUS_SRC_ALPHA)

        programId = compileProgram(BookShaders.VERTEX_SHADER, BookShaders.FRAGMENT_SHADER)
        uMVPLoc = GLES30.glGetUniformLocation(programId, "uMVP")
        uModelLoc = GLES30.glGetUniformLocation(programId, "uModel")
        uRenderModeLoc = GLES30.glGetUniformLocation(programId, "uRenderMode")
        uSideSignLoc = GLES30.glGetUniformLocation(programId, "uSideSign")
        uPageWidthLoc = GLES30.glGetUniformLocation(programId, "uPageWidth")
        uPageHeightLoc = GLES30.glGetUniformLocation(programId, "uPageHeight")
        uBaseZLoc = GLES30.glGetUniformLocation(programId, "uBaseZ")
        uArchScaleLoc = GLES30.glGetUniformLocation(programId, "uArchScale")
        uTurnProgressLoc = GLES30.glGetUniformLocation(programId, "uTurnProgress")
        uGrabYLoc = GLES30.glGetUniformLocation(programId, "uGrabY")
        uOpenProgressLoc = GLES30.glGetUniformLocation(programId, "uOpenProgress")
        uFrontTexLoc = GLES30.glGetUniformLocation(programId, "uFrontTex")
        uBackTexLoc = GLES30.glGetUniformLocation(programId, "uBackTex")
        uMaterialKindLoc = GLES30.glGetUniformLocation(programId, "uMaterialKind")
        uFoldXLoc = GLES30.glGetUniformLocation(programId, "uFoldX")
        uGlossStrengthLoc = GLES30.glGetUniformLocation(programId, "uGlossStrength")
        uLightPosLoc = GLES30.glGetUniformLocation(programId, "uLightPos")
        uCameraPosLoc = GLES30.glGetUniformLocation(programId, "uCameraPos")
        uTintColorLoc = GLES30.glGetUniformLocation(programId, "uTintColor")

        buildPageMesh(cols = 48, rows = 56)
        buildBoxMesh()
        createDefaultTextures()
        textureCache.clear()
        pendingRebuildTextures = true
        lastFrameNanos = System.nanoTime()
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        GLES30.glViewport(0, 0, width, height)
        val aspect = width.toFloat() / height.coerceAtLeast(1).toFloat()
        Matrix.perspectiveM(projMatrix, 0, 38f, aspect, 0.4f, 25f)
    }

    override fun onDrawFrame(gl: GL10?) {
        val now = System.nanoTime()
        val dt = ((now - lastFrameNanos) / 1_000_000_000.0f).coerceIn(0.001f, 0.05f)
        lastFrameNanos = now

        val snapshotData: BookWithPages?
        val spread: Int
        val openP: Float
        val turnDir: Int
        val turnP: Float
        val gY: Float
        val yaw: Float
        val pitch: Float
        val zoomVal: Float
        var committedSpreadToNotify: Int? = null
        var notifyClosed = false

        synchronized(stateLock) {
            val openDiff = targetOpenProgress - openProgress
            if (abs(openDiff) > 0.002f) {
                openProgress += openDiff * minOf(1f, dt * 5.6f)
            } else {
                openProgress = targetOpenProgress
                if (notifyClosePending && openProgress <= 0.01f) {
                    notifyClosePending = false
                    notifyClosed = true
                }
            }

            // Smooth spring-damped camera orbit interpolation
            val camLerp = minOf(1f, dt * 11f)
            currentYawDeg += (targetYawDeg - currentYawDeg) * camLerp
            currentPitchDeg += (targetPitchDeg - currentPitchDeg) * camLerp
            currentZoom += (targetZoom - currentZoom) * camLerp

            if (animatingTurn && turnDirection != 0) {
                val dist = turnTargetProgress - turnProgress
                val step = turnVelocity * dt
                if (abs(dist) <= abs(step) + 0.01f) {
                    turnProgress = turnTargetProgress
                    animatingTurn = false
                    if (turnDirection == 1 && turnTargetProgress >= 0.99f) {
                        currentSpread += 1
                        committedSpreadToNotify = currentSpread
                    } else if (turnDirection == -1 && turnTargetProgress <= 0.01f) {
                        currentSpread = (currentSpread - 1).coerceAtLeast(0)
                        committedSpreadToNotify = currentSpread
                    }
                    turnDirection = 0
                } else {
                    val accel = dist * 9.5f
                    turnVelocity = turnVelocity * 0.88f + accel * dt
                    if (abs(turnVelocity) < 0.75f) {
                        turnVelocity = if (dist > 0) 0.9f else -0.9f
                    }
                    turnProgress = (turnProgress + turnVelocity * dt).coerceIn(0f, 1f)
                }
            }

            snapshotData = bookData
            spread = currentSpread
            openP = openProgress
            turnDir = turnDirection
            turnP = turnProgress
            gY = grabY
            yaw = currentYawDeg
            pitch = currentPitchDeg
            zoomVal = currentZoom
        }

        if (committedSpreadToNotify != null) {
            onSpreadCommitted(committedSpreadToNotify!!)
        }
        if (notifyClosed) {
            onBookClosedCompleted()
        }

        if (pendingRebuildTextures && snapshotData != null) {
            pendingRebuildTextures = false
            rebuildCoverTextures(snapshotData)
        }

        GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
        if (snapshotData == null) return

        // Spherical 3D Orbit Camera around book center
        val camEase = smoothStep(0f, 1f, openP)
        val effYawRad = Math.toRadians((mix(-10f, yaw, camEase)).toDouble()).toFloat()
        val effPitchRad = Math.toRadians((mix(18f, pitch, camEase)).toDouble()).toFloat()
        val baseRadius = mix(3.4f, 3.85f / zoomVal, camEase)

        val lookX = mix(0.42f, 0.0f, camEase)
        val lookY = 0.02f
        val lookZ = 0.06f

        val camZ = lookZ + baseRadius * cos(effPitchRad) * cos(effYawRad)
        val camX = lookX + baseRadius * cos(effPitchRad) * sin(effYawRad)
        val camY = lookY - baseRadius * sin(effPitchRad)

        Matrix.setLookAtM(viewMatrix, 0, camX, camY, camZ, lookX, lookY, lookZ, 0f, 1f, 0f)
        Matrix.multiplyMM(vpMatrix, 0, projMatrix, 0, viewMatrix, 0)

        GLES30.glUseProgram(programId)
        GLES30.glUniform3f(uLightPosLoc, -1.8f, 2.2f, 3.6f)
        GLES30.glUniform3f(uCameraPosLoc, camX, camY, camZ)
        GLES30.glUniform1f(uPageWidthLoc, pageWidth)
        GLES30.glUniform1f(uPageHeightLoc, pageHeight)
        GLES30.glUniform1f(uOpenProgressLoc, openP)

        val totalPages = snapshotData.pages.size.coerceAtLeast(2)
        val stackThickness = (0.055f + (totalPages * 0.005f)).coerceAtMost(0.13f)
        val foldX = cos(turnP * PI.toFloat()) * pageWidth

        // 1. Warm Oak Tabletop Desk Surface
        drawTableDeskSurface()

        // 2. Soft Dynamic Cast Shadow beneath open book
        drawShadowPlane(openP)

        // 3. Hardcover Boards & Stacked Paper Slabs
        val coverTint = hexToRgb(snapshotData.book.coverStyle.coverHex)
        drawHardcoversAndStacks(openP, stackThickness, coverTint)

        if (openP > 0.08f) {
            val leftPageIndex: Int
            val rightPageIndex: Int

            when (turnDir) {
                1 -> {
                    leftPageIndex = spread * 2
                    rightPageIndex = (spread + 1) * 2 + 1
                }
                -1 -> {
                    leftPageIndex = (spread - 1) * 2
                    rightPageIndex = spread * 2 + 1
                }
                else -> {
                    leftPageIndex = spread * 2
                    rightPageIndex = spread * 2 + 1
                }
            }

            // 4. Underlying Fanned Curved Page Layers (creates visible physical book depth!)
            drawRestingPage(
                sideSign = -1.0f,
                baseZ = stackThickness * 0.72f,
                archScale = 0.62f,
                texId = paperBlankTexId,
                turnP = 0f,
                foldX = foldX
            )
            drawRestingPage(
                sideSign = 1.0f,
                baseZ = stackThickness * 0.72f,
                archScale = 0.62f,
                texId = paperBlankTexId,
                turnP = 0f,
                foldX = foldX
            )

            // 5. Top Active Resting Left & Right Spread Pages
            val leftTex = getOrRenderPageTexture(snapshotData, leftPageIndex, isLeftSide = true)
            drawRestingPage(
                sideSign = -1.0f,
                baseZ = stackThickness,
                archScale = 1.0f,
                texId = leftTex,
                turnP = if (turnDir != 0) turnP else 0f,
                foldX = foldX
            )

            val rightTex = getOrRenderPageTexture(snapshotData, rightPageIndex, isLeftSide = false)
            drawRestingPage(
                sideSign = 1.0f,
                baseZ = stackThickness,
                archScale = 1.0f,
                texId = rightTex,
                turnP = if (turnDir != 0) turnP else 0f,
                foldX = foldX
            )

            // 6. Active Curling Page + Fanned Trailing Leaves
            if (turnDir != 0) {
                val frontIdx = if (turnDir == 1) spread * 2 + 1 else (spread - 1) * 2 + 1
                val backIdx = if (turnDir == 1) (spread + 1) * 2 else spread * 2
                val frontTex = getOrRenderPageTexture(snapshotData, frontIdx, isLeftSide = false)
                val backTex = getOrRenderPageTexture(snapshotData, backIdx, isLeftSide = true)

                drawTurningPage(
                    baseZ = stackThickness + 0.008f,
                    turnP = turnP,
                    grabY = gY,
                    frontTexId = frontTex,
                    backTexId = backTex
                )

                val wave = sin(PI.toFloat() * turnP)
                if (wave > 0.22f) {
                    val fan1 = (turnP - 0.12f * wave).coerceIn(0.01f, 0.99f)
                    drawTurningPage(
                        baseZ = stackThickness + 0.004f,
                        turnP = fan1,
                        grabY = gY * 0.85f,
                        frontTexId = paperBlankTexId,
                        backTexId = paperBlankTexId
                    )
                }
                if (wave > 0.42f) {
                    val fan2 = (turnP - 0.23f * wave).coerceIn(0.01f, 0.99f)
                    drawTurningPage(
                        baseZ = stackThickness + 0.001f,
                        turnP = fan2,
                        grabY = gY * 0.65f,
                        frontTexId = paperBlankTexId,
                        backTexId = paperBlankTexId
                    )
                }
            }
        }
    }

    private fun drawTableDeskSurface() {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, -0.058f)
        Matrix.scaleM(modelMatrix, 0, 24.0f, 20.0f, 0.006f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        setBoxUniforms(materialKind = 4, texId = paperBlankTexId, tint = floatArrayOf(1f, 1f, 1f), gloss = 0.2f)
        drawBox()
    }

    private fun drawShadowPlane(openP: Float) {
        val leftSpan = mix(0.0f, 1.12f, openP)
        val width = 1.16f + leftSpan
        val centerX = (1.16f - leftSpan) * 0.5f

        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, centerX + 0.04f, -0.03f, -0.049f)
        Matrix.scaleM(modelMatrix, 0, width * 1.18f, pageHeight * 1.22f, 0.004f)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glDepthMask(false)
        setBoxUniforms(materialKind = 3, texId = paperBlankTexId, tint = floatArrayOf(1f, 1f, 1f), gloss = 0f)
        drawBox()
        GLES30.glDepthMask(true)
    }

    private fun drawHardcoversAndStacks(openP: Float, stackThickness: Float, coverTint: FloatArray) {
        val boardW = pageWidth * 1.05f
        val boardH = pageHeight * 1.05f
        val boardThick = 0.028f

        drawBoxTransform(
            tx = boardW * 0.5f, ty = 0f, tz = -boardThick * 0.5f,
            sx = boardW, sy = boardH, sz = boardThick,
            rotYDeg = 0f, pivotX = 0f,
            materialKind = 1, texId = coverBackTexId, tint = coverTint, gloss = 0.16f
        )

        drawBoxTransform(
            tx = pageWidth * 0.5f, ty = 0f, tz = stackThickness * 0.5f,
            sx = pageWidth, sy = pageHeight, sz = stackThickness,
            rotYDeg = 0f, pivotX = 0f,
            materialKind = 2, texId = stackEdgeTexId, tint = floatArrayOf(1f, 1f, 1f), gloss = 0.05f
        )

        val hingeAngle = (1.0f - openP) * 180f
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.translateM(modelMatrix, 0, 0f, 0f, 0.01f)
        Matrix.rotateM(modelMatrix, 0, hingeAngle, 0f, 1f, 0f)
        Matrix.translateM(modelMatrix, 0, -boardW * 0.5f, 0f, -boardThick * 0.5f - (1f - openP) * (stackThickness + 0.012f))
        Matrix.scaleM(modelMatrix, 0, boardW, boardH, boardThick)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        setBoxUniforms(materialKind = 1, texId = coverFrontTexId, tint = coverTint, gloss = 0.24f)
        drawBox()

        if (openP > 0.15f) {
            Matrix.setIdentityM(modelMatrix, 0)
            Matrix.rotateM(modelMatrix, 0, hingeAngle, 0f, 1f, 0f)
            Matrix.translateM(modelMatrix, 0, -pageWidth * 0.5f, 0f, stackThickness * 0.5f)
            Matrix.scaleM(modelMatrix, 0, pageWidth, pageHeight, stackThickness)
            Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
            setBoxUniforms(materialKind = 2, texId = stackEdgeTexId, tint = floatArrayOf(1f, 1f, 1f), gloss = 0.05f)
            drawBox()
        }

        drawBoxTransform(
            tx = 0f, ty = 0f, tz = -boardThick * 0.35f,
            sx = 0.085f, sy = boardH, sz = boardThick * 1.45f,
            rotYDeg = 0f, pivotX = 0f,
            materialKind = 1, texId = coverBackTexId, tint = coverTint, gloss = 0.20f
        )
    }

    private fun drawBoxTransform(
        tx: Float, ty: Float, tz: Float,
        sx: Float, sy: Float, sz: Float,
        rotYDeg: Float, pivotX: Float,
        materialKind: Int, texId: Int, tint: FloatArray, gloss: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        if (rotYDeg != 0f) {
            Matrix.translateM(modelMatrix, 0, pivotX, 0f, 0f)
            Matrix.rotateM(modelMatrix, 0, rotYDeg, 0f, 1f, 0f)
            Matrix.translateM(modelMatrix, 0, -pivotX, 0f, 0f)
        }
        Matrix.translateM(modelMatrix, 0, tx, ty, tz)
        Matrix.scaleM(modelMatrix, 0, sx, sy, sz)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)
        setBoxUniforms(materialKind, texId, tint, gloss)
        drawBox()
    }

    private fun setBoxUniforms(materialKind: Int, texId: Int, tint: FloatArray, gloss: Float) {
        GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMVPLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1i(uRenderModeLoc, 2)
        GLES30.glUniform1i(uMaterialKindLoc, materialKind)
        GLES30.glUniform1f(uGlossStrengthLoc, gloss)
        GLES30.glUniform3f(uTintColorLoc, tint[0], tint[1], tint[2])
        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glUniform1i(uFrontTexLoc, 0)
    }

    private fun drawBox() {
        GLES30.glBindVertexArray(boxVao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, boxIndexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun drawRestingPage(
        sideSign: Float,
        baseZ: Float,
        archScale: Float,
        texId: Int,
        turnP: Float,
        foldX: Float
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMVPLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1i(uRenderModeLoc, 0)
        GLES30.glUniform1i(uMaterialKindLoc, 0)
        GLES30.glUniform1f(uSideSignLoc, sideSign)
        GLES30.glUniform1f(uBaseZLoc, baseZ)
        GLES30.glUniform1f(uArchScaleLoc, archScale)
        GLES30.glUniform1f(uTurnProgressLoc, turnP)
        GLES30.glUniform1f(uFoldXLoc, foldX)
        GLES30.glUniform1f(uGlossStrengthLoc, 1.15f)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, texId)
        GLES30.glUniform1i(uFrontTexLoc, 0)

        GLES30.glBindVertexArray(pageVao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, pageIndexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun drawTurningPage(
        baseZ: Float,
        turnP: Float,
        grabY: Float,
        frontTexId: Int,
        backTexId: Int
    ) {
        Matrix.setIdentityM(modelMatrix, 0)
        Matrix.multiplyMM(mvpMatrix, 0, vpMatrix, 0, modelMatrix, 0)

        GLES30.glUniformMatrix4fv(uModelLoc, 1, false, modelMatrix, 0)
        GLES30.glUniformMatrix4fv(uMVPLoc, 1, false, mvpMatrix, 0)
        GLES30.glUniform1i(uRenderModeLoc, 1)
        GLES30.glUniform1i(uMaterialKindLoc, 0)
        GLES30.glUniform1f(uBaseZLoc, baseZ)
        GLES30.glUniform1f(uArchScaleLoc, 1.0f)
        GLES30.glUniform1f(uTurnProgressLoc, turnP)
        GLES30.glUniform1f(uGrabYLoc, grabY)
        GLES30.glUniform1f(uGlossStrengthLoc, 1.4f)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE0)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, frontTexId)
        GLES30.glUniform1i(uFrontTexLoc, 0)

        GLES30.glActiveTexture(GLES30.GL_TEXTURE1)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, backTexId)
        GLES30.glUniform1i(uBackTexLoc, 1)

        GLES30.glBindVertexArray(pageVao)
        GLES30.glDrawElements(GLES30.GL_TRIANGLES, pageIndexCount, GLES30.GL_UNSIGNED_INT, 0)
        GLES30.glBindVertexArray(0)
    }

    private fun rebuildCoverTextures(data: BookWithPages) {
        textureCache.values.forEach { tex ->
            GLES30.glDeleteTextures(1, intArrayOf(tex), 0)
        }
        textureCache.clear()

        if (coverFrontTexId != 0) GLES30.glDeleteTextures(1, intArrayOf(coverFrontTexId), 0)
        if (coverBackTexId != 0) GLES30.glDeleteTextures(1, intArrayOf(coverBackTexId), 0)

        val frontBmp = pageBitmapRenderer.renderCoverBitmap(data.book)
        coverFrontTexId = uploadBitmapTexture(frontBmp)
        frontBmp.recycle()

        val backBmp = pageBitmapRenderer.renderBackCoverBitmap(data.book)
        coverBackTexId = uploadBitmapTexture(backBmp)
        backBmp.recycle()
    }

    private fun getOrRenderPageTexture(
        data: BookWithPages,
        pageIndex: Int,
        isLeftSide: Boolean
    ): Int {
        if (pageIndex < 0 || pageIndex >= data.pages.size) {
            return paperBlankTexId
        }
        val page = data.pages[pageIndex]
        val key = "${page.id}_${page.layoutType}_${page.photoIdsCsv}_${page.caption}_$isLeftSide"
        textureCache[key]?.let { return it }

        val bmp = pageBitmapRenderer.renderPageBitmap(
            page = page,
            photosMap = data.photos,
            isLeftSide = isLeftSide
        )
        val texId = uploadBitmapTexture(bmp)
        bmp.recycle()
        textureCache[key] = texId
        return texId
    }

    private fun createDefaultTextures() {
        val blank = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888).apply {
            eraseColor(Color.rgb(252, 249, 244))
        }
        paperBlankTexId = uploadBitmapTexture(blank)
        blank.recycle()

        val stack = Bitmap.createBitmap(128, 128, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(stack)
        canvas.drawColor(Color.rgb(240, 236, 228))
        val paint = android.graphics.Paint().apply { strokeWidth = 1f }
        for (i in 0 until 128 step 3) {
            paint.color = if (i % 6 == 0) Color.rgb(218, 212, 202) else Color.rgb(246, 242, 236)
            canvas.drawLine(0f, i.toFloat(), 128f, i.toFloat(), paint)
        }
        stackEdgeTexId = uploadBitmapTexture(stack)
        stack.recycle()
    }

    private fun uploadBitmapTexture(bitmap: Bitmap): Int {
        val ids = IntArray(1)
        GLES30.glGenTextures(1, ids, 0)
        val id = ids[0]
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, id)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MIN_FILTER, GLES30.GL_LINEAR_MIPMAP_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAG_FILTER, GLES30.GL_LINEAR)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_S, GLES30.GL_CLAMP_TO_EDGE)
        GLES30.glTexParameteri(GLES30.GL_TEXTURE_2D, GLES30.GL_TEXTURE_WRAP_T, GLES30.GL_CLAMP_TO_EDGE)
        GLUtils.texImage2D(GLES30.GL_TEXTURE_2D, 0, bitmap, 0)
        GLES30.glGenerateMipmap(GLES30.GL_TEXTURE_2D)
        GLES30.glBindTexture(GLES30.GL_TEXTURE_2D, 0)
        return id
    }

    private fun buildPageMesh(cols: Int, rows: Int) {
        val vertCount = (cols + 1) * (rows + 1)
        val floats = FloatArray(vertCount * 2)
        var ptr = 0
        for (r in 0..rows) {
            val v = r.toFloat() / rows.toFloat()
            for (c in 0..cols) {
                val u = c.toFloat() / cols.toFloat()
                floats[ptr++] = u
                floats[ptr++] = v
            }
        }
        val indices = IntArray(cols * rows * 6)
        var ip = 0
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val i0 = r * (cols + 1) + c
                val i1 = i0 + 1
                val i2 = i0 + (cols + 1)
                val i3 = i2 + 1
                indices[ip++] = i0
                indices[ip++] = i1
                indices[ip++] = i2
                indices[ip++] = i1
                indices[ip++] = i3
                indices[ip++] = i2
            }
        }
        pageIndexCount = indices.size

        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        pageVao = vaos[0]
        GLES30.glBindVertexArray(pageVao)

        val vbos = IntArray(2)
        GLES30.glGenBuffers(2, vbos, 0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        val vBuf = toFloatBuffer(floats)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, floats.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 2, GLES30.GL_FLOAT, false, 8, 0)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, vbos[1])
        val iBuf = toIntBuffer(indices)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glBindVertexArray(0)
    }

    private fun buildBoxMesh() {
        val verts = floatArrayOf(
            -0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 0f, 1f,
            0.5f, -0.5f, 0.5f, 0f, 0f, 1f, 1f, 1f,
            0.5f, 0.5f, 0.5f, 0f, 0f, 1f, 1f, 0f,
            -0.5f, 0.5f, 0.5f, 0f, 0f, 1f, 0f, 0f,

            0.5f, -0.5f, -0.5f, 0f, 0f, -1f, 0f, 1f,
            -0.5f, -0.5f, -0.5f, 0f, 0f, -1f, 1f, 1f,
            -0.5f, 0.5f, -0.5f, 0f, 0f, -1f, 1f, 0f,
            0.5f, 0.5f, -0.5f, 0f, 0f, -1f, 0f, 0f,

            0.5f, -0.5f, 0.5f, 1f, 0f, 0f, 0f, 1f,
            0.5f, -0.5f, -0.5f, 1f, 0f, 0f, 1f, 1f,
            0.5f, 0.5f, -0.5f, 1f, 0f, 0f, 1f, 0f,
            0.5f, 0.5f, 0.5f, 1f, 0f, 0f, 0f, 0f,

            -0.5f, -0.5f, -0.5f, -1f, 0f, 0f, 0f, 1f,
            -0.5f, -0.5f, 0.5f, -1f, 0f, 0f, 1f, 1f,
            -0.5f, 0.5f, 0.5f, -1f, 0f, 0f, 1f, 0f,
            -0.5f, 0.5f, -0.5f, -1f, 0f, 0f, 0f, 0f,

            -0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 0f, 1f,
            0.5f, 0.5f, 0.5f, 0f, 1f, 0f, 1f, 1f,
            0.5f, 0.5f, -0.5f, 0f, 1f, 0f, 1f, 0f,
            -0.5f, 0.5f, -0.5f, 0f, 1f, 0f, 0f, 0f,

            -0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 0f, 1f,
            0.5f, -0.5f, -0.5f, 0f, -1f, 0f, 1f, 1f,
            0.5f, -0.5f, 0.5f, 0f, -1f, 0f, 1f, 0f,
            -0.5f, -0.5f, 0.5f, 0f, -1f, 0f, 0f, 0f
        )
        val indices = intArrayOf(
            0, 1, 2, 0, 2, 3,
            4, 5, 6, 4, 6, 7,
            8, 9, 10, 8, 10, 11,
            12, 13, 14, 12, 14, 15,
            16, 17, 18, 16, 18, 19,
            20, 21, 22, 20, 22, 23
        )
        boxIndexCount = indices.size

        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        boxVao = vaos[0]
        GLES30.glBindVertexArray(boxVao)

        val vbos = IntArray(2)
        GLES30.glGenBuffers(2, vbos, 0)

        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbos[0])
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, verts.size * 4, toFloatBuffer(verts), GLES30.GL_STATIC_DRAW)

        val stride = 8 * 4
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, stride, 0)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, stride, 3 * 4)
        GLES30.glEnableVertexAttribArray(3)
        GLES30.glVertexAttribPointer(3, 2, GLES30.GL_FLOAT, false, stride, 6 * 4)

        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, vbos[1])
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, indices.size * 4, toIntBuffer(indices), GLES30.GL_STATIC_DRAW)

        GLES30.glBindVertexArray(0)
    }

    private fun compileProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES30.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, fsSrc)
        val prog = GLES30.glCreateProgram()
        GLES30.glAttachShader(prog, vs)
        GLES30.glAttachShader(prog, fs)
        GLES30.glLinkProgram(prog)
        return prog
    }

    private fun compileShader(type: Int, src: String): Int {
        val shader = GLES30.glCreateShader(type)
        GLES30.glShaderSource(shader, src)
        GLES30.glCompileShader(shader)
        return shader
    }

    private fun toFloatBuffer(data: FloatArray): FloatBuffer =
        ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
            put(data)
            position(0)
        }

    private fun toIntBuffer(data: IntArray): IntBuffer =
        ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asIntBuffer().apply {
            put(data)
            position(0)
        }

    private fun smoothStep(edge0: Float, edge1: Float, x: Float): Float {
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun mix(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    private fun hexToRgb(argb: Long): FloatArray {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f
        return floatArrayOf(r, g, b)
    }
}
