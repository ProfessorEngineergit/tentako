package io.github.professorengineergit.tentako.features.recap

import android.content.Context
import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLExt
import android.opengl.GLES30.*
import android.opengl.GLUtils
import android.view.Surface
import androidx.annotation.RawRes
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** one OpenGL context on the calling thread, drawing into [surface]: a view, or the input of a video encoder */
internal class GlWindow(surface: Surface, video: Boolean) {
    private val display = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
    private val context: android.opengl.EGLContext
    private val window: android.opengl.EGLSurface

    init {
        EGL14.eglInitialize(display, IntArray(1), 0, IntArray(1), 0)
        val wanted = intArrayOf(
            EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_RENDERABLE_TYPE, EGLExt.EGL_OPENGL_ES3_BIT_KHR,
        ) + (if (video) intArrayOf(RECORDABLE, 1) else intArrayOf()) + EGL14.EGL_NONE
        val found = arrayOfNulls<EGLConfig>(1)
        EGL14.eglChooseConfig(display, wanted, 0, found, 0, 1, IntArray(1), 0)
        val config = checkNotNull(found[0]) { "No OpenGL ES 3" }
        context = EGL14.eglCreateContext(display, config, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE), 0)
        window = EGL14.eglCreateWindowSurface(display, config, surface, intArrayOf(EGL14.EGL_NONE), 0)
        check(EGL14.eglMakeCurrent(display, window, window, context)) { "OpenGL refused: ${EGL14.eglGetError()}" }
    }

    private companion object {
        /** EGLExt has it only from Android 8 on */
        const val RECORDABLE = 0x3142
    }

    fun show(nanos: Long? = null): Boolean {
        if (nanos != null) EGLExt.eglPresentationTimeANDROID(display, window, nanos)
        return EGL14.eglSwapBuffers(display, window)
    }

    fun close() {
        EGL14.eglMakeCurrent(display, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
        EGL14.eglDestroySurface(display, window)
        EGL14.eglDestroyContext(display, context)
        EGL14.eglReleaseThread()
    }
}

internal class GlProgram(context: Context, @RawRes parts: IntArray, @RawRes vertex: Int? = null) {
    constructor(context: Context, @RawRes part: Int) : this(context, intArrayOf(part))

    private val id = glCreateProgram()
    private val places = HashMap<String, Int>()
    private var units = 0

    init {
        val source = parts.joinToString("\n") { part -> context.resources.openRawResource(part).bufferedReader().use { it.readText() } }
        val points = vertex?.let { v -> context.resources.openRawResource(v).bufferedReader().use { it.readText() } } ?: VERTEX
        glAttachShader(id, shader(GL_VERTEX_SHADER, points))
        glAttachShader(id, shader(GL_FRAGMENT_SHADER, source))
        glLinkProgram(id)
        val ok = IntArray(1)
        glGetProgramiv(id, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { glGetProgramInfoLog(id) }
    }

    private fun shader(kind: Int, source: String): Int = glCreateShader(kind).also {
        glShaderSource(it, source)
        glCompileShader(it)
        val ok = IntArray(1)
        glGetShaderiv(it, GL_COMPILE_STATUS, ok, 0)
        check(ok[0] != 0) { glGetShaderInfoLog(it) }
    }

    fun use(): GlProgram = apply { glUseProgram(id); units = 0; set("uArea", -1f, -1f, 1f, 1f) }
    private fun at(name: String) = places.getOrPut(name) { glGetUniformLocation(id, name) }

    operator fun set(name: String, x: Float) = glUniform1f(at(name), x)
    fun set(name: String, x: Float, y: Float) = glUniform2f(at(name), x, y)
    fun set(name: String, x: Float, y: Float, z: Float) = glUniform3f(at(name), x, y, z)
    fun set(name: String, x: Float, y: Float, z: Float, w: Float) = glUniform4f(at(name), x, y, z, w)
    operator fun set(name: String, v: FloatArray) = when (v.size) { 3 -> glUniform3fv(at(name), 1, v, 0); else -> glUniform4fv(at(name), v.size / 4, v, 0) }
    fun texture(name: String, texture: Int) {
        glActiveTexture(GL_TEXTURE0 + units)
        glBindTexture(GL_TEXTURE_2D, texture)
        glUniform1i(at(name), units++)
    }

    fun draw() = glDrawArrays(GL_TRIANGLE_STRIP, 0, 4)

    private companion object {
        const val VERTEX = "#version 300 es\nuniform vec4 uArea; out vec2 vUv;\n" +
            "void main() { vUv = vec2(gl_VertexID & 1, gl_VertexID >> 1); gl_Position = vec4(mix(uArea.xy, uArea.zw, vUv), 0, 1); }"
    }
}

/** a picture to draw into, with more range than a screen where the phone can */
internal class GlTarget(val width: Int, val height: Int, wide: Boolean, depth: Boolean = false) {
    val texture = texture(GL_LINEAR)
    private val frame = IntArray(1).also { glGenFramebuffers(1, it, 0) }[0]

    init {
        if (wide) glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA16F, width, height, 0, GL_RGBA, GL_HALF_FLOAT, null)
        else glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, width, height, 0, GL_RGBA, GL_UNSIGNED_BYTE, null)
        glBindFramebuffer(GL_FRAMEBUFFER, frame)
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, texture, 0)
        if (depth) {
            val buffer = IntArray(1).also { glGenRenderbuffers(1, it, 0) }[0]
            glBindRenderbuffer(GL_RENDERBUFFER, buffer)
            glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT24, width, height)
            glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, buffer)
        }
    }

    fun bind() {
        glBindFramebuffer(GL_FRAMEBUFFER, frame)
        glViewport(0, 0, width, height)
    }
}

internal fun texture(filter: Int): Int {
    val id = IntArray(1).also { glGenTextures(1, it, 0) }[0]
    glBindTexture(GL_TEXTURE_2D, id)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE)
    glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE)
    return id
}

internal fun texture(bitmap: Bitmap): Int {
    val id = texture(GL_LINEAR)
    GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
    return id
}

internal fun texture(width: Int, height: Int, values: FloatArray): Int {
    val id = texture(GL_NEAREST)
    val data = ByteBuffer.allocateDirect(values.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().put(values)
    data.position(0)
    glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA32F, width, height, 0, GL_RGBA, GL_FLOAT, data)
    return id
}
