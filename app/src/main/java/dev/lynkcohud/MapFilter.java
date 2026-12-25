package dev.lynkcohud;

import android.graphics.SurfaceTexture;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES11Ext;
import android.opengl.GLES20;
import android.view.Surface;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

/**
 * 地图画到离屏画布 {@link #input}，这里再去掉底图背景，只把道路和路线画到 HUD。
 * 全部在本进程完成，不改动地图。只能在创建它的线程上使用。
 */
final class MapFilter {
    /** 给地图的画布大小，3:2，与 HUD 上的地图区域一致。 */
    static final int WIDTH = 720, HEIGHT = 480;

    private static final String VERTEX = "attribute vec2 p; uniform mat4 m; varying vec2 v; varying vec2 q;"
            + "void main(){ q = p*0.5+0.5; v = (m*vec4(q,0.,1.)).xy; gl_Position = vec4(p,0.,1.); }";
    /*
     * 道路是“比两侧都亮的细条”，日间和夜间底图都成立；大片的绿地、水面、楼块只有一侧有边，不会被选中。
     * 路线和路况用高饱和色，按颜色直接保留。
     */
    private static final String FRAGMENT = "#extension GL_OES_EGL_image_external : require\n"
            + "precision highp float; varying vec2 v; varying vec2 q; uniform samplerExternalOES t; uniform mat4 m; uniform float raw; uniform float edge;"
            + "vec3 at(vec2 o){ return texture2D(t,(m*vec4(q+o/vec2(720.,480.),0.,1.)).xy).rgb; }"
            + "float lum(vec3 c){ return dot(c,vec3(.299,.587,.114)); }"
            + "float side(float l,vec2 d){ return l-max(lum(at(d)),lum(at(-d))); }"
            + "float ridge(float l,float r){ float d=r*.7071; return max("
            + "max(side(l,vec2(r,0.)),side(l,vec2(0.,r))),max(side(l,vec2(d,d)),side(l,vec2(d,-d)))); }"
            + "void main(){ vec3 c=texture2D(t,v).rgb; vec2 e=min(q,1.-q)*vec2(12.,8.);"
            + "float fade=clamp(min(e.x,e.y),0.,1.);"
            + "if(raw>.5){ gl_FragColor=vec4(c*fade,fade); return; }"
            + "float l=lum(c), hi=max(c.r,max(c.g,c.b)), lo=min(c.r,min(c.g,c.b));"
            + "float line=max(ridge(l,5.),max(ridge(l,11.),ridge(l,20.)));"
            + "float road=smoothstep(edge*.35,edge,line)*.85;"
            + "float route=smoothstep(.5,.65,(hi-lo)/max(hi,.01))*smoothstep(.45,.6,hi);"
            + "vec3 o=mix(vec3(road),c/max(hi,.01),route);"
            + "gl_FragColor=vec4(o,max(road,route))*fade; }";

    final Surface input;
    private final boolean raw;
    private final float edge;
    private final SurfaceTexture texture;
    private final EGLDisplay egl;
    private final EGLContext context;
    private final EGLSurface output;
    private final FloatBuffer quad; // 绘制期间不能被回收
    private final int width, height, program;
    private final float[] matrix = new float[16];

    /**
     * @param clarity 0-100，越大越容易把浅色细线当成道路
     * @throws RuntimeException 设备不支持
     */
    MapFilter(Surface hud, int width, int height, boolean raw, int clarity) {
        edge = 0.10f - 0.08f * clarity / 100;
        this.width = width;
        this.height = height;
        this.raw = raw;
        egl = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
        int[] version = new int[2];
        check(EGL14.eglInitialize(egl, version, 0, version, 1));
        EGLConfig[] configs = new EGLConfig[1];
        int[] count = new int[1];
        int[] want = {EGL14.EGL_RED_SIZE, 8, EGL14.EGL_GREEN_SIZE, 8, EGL14.EGL_BLUE_SIZE, 8, EGL14.EGL_ALPHA_SIZE, 8,
                EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE};
        check(EGL14.eglChooseConfig(egl, want, 0, configs, 0, 1, count, 0) && count[0] > 0);
        context = EGL14.eglCreateContext(egl, configs[0], EGL14.EGL_NO_CONTEXT,
                new int[] {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE}, 0);
        check(context != null && context != EGL14.EGL_NO_CONTEXT);
        EGLSurface made = EGL14.EGL_NO_SURFACE;
        try {
            made = EGL14.eglCreateWindowSurface(egl, configs[0], hud, new int[] {EGL14.EGL_NONE}, 0);
            check(made != null && made != EGL14.EGL_NO_SURFACE);
            check(EGL14.eglMakeCurrent(egl, made, made, context));
            program = GLES20.glCreateProgram();
            GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, VERTEX));
            GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT));
            GLES20.glBindAttribLocation(program, 0, "p");
            GLES20.glLinkProgram(program);
            GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, count, 0);
            check(count[0] != 0);
        } catch (RuntimeException e) {
            destroy(made);
            throw e;
        }
        output = made;
        quad = ByteBuffer.allocateDirect(32).order(ByteOrder.nativeOrder()).asFloatBuffer();
        quad.put(new float[] {-1, -1, 1, -1, -1, 1, 1, 1}).position(0);
        GLES20.glVertexAttribPointer(0, 2, GLES20.GL_FLOAT, false, 0, quad);
        GLES20.glEnableVertexAttribArray(0);
        int[] id = new int[1];
        GLES20.glGenTextures(1, id, 0);
        texture = new SurfaceTexture(id[0]);
        texture.setDefaultBufferSize(WIDTH, HEIGHT);
        for (int wrap : new int[] {GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T}) {
            GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, wrap, GLES20.GL_CLAMP_TO_EDGE);
        }
        input = new Surface(texture);
        clear();
    }

    SurfaceTexture texture() { return texture; }

    void draw() {
        texture.updateTexImage();
        texture.getTransformMatrix(matrix);
        GLES20.glViewport(0, 0, width, height);
        GLES20.glUseProgram(program);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(program, "m"), 1, false, matrix, 0);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "raw"), raw ? 1 : 0);
        GLES20.glUniform1f(GLES20.glGetUniformLocation(program, "edge"), edge);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
        EGL14.eglSwapBuffers(egl, output);
    }

    /** 地图断开后清空，不留下过时的画面。 */
    void clear() {
        GLES20.glClearColor(0, 0, 0, 0);
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT);
        EGL14.eglSwapBuffers(egl, output);
    }

    void close() {
        texture.setOnFrameAvailableListener(null);
        input.release();
        texture.release();
        destroy(output);
    }

    private void destroy(EGLSurface s) {
        EGL14.eglMakeCurrent(egl, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
        if (s != null && s != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(egl, s);
        EGL14.eglDestroyContext(egl, context);
        EGL14.eglReleaseThread();
    }

    private static int shader(int type, String source) {
        int s = GLES20.glCreateShader(type);
        GLES20.glShaderSource(s, source);
        GLES20.glCompileShader(s);
        int[] ok = new int[1];
        GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0);
        if (ok[0] == 0) throw new IllegalStateException("shader: " + GLES20.glGetShaderInfoLog(s));
        return s;
    }

    private static void check(boolean ok) {
        if (!ok) throw new IllegalStateException("EGL/GL 0x" + Integer.toHexString(EGL14.eglGetError()));
    }
}
