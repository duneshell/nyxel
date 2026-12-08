package dev.apex.gl;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

public final class LazyRewriter {
    private LazyRewriter() {}

    private static final String LZ = "dev/apex/gl/LazyState", GL = "org/lwjgl/opengl/";
    private static final byte[] MARK = "org/lwjgl/".getBytes(StandardCharsets.ISO_8859_1),
            MARK2 = "io/github/humbleui/".getBytes(StandardCharsets.ISO_8859_1),
            MARK3 = "org/jetbrains/skia/".getBytes(StandardCharsets.ISO_8859_1);
    private static final Set<String> DEFER = new HashSet<>();
    private static final String[] NONE = {
        "glColor",
        "glNormal",
        "glBlendFunc",
        "glBlendEquation",
        "glBlendColor",
        "glAlphaFunc",
        "glDepthMask",
        "glDepthFunc",
        "glDepthRange",
        "glCullFace",
        "glShadeModel",
        "glPolygonOffset",
        "glLineWidth",
        "glPointSize",
        "glFog",
        "glLightModel",
        "glColorMaterial",
        "glMaterial",
        "glClearColor",
        "glClearDepth",
        "glClearStencil",
        "glStencilFunc",
        "glStencilOp",
        "glStencilMask",
        "glFrontFace",
        "glPolygonMode",
        "glHint",
        "glLogicOp",
        "glClientActiveTexture",
        "glMultiTexCoord",
        "glTexCoord",
        "glVertex",
        "glGetError",
        "glEnd",
        "glFlush",
        "glFinish",
        "glColorMask"
    };
    private static final String[] FOREIGN = {
        "org/lwjgl/util/glu/",
        "org/lwjgl/nanovg/",
        "org/lwjgl/system/",
        "io/github/humbleui/",
        "org/jetbrains/skia/"
    };

    static {
        final String b = "(Ljava/nio/FloatBuffer;)V", d = "(Ljava/nio/DoubleBuffer;)V";
        for (String s :
                new String[] {
                    "glEnable(I)V",
                    "glDisable(I)V",
                    "glMatrixMode(I)V",
                    "glPushMatrix()V",
                    "glPopMatrix()V",
                    "glLoadIdentity()V",
                    "glTranslatef(FFF)V",
                    "glTranslated(DDD)V",
                    "glRotatef(FFFF)V",
                    "glRotated(DDDD)V",
                    "glScalef(FFF)V",
                    "glScaled(DDD)V",
                    "glOrtho(DDDDDD)V",
                    "glMultMatrix" + b,
                    "glMultMatrix" + d,
                    "glLoadMatrix" + b,
                    "glLoadMatrix" + d,
                    "glBindTexture(II)V",
                    "glNewList(II)V",
                    "glEndList()V",
                    "glCallList(I)V",
                    "glCallLists(Ljava/nio/IntBuffer;)V",
                    "glCallLists(Ljava/nio/ByteBuffer;)V",
                    "glCallLists(Ljava/nio/ShortBuffer;)V",
                    "glDeleteTextures(I)V",
                    "glDeleteTextures(Ljava/nio/IntBuffer;)V",
                    "glBlendFunc(II)V",
                    "glAlphaFunc(IF)V",
                    "glDepthMask(Z)V",
                    "glDepthFunc(I)V",
                    "glCullFace(I)V",
                    "glShadeModel(I)V",
                    "glColorMask(ZZZZ)V",
                    "glPolygonOffset(FF)V",
                    "glLineWidth(F)V",
                    "glColorMaterial(II)V",
                    "glFogf(IF)V",
                    "glFogi(II)V",
                    "glViewport(IIII)V"
                }) {
            DEFER.add(GL + "GL11." + s);
        }
        DEFER.add(GL + "GL14.glBlendFuncSeparate(IIII)V");
        DEFER.add(GL + "EXTBlendFuncSeparate.glBlendFuncSeparateEXT(IIII)V");
        DEFER.add(GL + "GL15.glBindBuffer(II)V");
        DEFER.add(GL + "ARBVertexBufferObject.glBindBufferARB(II)V");
        DEFER.add(GL + "GL20.glUseProgram(I)V");
        DEFER.add(GL + "ARBShaderObjects.glUseProgramObjectARB(I)V");
        DEFER.add(GL + "GL11.glTexParameteri(III)V");
        DEFER.add(GL + "GL30.glBindVertexArray(I)V");
        DEFER.add(GL + "GL30.glBindFramebuffer(II)V");
        DEFER.add(GL + "GL30.glDeleteFramebuffers(I)V");
        DEFER.add(GL + "GL30.glDeleteFramebuffers(Ljava/nio/IntBuffer;)V");
        DEFER.add(GL + "GL30.glBindBufferBase(III)V");
        for (String x :
                new String[] {
                    "glUniform1i(II)V",
                    "glUniform2i(III)V",
                    "glUniform3i(IIII)V",
                    "glUniform1f(IF)V",
                    "glUniform2f(IFF)V",
                    "glUniform3f(IFFF)V",
                    "glUniform4f(IFFFF)V",
                    "glUniform3(ILjava/nio/FloatBuffer;)V",
                    "glUniform4(ILjava/nio/FloatBuffer;)V",
                    "glUniformMatrix4(IZLjava/nio/FloatBuffer;)V"
                }) {
            DEFER.add(GL + "GL20." + x);
        }
        DEFER.add(GL + "GL30.glUniform1ui(II)V");
        DEFER.add(GL + "GL13.glActiveTexture(I)V");
        DEFER.add(GL + "ARBMultitexture.glActiveTextureARB(I)V");
    }

    private static boolean contains(byte[] a, byte[] p) {
        outer:
        for (int i = 0, e = a.length - p.length; i <= e; i++) {
            for (int j = 0; j < p.length; j++) {
                if (a[i + j] != p[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static boolean foreign(String owner) {
        for (String f : FOREIGN) {
            if (owner.startsWith(f)) {
                return true;
            }
        }
        return false;
    }

    private static final String[] DRAWSTATE = {
        "glBlendEquation",
        "glBlendColor",
        "glDepthRange",
        "glPointSize",
        "glFog",
        "glLightModel",
        "glMaterial",
        "glStencil",
        "glFrontFace",
        "glPolygonMode",
        "glLogicOp",
        "glClientActiveTexture"
    };

    private static String kind(String name) {
        for (String p : DRAWSTATE) {
            if (name.startsWith(p)) {
                return "syncD";
            }
        }
        for (String p : NONE) {
            if (name.startsWith(p)) {
                return null;
            }
        }
        if (name.startsWith("glLight")) {
            return "syncM";
        }
        if (name.startsWith("glFrustum")
                || name.startsWith("glMultTranspose")
                || name.startsWith("glLoadTranspose")) {
            return "syncF";
        }
        if (name.startsWith("glTexEnv")) {
            return "syncU";
        }
        return "sync";
    }

    public static byte[] rewrite(String name, byte[] bytes) {
        if (bytes == null
                || name == null
                || name.startsWith("org.lwjgl.") && !name.startsWith("org.lwjgl.util.")
                || name.startsWith("dev.apex.gl.Lazy")
                || name.equals("dev.apex.gl.GlGen")
                || name.equals("dev.apex.gl.GlThread")
                || name.equals("dev.apex.gl.GlInstall")
                || name.equals("dev.apex.gl.GlRewriter")
                || name.equals("dev.apex.gl.GlTrace")
                || name.startsWith("dev.apex.gl.Gx")
                || name.startsWith("java.")
                || name.startsWith("jdk.")
                || name.startsWith("sun.")
                || name.startsWith("org.objectweb.")
                || name.startsWith("org.spongepowered.")
                || !contains(bytes, MARK) && !contains(bytes, MARK2) && !contains(bytes, MARK3)) {
            return bytes;
        }
        final ClassReader reader = new ClassReader(bytes);
        final boolean[] changed = new boolean[1];
        final ClassWriter writer = new ClassWriter(reader, ClassWriter.COMPUTE_MAXS);
        reader.accept(
                new ClassVisitor(Opcodes.ASM9, writer) {
                    @Override
                    public MethodVisitor visitMethod(
                            int access, String n, String d, String sig, String[] ex) {
                        return new MethodVisitor(
                                Opcodes.ASM9, super.visitMethod(access, n, d, sig, ex)) {
                            @Override
                            public void visitMethodInsn(
                                    int op, String owner, String m, String desc, boolean itf) {
                                if (op == Opcodes.INVOKESTATIC && owner.startsWith(GL)) {
                                    changed[0] = true;
                                    if (DEFER.contains(owner + "." + m + desc)) {
                                        super.visitMethodInsn(op, LZ, m, desc, false);
                                        return;
                                    }
                                    if (m.startsWith("gl")) {
                                        final String k = kind(m);
                                        if (k != null) {
                                            super.visitMethodInsn(
                                                    Opcodes.INVOKESTATIC, LZ, k, "()V", false);
                                        }
                                        super.visitMethodInsn(op, owner, m, desc, itf);
                                        if (m.startsWith("glFrustum")
                                                || m.startsWith("glMultTranspose")
                                                || m.startsWith("glLoadTranspose")) {
                                            super.visitMethodInsn(
                                                    Opcodes.INVOKESTATIC,
                                                    LZ,
                                                    "invMode",
                                                    "()V",
                                                    false);
                                        }
                                        if (m.startsWith("glTexParameter")
                                                || m.startsWith("glTextureParameter")
                                                || m.startsWith("glTexStorage")
                                                || m.startsWith("glCopyImage")) {
                                            super.visitMethodInsn(
                                                    Opcodes.INVOKESTATIC,
                                                    LZ,
                                                    "invTex",
                                                    "()V",
                                                    false);
                                        }
                                        if (m.startsWith("glLinkProgram")
                                                || m.startsWith("glDeleteVertexArrays")
                                                || m.startsWith("glVertexArray")
                                                || m.startsWith("glBindBufferRange")
                                                || m.startsWith("glBindBuffersBase")
                                                || m.startsWith("glBindBuffersRange")) {
                                            super.visitMethodInsn(
                                                    Opcodes.INVOKESTATIC,
                                                    LZ,
                                                    "invFilters",
                                                    "()V",
                                                    false);
                                        }
                                        if (m.startsWith("glDeleteBuffers")
                                                || m.startsWith("glDeleteProgram")
                                                || m.startsWith("glDeleteObject")
                                                || m.equals("glFog")
                                                || m.startsWith("glBlendFunc")
                                                || m.startsWith("glUseProgram")
                                                || m.startsWith("glBindBuffer")
                                                || m.startsWith("glAlphaFunc")
                                                || m.startsWith("glDepth")
                                                || m.startsWith("glCullFace")
                                                || m.startsWith("glShadeModel")
                                                || m.startsWith("glColorMask")
                                                || m.startsWith("glPolygonOffset")
                                                || m.startsWith("glLineWidth")
                                                || m.startsWith("glColorMaterial")
                                                || m.startsWith("glFogf")
                                                || m.startsWith("glFogi")) {
                                            super.visitMethodInsn(
                                                    Opcodes.INVOKESTATIC,
                                                    LZ,
                                                    "invFilters",
                                                    "()V",
                                                    false);
                                        }
                                        if (m.equals("glPopAttrib")
                                                || m.startsWith("glBindTextures")
                                                || m.startsWith("glBindTextureUnit")
                                                || m.startsWith("glBindMultiTexture")) {
                                            super.visitMethodInsn(
                                                    Opcodes.INVOKESTATIC,
                                                    LZ,
                                                    "invAll",
                                                    "()V",
                                                    false);
                                        }
                                        return;
                                    }
                                    super.visitMethodInsn(
                                            Opcodes.INVOKESTATIC, LZ, "sync", "()V", false);
                                    super.visitMethodInsn(op, owner, m, desc, itf);
                                    return;
                                }
                                if ((foreign(owner) || owner.startsWith(GL))
                                        && !m.equals("<init>")) {
                                    changed[0] = true;
                                    super.visitMethodInsn(
                                            Opcodes.INVOKESTATIC, LZ, "syncF", "()V", false);
                                    super.visitMethodInsn(op, owner, m, desc, itf);
                                    super.visitMethodInsn(
                                            Opcodes.INVOKESTATIC,
                                            LZ,
                                            owner.startsWith("org/lwjgl/util/glu/")
                                                    ? "invMode"
                                                    : "invF",
                                            "()V",
                                            false);
                                    return;
                                }
                                super.visitMethodInsn(op, owner, m, desc, itf);
                            }
                        };
                    }
                },
                0);
        return changed[0] ? writer.toByteArray() : bytes;
    }
}
