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
     * 道路 = 与底色有明暗差、沿某个方向连续延伸、并且两侧都不是道路的细条。
     * 文字笔画太短，图标和楼块不够细长，因此会被去掉。路线和路况用高饱和色，保留原来的颜色。
     */
    private static final String FRAGMENT = "#extension GL_OES_EGL_image_external : require\n"
            + "precision highp float; varying vec2 v; varying vec2 q; uniform samplerExternalOES t; uniform mat4 m;"
            + "uniform float raw; uniform float edge; uniform vec3 bg; uniform float side; uniform float dark;"
            + "float lum(vec3 c){ return dot(c,vec3(.299,.587,.114)); }"
            // x：像道路的程度；y：像路线或路况的程度
            + "vec2 mark(vec3 c){ float l=lum(c)-lum(bg), hi=max(c.r,max(c.g,c.b)), lo=min(c.r,min(c.g,c.b));"
            + "float e=edge*mix(1.,.6,dark); float road=smoothstep(e*.35,e*.8,l*side);"
            + "vec3 h=abs(c-bg-l); road*=1.-dark*smoothstep(.03,.05,max(h.r,max(h.g,h.b))-abs(l)*.15);"
            + "float w=mix(.4,.3,dark);"
            + "return vec2(road,smoothstep(.45,.6,(hi-lo)/max(hi,.01))*smoothstep(w,w+mix(.15,.1,dark),hi)); }"
            + "vec2 at(vec2 o){ return mark(texture2D(t,(m*vec4(q+o/vec2(720.,480.),0.,1.)).xy).rgb); }"
            + "vec2 pair(vec2 d){ vec2 a=at(d), b=at(-d); return vec2(max(a.x,a.y)+max(b.x,b.y),a.y+b.y); }"
            + "float gap(vec2 d){ return 1.-max(at(d).x,at(-d).x); }"
            + "float gaps(float r){ float d=r*.7071; return max(max(gap(vec2(r,0.)),gap(vec2(0.,r))),"
            + "max(gap(vec2(d,d)),gap(vec2(d,-d)))); }"
            + "void main(){ vec3 c=texture2D(t,v).rgb; vec2 e=min(q,1.-q)*vec2(12.,8.);"
            + "float fade=clamp(min(e.x,e.y),0.,1.);"
            + "if(raw>.5){ gl_FragColor=vec4(c*fade,fade); return; }"
            + "vec2 k=mark(c), run=vec2(0.);"
            + "if(k.x+k.y<.02){ gl_FragColor=vec4(0.); return; }"
            + "for(int i=0;i<12;i++){ float a=float(i)*.261799; vec2 d=vec2(cos(a),sin(a));"
            + "vec2 s=(pair(d*5.)+pair(d*10.)+pair(d*16.))/6.;"
            + "run=max(run,vec2(smoothstep(.733,.9,s.x),smoothstep(.65,.817,s.y))); }"
            + "float road=k.x*run.x*max(gaps(12.),gaps(26.))*.85, route=k.y*run.y;"
            + "vec3 o=mix(vec3(1.),c/max(max(c.r,max(c.g,c.b)),.01),route);"
            + "gl_FragColor=vec4(o,1.)*max(road,route)*fade; }";
    private static final String COPY = "#extension GL_OES_EGL_image_external : require\n"
            + "precision mediump float; varying vec2 v; uniform samplerExternalOES t; void main(){ gl_FragColor=texture2D(t,v); }";
    private static final int THUMB_W = 120, THUMB_H = 80;
    /** 每隔多少帧重新判断一次底色。 */
    private static final int PALETTE_FRAMES = 10;

    final Surface input;
    private final boolean raw;
    private final float edge;
    private final SurfaceTexture texture;
    private final EGLDisplay egl;
    private final EGLContext context;
    private final EGLSurface output;
    private final FloatBuffer quad; // 绘制期间不能被回收
    private final int width, height, program, copy;
    private final int[] thumb = new int[1];
    private final ByteBuffer pixels = ByteBuffer.allocateDirect(THUMB_W * THUMB_H * 4);
    private final byte[] bytes = new byte[THUMB_W * THUMB_H * 4];
    private Palette palette;
    private int untilPalette;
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
            program = program(FRAGMENT);
            copy = program(COPY);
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
        int[] small = new int[1];
        GLES20.glGenTextures(1, small, 0);
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, small[0]);
        GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, THUMB_W, THUMB_H, 0, GLES20.GL_RGBA,
                GLES20.GL_UNSIGNED_BYTE, null);
        GLES20.glGenFramebuffers(1, thumb, 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, thumb[0]);
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, small[0], 0);
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
        clear();
    }

    SurfaceTexture texture() { return texture; }

    void draw() {
        texture.updateTexImage();
        texture.getTransformMatrix(matrix);
        if (!raw && --untilPalette < 0) {
            untilPalette = PALETTE_FRAMES;
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, thumb[0]);
            paint(copy, THUMB_W, THUMB_H);
            pixels.rewind();
            GLES20.glReadPixels(0, 0, THUMB_W, THUMB_H, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, pixels);
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0);
            pixels.rewind();
            pixels.get(bytes);
            palette = Palette.of(bytes);
        }
        GLES20.glUseProgram(program);
        GLES20.glUniform1f(at("raw"), raw ? 1 : 0);
        GLES20.glUniform1f(at("edge"), edge);
        if (palette != null) {
            GLES20.glUniform3f(at("bg"), palette.r, palette.g, palette.b);
            GLES20.glUniform1f(at("side"), palette.roadSign);
            GLES20.glUniform1f(at("dark"), palette.dark() ? 1 : 0);
        }
        paint(program, width, height);
        EGL14.eglSwapBuffers(egl, output);
    }

    private int at(String uniform) { return GLES20.glGetUniformLocation(program, uniform); }

    private void paint(int with, int w, int h) {
        GLES20.glViewport(0, 0, w, h);
        GLES20.glUseProgram(with);
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(with, "m"), 1, false, matrix, 0);
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4);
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

    private static int program(String fragment) {
        int p = GLES20.glCreateProgram();
        GLES20.glAttachShader(p, shader(GLES20.GL_VERTEX_SHADER, VERTEX));
        GLES20.glAttachShader(p, shader(GLES20.GL_FRAGMENT_SHADER, fragment));
        GLES20.glBindAttribLocation(p, 0, "p");
        GLES20.glLinkProgram(p);
        int[] ok = new int[1];
        GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0);
        check(ok[0] != 0);
        return p;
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
