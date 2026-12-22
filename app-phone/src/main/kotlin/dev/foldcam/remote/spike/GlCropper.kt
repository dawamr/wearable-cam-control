package dev.foldcam.remote.spike

import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.os.Handler
import android.os.HandlerThread
import android.view.Surface
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicInteger

/**
 * Menerima frame layar lewat [surface], menggambar area persegi ke [target] (input encoder).
 * Semua panggilan GL berjalan di thread sendiri.
 */
class GlCropper(
    private val target: Surface,
    private val outputSide: Int,
    width: Int,
    height: Int,
    private val pacer: FramePacer,
    private val isBackedUp: () -> Boolean,
) {
    lateinit var surface: Surface
        private set

    // Diagnostik M0: dibaca thread lain sekali per detik.
    val received = AtomicInteger()
    val drawn = AtomicInteger()
    val skippedBackedUp = AtomicInteger()

    private val thread = HandlerThread("foldcam-gl").apply { start() }
    private val handler = Handler(thread.looper)

    private var display = EGL14.EGL_NO_DISPLAY
    private var context = EGL14.EGL_NO_CONTEXT
    private var eglSurface = EGL14.EGL_NO_SURFACE
    private var program = 0
    private var textureId = 0
    private lateinit var texture: SurfaceTexture
    private val matrix = FloatArray(16)
    private val positions = floatBuffer(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    private val texCoords = floatBuffer(FloatArray(8))

    init {
        val ready = CountDownLatch(1)
        var failure: Throwable? = null
        handler.post {
            failure = runCatching { setUp(width, height) }.exceptionOrNull()
            ready.countDown()
        }
        ready.await()
        failure?.let {
            thread.quitSafely()
            throw IllegalStateException("Gagal menyiapkan OpenGL", it)
        }
    }

    fun resize(
        width: Int,
        height: Int,
    ) {
        handler.post {
            texture.setDefaultBufferSize(width, height)
            applyCrop(width, height)
        }
    }

    fun release() {
        handler.post {
            texture.setOnFrameAvailableListener(null)
            surface.release()
            texture.release()
            EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(display, eglSurface)
            EGL14.eglDestroyContext(display, context)
            EGL14.eglReleaseThread()
        }
        thread.quitSafely()
        thread.join()
    }

    private fun setUp(
        width: Int,
        height: Int,
    ) {
        setUpEgl()
        program = link(VERTEX_SHADER, FRAGMENT_SHADER)
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        textureId = ids[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        applyCrop(width, height)
        texture = SurfaceTexture(textureId)
        texture.setDefaultBufferSize(width, height)
        texture.setOnFrameAvailableListener({ draw() }, handler)
        surface = Surface(texture)
    }

    private fun setUpEgl() {
        display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val version = IntArray(2)
        check(EGL14.eglInitialize(display, version, 0, version, 1)) { "eglInitialize" }
        val attributes =
            intArrayOf(
                EGL14.EGL_RED_SIZE, 8,
                EGL14.EGL_GREEN_SIZE, 8,
                EGL14.EGL_BLUE_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT,
                EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_NONE,
            )
        val configs = arrayOfNulls<EGLConfig>(1)
        val count = IntArray(1)
        check(EGL14.eglChooseConfig(display, attributes, 0, configs, 0, 1, count, 0) && count[0] > 0) { "eglChooseConfig" }
        val contextAttributes = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE)
        context = EGL14.eglCreateContext(display, configs[0], EGL14.EGL_NO_CONTEXT, contextAttributes, 0)
        eglSurface = EGL14.eglCreateWindowSurface(display, configs[0], target, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, eglSurface, eglSurface, context)) { "eglMakeCurrent" }
    }

    private fun applyCrop(
        width: Int,
        height: Int,
    ) {
        val crop = squareCrop(width, height)
        val left = crop.left.toFloat() / width
        val right = (crop.left + crop.side).toFloat() / width
        // Koordinat tekstur berawal di kiri bawah, koordinat layar di kiri atas.
        val top = 1f - crop.top.toFloat() / height
        val bottom = 1f - (crop.top + crop.side).toFloat() / height
        texCoords.clear()
        texCoords.put(floatArrayOf(left, bottom, right, bottom, left, top, right, top))
        texCoords.position(0)
    }

    private fun draw() {
        texture.updateTexImage()
        val timestampNs = texture.timestamp
        received.incrementAndGet()
        if (isBackedUp()) {
            skippedBackedUp.incrementAndGet()
            return
        }
        if (!pacer.shouldRender(timestampNs)) return
        drawn.incrementAndGet()
        texture.getTransformMatrix(matrix)

        GLES20.glViewport(0, 0, outputSide, outputSide)
        GLES20.glUseProgram(program)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, textureId)
        val position = GLES20.glGetAttribLocation(program, "aPosition")
        val coordinate = GLES20.glGetAttribLocation(program, "aTexCoord")
        GLES20.glEnableVertexAttribArray(position)
        GLES20.glVertexAttribPointer(position, 2, GLES20.GL_FLOAT, false, 0, positions)
        GLES20.glEnableVertexAttribArray(coordinate)
        GLES20.glVertexAttribPointer(coordinate, 2, GLES20.GL_FLOAT, false, 0, texCoords)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "uTexMatrix"), 1, false, matrix, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)

        EGLExt.eglPresentationTimeANDROID(display, eglSurface, timestampNs)
        EGL14.eglSwapBuffers(display, eglSurface)
    }

    private fun link(
        vertex: String,
        fragment: String,
    ): Int {
        fun compile(
            type: Int,
            source: String,
        ): Int {
            val shader = GLES20.glCreateShader(type)
            GLES20.glShaderSource(shader, source)
            GLES20.glCompileShader(shader)
            val status = IntArray(1)
            GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, status, 0)
            check(status[0] == GLES20.GL_TRUE) { GLES20.glGetShaderInfoLog(shader) }
            return shader
        }
        val linked = GLES20.glCreateProgram()
        GLES20.glAttachShader(linked, compile(GLES20.GL_VERTEX_SHADER, vertex))
        GLES20.glAttachShader(linked, compile(GLES20.GL_FRAGMENT_SHADER, fragment))
        GLES20.glLinkProgram(linked)
        val status = IntArray(1)
        GLES20.glGetProgramiv(linked, GLES20.GL_LINK_STATUS, status, 0)
        check(status[0] == GLES20.GL_TRUE) { GLES20.glGetProgramInfoLog(linked) }
        return linked
    }

    private companion object {
        const val EGL_RECORDABLE_ANDROID = 0x3142

        const val VERTEX_SHADER = """
            attribute vec4 aPosition;
            attribute vec4 aTexCoord;
            uniform mat4 uTexMatrix;
            varying vec2 vTexCoord;
            void main() {
                gl_Position = aPosition;
                vTexCoord = (uTexMatrix * aTexCoord).xy;
            }
        """

        const val FRAGMENT_SHADER = """
            #extension GL_OES_EGL_image_external : require
            precision mediump float;
            varying vec2 vTexCoord;
            uniform samplerExternalOES uTexture;
            void main() {
                gl_FragColor = texture2D(uTexture, vTexCoord);
            }
        """

        fun floatBuffer(values: FloatArray): FloatBuffer =
            ByteBuffer
                .allocateDirect(values.size * Float.SIZE_BYTES)
                .order(ByteOrder.nativeOrder())
                .asFloatBuffer()
                .apply {
                    put(values)
                    position(0)
                }
    }
}
