package dev.apex.misc;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.minecraft.MinecraftProfileTexture;
import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.cull.BeLight;
import dev.apex.cull.CullEngine;
import dev.apex.cull.Cullable;
import dev.apex.font.GlyphCache;
import dev.apex.mixin.BannerTexAccessor;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.entity.BannerBlockEntity;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.SignBlockEntity;
import net.minecraft.block.entity.SkullBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.render.TextRenderUtils;
import net.minecraft.client.render.TextRenderer;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.render.block.entity.BlockEntityRenderer;
import net.minecraft.client.render.model.Model;
import net.minecraft.client.render.model.block.entity.BannerModel;
import net.minecraft.client.render.model.block.entity.HumanoidSkullModel;
import net.minecraft.client.render.model.block.entity.SignModel;
import net.minecraft.client.render.model.block.entity.SkullModel;
import net.minecraft.client.render.texture.TextureManager;
import net.minecraft.client.resource.skin.DefaultSkinUtils;
import net.minecraft.entity.living.player.PlayerEntity;
import net.minecraft.resource.Identifier;
import net.minecraft.text.Text;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;

public final class BeBatch {
    private BeBatch() {}

    private static final int S = 10;
    private static final float K = 0.0625F;
    private static final float H = 0.6666667F;

    private static final int SOLID = 0, TEXT = 1, NOCULL = 2;

    private static final class Group {
        Identifier tex;
        int mode;
        int color;
        float[] d = new float[S * 512];
        int n;
        int first;
    }

    private static final List<Group> groups = new ArrayList<Group>();
    private static int used;
    private static boolean open, failed;
    private static int queued;
    private static long digest;

    static long takeDigest() {
        final long h = digest;
        digest = 0L;
        return h;
    }

    private static java.nio.ByteBuffer bbuf =
            java.nio.ByteBuffer.allocateDirect(4 << 14).order(java.nio.ByteOrder.nativeOrder());
    private static FloatBuffer buf = bbuf.asFloatBuffer();

    private static final Identifier SIGN_TEX = new Identifier("textures/entity/sign.png");
    private static final Identifier SKELETON =
            new Identifier("textures/entity/skeleton/skeleton.png");
    private static final Identifier WITHER =
            new Identifier("textures/entity/skeleton/wither_skeleton.png");
    private static final Identifier ZOMBIE = new Identifier("textures/entity/zombie/zombie.png");
    private static final Identifier CREEPER = new Identifier("textures/entity/creeper/creeper.png");

    private static boolean ready;
    private static float[] signBoard,
            signPole,
            skullS,
            skullH,
            skullHat,
            bannerFlag,
            bannerPole,
            bannerBar;

    private static void init() {
        final SignModel sm = new SignModel();
        signBoard = EntityEngine.mesh(sm.board);
        signPole = EntityEngine.mesh(sm.pole);
        final SkullModel sk = new SkullModel(0, 0, 64, 32);
        skullS = EntityEngine.mesh(sk.skull);
        final HumanoidSkullModel hk = new HumanoidSkullModel();
        skullH = EntityEngine.mesh(hk.skull);
        skullHat = EntityEngine.mesh(((Model) hk).parts.get(1));
        final BannerModel bm = new BannerModel();
        bannerFlag = EntityEngine.mesh(bm.flag);
        bannerPole = EntityEngine.mesh(bm.pole);
        bannerBar = EntityEngine.mesh(bm.bar);
        if (signBoard == null
                || signPole == null
                || skullS == null
                || skullH == null
                || skullHat == null
                || bannerFlag == null
                || bannerPole == null
                || bannerBar == null) {
            throw new IllegalStateException("model is not made of quads");
        }
        ready = true;
    }

    public static void begin() {
        open = (!failed);
        used = 0;
        queued = 0;
        if (!Hitchless.layerPass()) {
            bannerN = 0;
        }
    }

    static final int BANNER_MAX = 32;
    static int bannerN;
    static final int[] bannerPos = new int[BANNER_MAX * 3];
    static final float[] bannerF = new float[BANNER_MAX * 8];
    static final boolean[] bannerStanding = new boolean[BANNER_MAX];
    static final Identifier[] bannerTex = new Identifier[BANNER_MAX];

    static int bannerQuads(
            float[] o,
            boolean standing,
            float rotX,
            float c,
            float s,
            float tx,
            float ty,
            float tz,
            float wy,
            float wz,
            float lu,
            float lv) {
        if (!ready) {
            return 0;
        }
        int at = 0;
        at =
                emitTo(
                        o,
                        at,
                        bannerFlag,
                        K,
                        0,
                        -32.0F * K,
                        0,
                        rotX,
                        0,
                        H,
                        -H,
                        -H,
                        0,
                        wy,
                        wz,
                        c,
                        s,
                        tx,
                        ty,
                        tz,
                        lu,
                        lv);
        if (standing) {
            at =
                    emitTo(
                            o,
                            at,
                            bannerPole,
                            K,
                            0,
                            0,
                            0,
                            0,
                            0,
                            H,
                            -H,
                            -H,
                            0,
                            wy,
                            wz,
                            c,
                            s,
                            tx,
                            ty,
                            tz,
                            lu,
                            lv);
        }
        at =
                emitTo(
                        o, at, bannerBar, K, 0, 0, 0, 0, 0, H, -H, -H, 0, wy, wz, c, s, tx, ty, tz,
                        lu, lv);
        return at;
    }

    private static int emitTo(
            float[] o,
            int at,
            float[] src,
            float unit,
            float px,
            float py,
            float pz,
            float rotX,
            float rotY,
            float sx,
            float sy,
            float sz,
            float wx,
            float wy,
            float wz,
            float c,
            float s,
            float tx,
            float ty,
            float tz,
            float lu,
            float lv) {
        final int verts = src.length / 8;
        if (at + verts * S > o.length) {
            return at;
        }
        final float cx = (float) Math.cos(rotX), snx = (float) Math.sin(rotX);
        final float cyy = (float) Math.cos(rotY), snyy = (float) Math.sin(rotY);
        final float fx = sx < 0 ? -1.0F : 1.0F,
                fy = sy < 0 ? -1.0F : 1.0F,
                fz = sz < 0 ? -1.0F : 1.0F;
        for (int i = 0; i < verts; i++) {
            final int q = i * 8;
            float x = src[q] * unit, y = src[q + 1] * unit, z = src[q + 2] * unit;
            float nx = src[q + 5], ny = src[q + 6], nz = src[q + 7];
            float y1 = cx * y - snx * z, z1 = snx * y + cx * z;
            float ny1 = cx * ny - snx * nz, nz1 = snx * ny + cx * nz;
            y = y1;
            z = z1;
            ny = ny1;
            nz = nz1;
            float x2 = cyy * x + snyy * z, z2 = -snyy * x + cyy * z;
            float nx2 = cyy * nx + snyy * nz, nz2 = -snyy * nx + cyy * nz;
            x = x2 + px;
            y += py;
            z = z2 + pz;
            nx = nx2;
            nz = nz2;
            x = x * sx + wx;
            y = y * sy + wy;
            z = z * sz + wz;
            nx *= fx;
            ny *= fy;
            nz *= fz;
            final float xr = c * x + s * z, zr = -s * x + c * z;
            final float nxr = c * nx + s * nz, nzr = -s * nx + c * nz;
            o[at] = tx + xr;
            o[at + 1] = ty + y;
            o[at + 2] = tz + zr;
            o[at + 3] = src[q + 3];
            o[at + 4] = src[q + 4];
            o[at + 5] = nxr;
            o[at + 6] = ny;
            o[at + 7] = nzr;
            o[at + 8] = lu;
            o[at + 9] = lv;
            at += S;
        }
        return at;
    }

    public static boolean enqueue(
            BlockEntity te, float pt, World world, double camX, double camY, double camZ) {
        final boolean sign = te instanceof SignBlockEntity;
        if (!open) {
            return false;
        }
        final boolean skull = te instanceof SkullBlockEntity;
        final boolean banner = te instanceof BannerBlockEntity;
        if (!(sign || skull || banner)) {
            return false;
        }
        try {
            if (!ready) {
                init();
            }
            if (sign && ((SignBlockEntity) te).currentRow >= 0) {
                return false;
            }
            if (!te.hasWorld()) {
                return false;
            }
            final BlockPos pos = te.getPos();
            if (CullEngine.I.isActive() && ((Cullable) (Object) te).apex$isCulled()) {
                return true;
            }
            final double dx = pos.getX() + 0.5 - camX,
                    dy = pos.getY() + 0.5 - camY,
                    dz = pos.getZ() + 0.5 - camZ;
            if (dx * dx + dy * dy + dz * dz >= te.getSquaredViewDistance()) {
                return true;
            }
            final float d = (float) (pos.getX() - BlockEntityRenderDispatcher.offsetX);
            final float e = (float) (pos.getY() - BlockEntityRenderDispatcher.offsetY);
            final float f = (float) (pos.getZ() - BlockEntityRenderDispatcher.offsetZ);
            if (sign) {
                return addSign((SignBlockEntity) te, world, d, e, f);
            }
            if (skull) {
                return addSkull((SkullBlockEntity) te, world, d, e, f);
            }
            return addBanner((BannerBlockEntity) te, pt, world, d, e, f);
        } catch (Throwable t) {
            if (++errors > 200) {
                failed = true;
            }
            open = false;
            used = 0;
            queued = 0;
            return false;
        }
    }

    private static int errors;

    private static int light(BlockEntity te, World world) {
        final BlockPos pos = te.getPos();
        if (te instanceof BeLight) {
            final BeLight bl = (BeLight) te;
            final int now = dev.apex.Apex.tick;
            final int stamp = bl.apex$lightStamp();
            if (stamp >= 0 && now >= stamp && now - stamp < 4) {
                return bl.apex$lightValue();
            }
            final int l = world.getLightColor(pos, 0);
            bl.apex$setLight(now, l);
            return l;
        }
        return world.getLightColor(pos, 0);
    }

    private static Group group(Identifier tex, int mode, int color) {
        for (int i = 0; i < used; i++) {
            final Group g = groups.get(i);
            if (g.tex == tex && g.mode == mode && g.color == color) {
                return g;
            }
        }
        Group g;
        if (used < groups.size()) {
            g = groups.get(used);
        } else {
            g = new Group();
            groups.add(g);
        }
        used++;
        g.tex = tex;
        g.mode = mode;
        g.color = color;
        g.n = 0;
        return g;
    }

    private static void emit(
            Group g,
            float[] src,
            float unit,
            float px,
            float py,
            float pz,
            float rotX,
            float rotY,
            float sx,
            float sy,
            float sz,
            float wx,
            float wy,
            float wz,
            float c,
            float s,
            float tx,
            float ty,
            float tz,
            float lu,
            float lv) {
        final int verts = src.length / 8;
        if ((g.n + verts) * S > g.d.length) {
            g.d = java.util.Arrays.copyOf(g.d, Math.max(g.d.length * 2, (g.n + verts) * S));
        }
        emitTo(
                g.d, g.n * S, src, unit, px, py, pz, rotX, rotY, sx, sy, sz, wx, wy, wz, c, s, tx,
                ty, tz, lu, lv);
        g.n += verts;
        queued++;
    }

    private static final float[] pmat = {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 1};
    private static final java.nio.FloatBuffer pbuf = org.lwjgl.BufferUtils.createFloatBuffer(16);
    private static int[][] pm;
    private static boolean plinthBad;

    private static boolean plinth(
            int part,
            Identifier tex,
            boolean noCull,
            float unit,
            float rotX,
            float rotY,
            float sx,
            float sy,
            float sz,
            float wx,
            float wy,
            float wz,
            float py,
            float yawDeg,
            float tx,
            float ty,
            float tz,
            float lu,
            float lv) {
        if (plinthBad || !Legion.on() || Hitchless.layerPass()) {
            return false;
        }
        if (pm == null) {
            final float[][] src = {
                signBoard, signPole, skullS, skullH, skullHat, bannerFlag, bannerPole, bannerBar
            };
            final int[][] m = new int[src.length][];
            for (int i = 0; i < src.length; i++) {
                m[i] = Legion.quadMesh(src[i]);
                if (m[i] == null || m[i].length == 0) {
                    plinthBad = true;
                    return false;
                }
            }
            pm = m;
        }
        BlockEntityRenderDispatcher.INSTANCE.textureManager.bind(tex);
        LegionState.lightmap(33985, lu, lv);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        if (noCull) {
            GlStateManager.disableCull();
        }
        GlStateManager.pushMatrix();
        final double ya = Math.toRadians(yawDeg),
                yc = Math.cos(ya),
                ys = Math.sin(ya),
                cY = Math.cos(rotY),
                sY = Math.sin(rotY),
                cX = Math.cos(rotX),
                sX = Math.sin(rotX);
        final double[] d0 = {cY * sx * unit, sY * sX * sx * unit, sY * cX * sx * unit},
                d1 = {0.0, cX * sy * unit, -sX * sy * unit},
                d2 = {-sY * sz * unit, cY * sX * sz * unit, cY * cX * sz * unit};
        final double qx = wx, qy = wy + sy * py, qz = wz;
        final float[] m = pmat;
        for (int c = 0; c < 3; c++) {
            m[c * 4] = (float) (yc * d0[c] + ys * d2[c]);
            m[c * 4 + 1] = (float) d1[c];
            m[c * 4 + 2] = (float) (-ys * d0[c] + yc * d2[c]);
        }
        m[12] = (float) (yc * qx + ys * qz + tx);
        m[13] = (float) (qy + ty);
        m[14] = (float) (-ys * qx + yc * qz + tz);
        pbuf.clear();
        pbuf.put(m).flip();
        GlStateManager.multMatrix(pbuf);
        final boolean ok = Legion.meshQueue(pm[part], -1);
        GlStateManager.popMatrix();
        if (noCull) {
            GlStateManager.enableCull();
        }
        return ok;
    }

    private static final class Seg {
        Identifier tex;
        int color;
        float[] v;
    }

    private static final class Baked {
        Text[] lines;
        Block block;
        int meta;
        TextRenderer font;
        boolean ok, obf;
        Seg[] segs;
    }

    private static final Map<SignBlockEntity, Baked> SIGNS =
            new WeakHashMap<SignBlockEntity, Baked>();

    private static boolean addSign(SignBlockEntity sign, World world, float d, float e, float f) {
        final Block block = sign.getBlock();
        final int meta = sign.getBlockMetadata();
        final TextRenderer font = BlockEntityRenderDispatcher.INSTANCE.getTextRenderer();
        if (font == null) {
            return false;
        }
        Baked b = SIGNS.get(sign);
        if (b == null || !same(b, sign, block, meta, font) || b.obf) {
            b = bake(sign, block, meta, font);
            SIGNS.put(sign, b);
        }
        if (!b.ok) {
            return false;
        }
        final int lt = light(sign, world);
        final float lu = lt % 65536, lv = lt / 65536;
        final boolean standing = block == Blocks.STANDING_SIGN;
        float yawDeg;
        float wx = 0, wy = 0, wz = 0;
        float ty = e + 0.75F * H;
        if (standing) {
            yawDeg = -(meta * 360 / 16.0F);
        } else {
            float l = 0.0F;
            if (meta == 2) l = 180.0F;
            if (meta == 4) l = 90.0F;
            if (meta == 5) l = -90.0F;
            yawDeg = -l;
            wy = -0.3125F;
            wz = -0.4375F;
        }
        final double rad = Math.toRadians(yawDeg);
        final float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
        final float tx = d + 0.5F, tz = f + 0.5F;
        final Group g = group(SIGN_TEX, SOLID, 0);
        if (!plinth(
                0, SIGN_TEX, false, K, 0, 0, H, -H, -H, wx, wy, wz, 0, yawDeg, tx, ty, tz, lu,
                lv)) {
            emit(g, signBoard, K, 0, 0, 0, 0, 0, H, -H, -H, wx, wy, wz, c, s, tx, ty, tz, lu, lv);
        }
        if (standing
                && !plinth(
                        1, SIGN_TEX, false, K, 0, 0, H, -H, -H, wx, wy, wz, 0, yawDeg, tx, ty, tz,
                        lu, lv)) {
            emit(g, signPole, K, 0, 0, 0, 0, 0, H, -H, -H, wx, wy, wz, c, s, tx, ty, tz, lu, lv);
        }
        for (int i = 0; i < b.segs.length; i++) {
            final Seg sg = b.segs[i];
            emit(
                    group(sg.tex, TEXT, sg.color),
                    sg.v,
                    1.0F,
                    0,
                    0,
                    0,
                    0,
                    0,
                    1,
                    1,
                    1,
                    wx,
                    wy,
                    wz,
                    c,
                    s,
                    tx,
                    ty,
                    tz,
                    lu,
                    lv);
        }
        return true;
    }

    private static boolean same(
            Baked b, SignBlockEntity s, Block block, int meta, TextRenderer font) {
        if (b.block != block || b.meta != meta || b.font != font) {
            return false;
        }
        for (int i = 0; i < b.lines.length; i++) {
            if (b.lines[i] != s.lines[i]) {
                return false;
            }
        }
        return true;
    }

    private static Baked bake(SignBlockEntity sign, Block block, int meta, TextRenderer font) {
        final Baked b = new Baked();
        b.lines = sign.lines.clone();
        b.block = block;
        b.meta = meta;
        b.font = font;
        b.segs = new Seg[0];
        if (!(font instanceof dev.apex.font.GlyphSource)) {
            return b;
        }
        final int count = sign.lines.length;
        final dev.apex.font.GlyphSink sink = new dev.apex.font.GlyphSink();
        for (int n = 0; n < count; n++) {
            final Text text = sign.lines[n];
            if (text == null) {
                continue;
            }
            final List<Text> list = TextRenderUtils.wrapText(text, 90, font, false, true);
            final String sline =
                    list != null && list.size() > 0 ? list.get(0).getFormattedString() : "";
            if (sline.length() == 0) {
                continue;
            }
            ((dev.apex.font.GlyphSource) font)
                    .apex$layout(sline, -font.getWidth(sline) / 2, n * 10 - count * 5, 0, sink);
        }
        b.obf = sink.obf;
        final GlyphCache.Run run =
                new GlyphCache.Run(
                        java.util.Arrays.copyOf(sink.data, sink.n * 12),
                        java.util.Arrays.copyOf(sink.tex, sink.n),
                        sink.n);
        run.rects = java.util.Arrays.copyOf(sink.rects, sink.rn);
        final int rn = sink.rn / 8;
        if (run.n == 0 && rn == 0) {
            b.ok = true;
            return b;
        }
        final List<Identifier> texs = new ArrayList<Identifier>();
        final List<Integer> cols = new ArrayList<Integer>();
        final List<float[]> arrs = new ArrayList<float[]>();
        final List<Integer> fill = new ArrayList<Integer>();
        final float l = 0.015625F * H;
        final float hh = 7.99F;
        for (int i = 0; i < run.n; i++) {
            final int o = i * 12;
            final int col =
                    pack(run.data[o + 8], run.data[o + 9], run.data[o + 10], run.data[o + 11]);
            int k = -1;
            for (int j = 0; j < texs.size(); j++) {
                if (texs.get(j) == run.tex[i] && cols.get(j) == col) {
                    k = j;
                    break;
                }
            }
            if (k < 0) {
                k = texs.size();
                texs.add(run.tex[i]);
                cols.add(col);
                arrs.add(new float[8 * 4 * 32]);
                fill.add(0);
            }
            float[] a = arrs.get(k);
            int at = fill.get(k);
            if (at + 32 > a.length) {
                a = java.util.Arrays.copyOf(a, a.length * 2);
                arrs.set(k, a);
            }
            final float x = run.data[o],
                    y = run.data[o + 1],
                    skew = run.data[o + 2],
                    w = run.data[o + 3];
            final float u0 = run.data[o + 4],
                    v0 = run.data[o + 5],
                    u1 = run.data[o + 6],
                    v1 = run.data[o + 7];
            at = tv(a, at, x + skew, y, u0, v0, l);
            at = tv(a, at, x - skew, y + hh, u0, v1, l);
            at = tv(a, at, x + w - skew, y + hh, u1, v1, l);
            at = tv(a, at, x + w + skew, y, u1, v0, l);
            fill.set(k, at);
        }
        final List<Integer> rcols = new ArrayList<Integer>();
        final List<float[]> rarr = new ArrayList<float[]>();
        for (int i = 0; i < rn; i++) {
            final int o = i * 8;
            final int col =
                    pack(run.rects[o + 4], run.rects[o + 5], run.rects[o + 6], run.rects[o + 7]);
            int k = rcols.indexOf(col);
            if (k < 0) {
                k = rcols.size();
                rcols.add(col);
                rarr.add(new float[0]);
            }
            float[] a = rarr.get(k);
            final int at = a.length;
            a = java.util.Arrays.copyOf(a, at + 32);
            final float x0 = run.rects[o],
                    yb = run.rects[o + 1],
                    x1 = run.rects[o + 2],
                    yt = run.rects[o + 3];
            tv(a, at, x0, yt, 0.0F, 0.0F, l);
            tv(a, at + 8, x0, yb, 0.0F, 0.0F, l);
            tv(a, at + 16, x1, yb, 0.0F, 0.0F, l);
            tv(a, at + 24, x1, yt, 0.0F, 0.0F, l);
            rarr.set(k, a);
        }
        b.segs = new Seg[texs.size() + rcols.size()];
        for (int j = 0; j < texs.size(); j++) {
            final Seg sg = new Seg();
            sg.tex = texs.get(j);
            sg.color = cols.get(j);
            sg.v = java.util.Arrays.copyOf(arrs.get(j), fill.get(j));
            b.segs[j] = sg;
        }
        for (int j = 0; j < rcols.size(); j++) {
            final Seg sg = new Seg();
            sg.color = rcols.get(j);
            sg.v = rarr.get(j);
            b.segs[texs.size() + j] = sg;
        }
        b.ok = true;
        return b;
    }

    private static int tv(float[] a, int at, float gx, float gy, float u, float v, float l) {
        a[at] = l * gx;
        a[at + 1] = 0.5F * H - l * gy;
        a[at + 2] = 0.07F * H;
        a[at + 3] = u;
        a[at + 4] = v;
        a[at + 5] = 0.0F;
        a[at + 6] = 0.0F;
        a[at + 7] = -1.0F;
        return at + 8;
    }

    private static int pack(float r, float g, float b, float a) {
        return (cl(a) << 24) | (cl(r) << 16) | (cl(g) << 8) | cl(b);
    }

    private static int cl(float v) {
        final int i = (int) (v * 255.0F + 0.5F);
        return i < 0 ? 0 : Math.min(i, 255);
    }

    private static final Map<SkullBlockEntity, Object[]> SKULL_TEX =
            new WeakHashMap<SkullBlockEntity, Object[]>();

    private static Identifier skullTexture(SkullBlockEntity sk) {
        final int type = sk.getType();
        switch (type) {
            case 1:
                return WITHER;
            case 2:
                return ZOMBIE;
            case 4:
                return CREEPER;
            case 3:
                {
                    final int now = dev.apex.Apex.tick;
                    final Object[] cached = SKULL_TEX.get(sk);
                    if (cached != null
                            && now - (Integer) cached[0] < 40
                            && now >= (Integer) cached[0]) {
                        return (Identifier) cached[1];
                    }
                    Identifier id = DefaultSkinUtils.getDefaultSkin();
                    final GameProfile profile = sk.getProfile();
                    if (profile != null) {
                        final Minecraft mc = Minecraft.getInstance();
                        final Map<MinecraftProfileTexture.Type, MinecraftProfileTexture> map =
                                mc.getSkinManager().getTextures(profile);
                        if (map.containsKey(MinecraftProfileTexture.Type.SKIN)) {
                            id =
                                    mc.getSkinManager()
                                            .register(
                                                    map.get(MinecraftProfileTexture.Type.SKIN),
                                                    MinecraftProfileTexture.Type.SKIN);
                        } else {
                            final UUID uuid = PlayerEntity.getUuid(profile);
                            id = DefaultSkinUtils.getDefaultSkin(uuid);
                        }
                    }
                    SKULL_TEX.put(sk, new Object[] {now, id});
                    return id;
                }
            default:
                return SKELETON;
        }
    }

    private static boolean addSkull(SkullBlockEntity sk, World world, float d, float e, float f) {
        final int type = sk.getType();
        final Direction dir = Direction.byId(sk.getBlockMetadata() & 7);
        float yaw = sk.getRotation() * 360 / 16.0F;
        float tx, ty, tz;
        if (dir != Direction.UP) {
            ty = e + 0.25F;
            switch (dir) {
                case NORTH:
                    tx = d + 0.5F;
                    tz = f + 0.74F;
                    break;
                case SOUTH:
                    tx = d + 0.5F;
                    tz = f + 0.26F;
                    yaw = 180.0F;
                    break;
                case WEST:
                    tx = d + 0.74F;
                    tz = f + 0.5F;
                    yaw = 270.0F;
                    break;
                case EAST:
                default:
                    tx = d + 0.26F;
                    tz = f + 0.5F;
                    yaw = 90.0F;
            }
        } else {
            tx = d + 0.5F;
            ty = e;
            tz = f + 0.5F;
        }
        final Identifier tex = skullTexture(sk);
        final int lt = light(sk, world);
        final float lu = lt % 65536, lv = lt / 65536;
        final float rotY = yaw / (180.0F / (float) Math.PI);
        final Group g = group(tex, NOCULL, 0);
        final boolean human = type == 2 || type == 3;
        if (!plinth(
                human ? 3 : 2,
                tex,
                true,
                K,
                0,
                rotY,
                -1,
                -1,
                1,
                0,
                0,
                0,
                0,
                0,
                tx,
                ty,
                tz,
                lu,
                lv)) {
            emit(
                    g,
                    human ? skullH : skullS,
                    K,
                    0,
                    0,
                    0,
                    0,
                    rotY,
                    -1,
                    -1,
                    1,
                    0,
                    0,
                    0,
                    1,
                    0,
                    tx,
                    ty,
                    tz,
                    lu,
                    lv);
        }
        if (human
                && !plinth(
                        4, tex, true, K, 0, rotY, -1, -1, 1, 0, 0, 0, 0, 0, tx, ty, tz, lu, lv)) {
            emit(g, skullHat, K, 0, 0, 0, 0, rotY, -1, -1, 1, 0, 0, 0, 1, 0, tx, ty, tz, lu, lv);
        }
        return true;
    }

    private static boolean addBanner(
            BannerBlockEntity bn, float pt, World world, float d, float e, float f) {
        final BlockEntityRenderer<BlockEntity> r =
                BlockEntityRenderDispatcher.INSTANCE.getRenderer(bn);
        if (!((Object) r instanceof net.minecraft.client.render.block.entity.BannerRenderer)) {
            return false;
        }
        final boolean standing = bn.getBlock() == Blocks.STANDING_BANNER;
        final int meta = bn.getBlockMetadata();
        final long time = world.getTime();
        float yawDeg, ty, wy = 0, wz = 0;
        if (standing) {
            yawDeg = -(meta * 360 / 16.0F);
            ty = e + 0.75F * H;
        } else {
            float n = 0.0F;
            if (meta == 2) n = 180.0F;
            if (meta == 4) n = 90.0F;
            if (meta == 5) n = -90.0F;
            yawDeg = -n;
            ty = e - 0.25F * H;
            wy = -0.3125F;
            wz = -0.4375F;
        }
        final BlockPos p = bn.getPos();
        final float n = p.getX() * 7 + p.getY() * 9 + p.getZ() * 13 + (float) time + pt;
        final float rotX =
                (-0.0125F
                                + 0.01F
                                        * net.minecraft.util.math.MathHelper.cos(
                                                n * (float) Math.PI * 0.02F))
                        * (float) Math.PI;
        final Identifier tex = ((BannerTexAccessor) (Object) r).apex$texture(bn);
        if (tex == null) {
            return true;
        }
        final int lt = light(bn, world);
        final float lu = lt % 65536, lv = lt / 65536;
        final double rad = Math.toRadians(yawDeg);
        final float c = (float) Math.cos(rad), s = (float) Math.sin(rad);
        final float tx = d + 0.5F, tz = f + 0.5F;
        if (bannerN < BANNER_MAX && !Hitchless.layerPass()) {
            final int q = bannerN++;
            bannerPos[q * 3] = p.getX();
            bannerPos[q * 3 + 1] = p.getY();
            bannerPos[q * 3 + 2] = p.getZ();
            bannerStanding[q] = standing;
            bannerTex[q] = tex;
            bannerF[q * 8] = c;
            bannerF[q * 8 + 1] = s;
            bannerF[q * 8 + 2] = ty - e;
            bannerF[q * 8 + 3] = wy;
            bannerF[q * 8 + 4] = wz;
            bannerF[q * 8 + 5] = lu;
            bannerF[q * 8 + 6] = lv;
            bannerF[q * 8 + 7] = (float) ((time + pt) % 100000L);
        }
        final Group g = group(tex, SOLID, 0);
        if (!plinth(
                5,
                tex,
                false,
                K,
                rotX,
                0,
                H,
                -H,
                -H,
                0,
                wy,
                wz,
                -32.0F * K,
                yawDeg,
                tx,
                ty,
                tz,
                lu,
                lv)) {
            emit(
                    g,
                    bannerFlag,
                    K,
                    0,
                    -32.0F * K,
                    0,
                    rotX,
                    0,
                    H,
                    -H,
                    -H,
                    0,
                    wy,
                    wz,
                    c,
                    s,
                    tx,
                    ty,
                    tz,
                    lu,
                    lv);
        }
        if (standing
                && !plinth(
                        6, tex, false, K, 0, 0, H, -H, -H, 0, wy, wz, 0, yawDeg, tx, ty, tz, lu,
                        lv)) {
            emit(g, bannerPole, K, 0, 0, 0, 0, 0, H, -H, -H, 0, wy, wz, c, s, tx, ty, tz, lu, lv);
        }
        if (!plinth(7, tex, false, K, 0, 0, H, -H, -H, 0, wy, wz, 0, yawDeg, tx, ty, tz, lu, lv)) {
            emit(g, bannerBar, K, 0, 0, 0, 0, 0, H, -H, -H, 0, wy, wz, c, s, tx, ty, tz, lu, lv);
        }
        return true;
    }

    public static void flush() {
        if (!open || queued == 0) {
            return;
        }

        open = false;
        final int prevBuffer = Bindings.arrayBuffer();
        final int prevClient = Bindings.clientTexture();
        try {
            final TextureManager tm = BlockEntityRenderDispatcher.INSTANCE.textureManager;
            if (tm == null) {
                return;
            }
            GlStateManager.enableDepthTest();
            GlStateManager.depthFunc(515);
            GlStateManager.depthMask(true);
            GlStateManager.enableRescaleNormal();
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            if (prevBuffer != 0) {
                GL15.glBindBuffer(34962, 0);
            }
            int total = 0;
            for (int pass = 0; pass < 3; pass++) {
                final int mode = pass == 0 ? SOLID : pass == 1 ? NOCULL : TEXT;
                for (int i = 0; i < used; i++) {
                    final Group g = groups.get(i);
                    if (g.mode == mode && g.n != 0) {
                        g.first = total;
                        total += g.n;
                    }
                }
            }
            {
                long h = digest * 31L + total;
                for (int i = 0; i < used; i++) {
                    final Group g = groups.get(i);
                    final float[] d = g.d;
                    for (int k = 0, e = g.n * S; k < e; k++) {
                        h = h * 31L + Float.floatToRawIntBits(d[k]);
                    }
                }
                digest = h;
            }
            boolean shared = false;
            if (total > 0) {
                final int floats = total * S;
                reserve(floats);
                for (int pass = 0; pass < 3; pass++) {
                    final int mode = pass == 0 ? SOLID : pass == 1 ? NOCULL : TEXT;
                    for (int i = 0; i < used; i++) {
                        final Group g = groups.get(i);
                        if (g.mode == mode && g.n != 0) {
                            buf.put(g.d, 0, g.n * S);
                        }
                    }
                }
                final int vbo = StreamVbo.begin(bbuf, floats * 4, S * 4);
                if (vbo >= 0) {
                    ArrayDraw.on(vbo, S * 4);
                    shared = true;
                }
            }
            for (int pass = 0; pass < 3; pass++) {
                final int mode = pass == 0 ? SOLID : pass == 1 ? NOCULL : TEXT;
                for (int i = 0; i < used; i++) {
                    final Group g = groups.get(i);
                    if (g.mode != mode || g.n == 0) {
                        continue;
                    }
                    if (mode == NOCULL) {
                        GlStateManager.disableCull();
                    } else if (mode == TEXT) {
                        GlStateManager.enableAlphaTest();
                        GlStateManager.depthMask(false);
                        GlStateManager.color4f(
                                ((g.color >> 16) & 255) / 255.0F,
                                ((g.color >> 8) & 255) / 255.0F,
                                (g.color & 255) / 255.0F,
                                ((g.color >>> 24) & 255) / 255.0F);
                    }
                    if (g.tex == null) {
                        GlStateManager.disableTexture();
                    } else {
                        tm.bind(g.tex);
                    }
                    if (shared) {
                        GL11.glDrawArrays(GL11.GL_QUADS, g.first, g.n);
                    } else {
                        draw(g.d, g.n * S);
                    }
                    if (g.tex == null) {
                        GlStateManager.enableTexture();
                    }
                    g.n = 0;
                }
                if (mode == TEXT) {
                    GlStateManager.depthMask(true);
                    GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
                }
            }
            GlStateManager.disableRescaleNormal();
        } catch (Throwable t) {
            if (++errors > 200) {
                failed = true;
            }
        } finally {
            ArrayDraw.off();
            GL13.glClientActiveTexture(prevClient);
            if (prevBuffer != 0) {
                GL15.glBindBuffer(34962, prevBuffer);
            }
            queued = 0;
        }
    }

    private static void reserve(int floats) {
        if (buf.capacity() < floats) {
            bbuf =
                    java.nio.ByteBuffer.allocateDirect((floats + (floats >> 1)) * 4)
                            .order(java.nio.ByteOrder.nativeOrder());
            buf = bbuf.asFloatBuffer();
        }
        buf.clear();
    }

    private static void draw(float[] data, int floats) {
        reserve(floats);
        buf.put(data, 0, floats);
        final int bytes = S * 4;
        final int vbo = StreamVbo.begin(bbuf, floats * 4, bytes);
        GL13.glClientActiveTexture(33984);
        if (vbo >= 0) {
            GL11.glVertexPointer(3, 5126, bytes, (long) vbo);
            GL11.glTexCoordPointer(2, 5126, bytes, (long) vbo + 12);
            GL11.glNormalPointer(5126, bytes, (long) vbo + 20);
        } else {
            buf.position(0);
            GL11.glVertexPointer(3, bytes, buf);
            buf.position(3);
            GL11.glTexCoordPointer(2, bytes, buf);
            buf.position(5);
            GL11.glNormalPointer(bytes, buf);
        }
        GL11.glEnableClientState(32884);
        GL11.glEnableClientState(32888);
        GL11.glEnableClientState(32885);
        GL13.glClientActiveTexture(33985);
        if (vbo >= 0) {
            GL11.glTexCoordPointer(2, 5126, bytes, (long) vbo + 32);
        } else {
            buf.position(8);
            GL11.glTexCoordPointer(2, bytes, buf);
        }
        GL11.glEnableClientState(32888);
        GL11.glDrawArrays(GL11.GL_QUADS, 0, floats / S);
        GL11.glDisableClientState(32888);
        GL13.glClientActiveTexture(33984);
        GL11.glDisableClientState(32885);
        GL11.glDisableClientState(32888);
        GL11.glDisableClientState(32884);
        if (vbo >= 0) {
            StreamVbo.end();
        }
    }

    public static void end() {
        if (queued != 0) {
            if (++errors > 200) {
                failed = true;
            }
            open = false;
            queued = 0;
            used = 0;
        }
    }
}
