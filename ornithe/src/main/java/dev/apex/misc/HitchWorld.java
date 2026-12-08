package dev.apex.misc;

import dev.apex.Apex;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL30C;

public final class HitchWorld {
    private HitchWorld() {}

    private static final ByteBuffer GB =
            ByteBuffer.allocateDirect(2 << 20).order(ByteOrder.nativeOrder());
    private static final int BMAX = 32;
    private static final int[] bFirst = new int[BMAX],
            bCount = new int[BMAX],
            bTex = new int[BMAX],
            bMode = new int[BMAX],
            bSrc = new int[BMAX],
            bDst = new int[BMAX];
    private static final boolean[] bBlend = new boolean[BMAX], bMask = new boolean[BMAX];
    private static int bn;

    private static int rgba(float r, float g, float b, float a) {
        final int R = Math.round(Math.max(0.0F, Math.min(1.0F, r)) * 255.0F),
                G = Math.round(Math.max(0.0F, Math.min(1.0F, g)) * 255.0F),
                B = Math.round(Math.max(0.0F, Math.min(1.0F, b)) * 255.0F),
                A = Math.round(Math.max(0.0F, Math.min(1.0F, a)) * 255.0F);
        return ByteOrder.nativeOrder() == ByteOrder.LITTLE_ENDIAN
                ? R | G << 8 | B << 16 | A << 24
                : R << 24 | G << 16 | B << 8 | A;
    }

    private static void batch(int tex, int mode, boolean blend, int src, int dst, boolean mask) {
        final int first = GB.position() / 32;
        if (bn > 0
                        && bTex[bn - 1] == tex
                        && bMode[bn - 1] == mode
                        && bBlend[bn - 1] == blend
                        && bMask[bn - 1] == mask
                || bn == BMAX) {
            return;
        }
        if (bn > 0) {
            bCount[bn - 1] = first - bFirst[bn - 1];
        }
        bFirst[bn] = first;
        bTex[bn] = tex;
        bMode[bn] = mode;
        bBlend[bn] = blend;
        bSrc[bn] = src;
        bDst[bn] = dst;
        bMask[bn] = mask;
        bn++;
    }

    private static void close() {
        if (bn > 0) {
            bCount[bn - 1] = GB.position() / 32 - bFirst[bn - 1];
        }
    }

    private static void vert(
            double[] mv,
            double x,
            double y,
            double z,
            float u,
            float v,
            int rgba,
            int lu,
            int lv,
            float nx,
            float ny,
            float nz,
            boolean lit) {
        GB.putFloat((float) (mv[0] * x + mv[4] * y + mv[8] * z + mv[12]));
        GB.putFloat((float) (mv[1] * x + mv[5] * y + mv[9] * z + mv[13]));
        GB.putFloat((float) (mv[2] * x + mv[6] * y + mv[10] * z + mv[14]));
        GB.putFloat(u).putFloat(v).putInt(rgba).putShort((short) lu).putShort((short) lv);
        final double ex = mv[0] * nx + mv[4] * ny + mv[8] * nz,
                ey = mv[1] * nx + mv[5] * ny + mv[9] * nz,
                ez = mv[2] * nx + mv[6] * ny + mv[10] * nz;
        final double l = Math.max(1.0e-6, Math.sqrt(ex * ex + ey * ey + ez * ez));
        GB.put((byte) Math.round(ex / l * 127.0))
                .put((byte) Math.round(ey / l * 127.0))
                .put((byte) Math.round(ez / l * 127.0));
        GB.put((byte) (lit ? 127 : 0));
    }

    private static final int[] holes = new int[32 * 3];

    private static net.minecraft.block.state.BlockState stateAt(
            net.minecraft.client.world.ClientWorld w, net.minecraft.util.math.BlockPos p) {
        final PacketTrack.BlockChange c = PacketTrack.BLOCKS.get(p.toLong());
        if (c != null && c.state instanceof net.minecraft.block.state.BlockState) {
            return (net.minecraft.block.state.BlockState) c.state;
        }
        return w.getBlockState(p);
    }

    private static float shade(net.minecraft.util.math.Direction d) {
        if (d == null) {
            return 1.0F;
        }
        switch (d.ordinal()) {
            case 0:
                return 0.5F;
            case 1:
                return 1.0F;
            case 2:
            case 3:
                return 0.8F;
            default:
                return 0.6F;
        }
    }

    private static void quads(
            net.minecraft.client.world.ClientWorld w,
            net.minecraft.client.resource.model.BakedModel m,
            net.minecraft.util.math.Direction face,
            net.minecraft.util.math.BlockPos pos,
            net.minecraft.block.state.BlockState st,
            double[] mv,
            double cx,
            double cy,
            double cz,
            int atlas,
            boolean blend) {
        final java.util.List<net.minecraft.client.resource.model.BakedQuad> qs =
                face == null ? m.getQuads() : m.getQuads(face);
        if (qs == null || qs.isEmpty()) {
            return;
        }
        for (net.minecraft.client.resource.model.BakedQuad q : qs) {
            if (GB.remaining() < 4 * 32) {
                return;
            }
            final int[] v = q.getVertices();
            if (v == null || v.length < 28) {
                continue;
            }
            final net.minecraft.util.math.Direction qf = q.getFace();
            final net.minecraft.util.math.BlockPos lp = qf == null ? pos : pos.offset(qf);
            final int light = w.getLightColor(lp, 0);
            float r = 1.0F, g = 1.0F, b = 1.0F;
            if (q.hasTint()) {
                final int c = st.getBlock().getColor(w, pos, q.getTintIndex());
                r = (c >> 16 & 255) / 255.0F;
                g = (c >> 8 & 255) / 255.0F;
                b = (c & 255) / 255.0F;
            }
            final float sh = shade(qf);
            batch(atlas, 7, blend, 0x0302, 0x0303, !blend);
            final int stride = v.length / 4;
            for (int k = 0; k < 4; k++) {
                final int o = k * stride;
                final float x = Float.intBitsToFloat(v[o]),
                        y = Float.intBitsToFloat(v[o + 1]),
                        z = Float.intBitsToFloat(v[o + 2]);
                final int col = v[o + 3];
                final float cr = (col & 255) / 255.0F,
                        cg = (col >> 8 & 255) / 255.0F,
                        cb = (col >> 16 & 255) / 255.0F;
                vert(
                        mv,
                        pos.getX() + x - cx,
                        pos.getY() + y - cy,
                        pos.getZ() + z - cz,
                        Float.intBitsToFloat(v[o + 4]),
                        Float.intBitsToFloat(v[o + 5]),
                        rgba(r * cr * sh, g * cg * sh, b * cb * sh, 1.0F),
                        light & 0xFFFF,
                        light >>> 16,
                        0,
                        1,
                        0,
                        false);
            }
        }
    }

    private static boolean renders(net.minecraft.block.state.BlockState s) {
        return s != null
                && s.getBlock().getMaterial() != net.minecraft.block.material.Material.AIR
                && s.getBlock().getRenderType() == 3;
    }

    static int prepareBlocks() {
        int n = 0;
        try {
            final net.minecraft.client.world.ClientWorld w =
                    net.minecraft.client.Minecraft.getInstance().world;
            if (w == null || PacketTrack.BLOCKS.isEmpty()) {
                HitchTerrain.setHoles(holes, 0);
                return 0;
            }
            for (PacketTrack.BlockChange c : PacketTrack.BLOCKS.values()) {
                if (n == 32) {
                    break;
                }
                final net.minecraft.block.state.BlockState old = w.getBlockState(c.pos);
                if (old == c.state) {
                    continue;
                }
                holes[n * 3] = c.pos.getX();
                holes[n * 3 + 1] = c.pos.getY();
                holes[n * 3 + 2] = c.pos.getZ();
                n++;
            }
        } catch (Throwable t) {
            n = 0;
        }
        HitchTerrain.setHoles(holes, n);
        return n;
    }

    static void drawBlocks(
            double[] mv,
            float[] pj,
            double cx,
            double cy,
            double cz,
            Hitchless.FogSnap fog,
            int lightTex,
            int atlas) {
        if (PacketTrack.BLOCKS.isEmpty()) {
            return;
        }
        try {
            final net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
            final net.minecraft.client.world.ClientWorld w = mc.world;
            if (w == null) {
                return;
            }
            final net.minecraft.client.render.block.BlockRenderDispatcher br =
                    mc.getBlockRenderDispatcher();
            GB.clear();
            bn = 0;
            int n = 0;
            for (PacketTrack.BlockChange c : PacketTrack.BLOCKS.values()) {
                if (n++ == 32) {
                    break;
                }
                final net.minecraft.block.state.BlockState old = w.getBlockState(c.pos);
                if (old == c.state || !(c.state instanceof net.minecraft.block.state.BlockState)) {
                    continue;
                }
                final net.minecraft.block.state.BlockState now =
                        (net.minecraft.block.state.BlockState) c.state;
                if (renders(now)) {
                    final net.minecraft.client.resource.model.BakedModel m =
                            br.getModel(now, w, c.pos);
                    final boolean blend =
                            String.valueOf(now.getBlock().getRenderLayer()).contains("TRANSLUCENT");
                    if (m != null) {
                        quads(w, m, null, c.pos, now, mv, cx, cy, cz, atlas, blend);
                        for (net.minecraft.util.math.Direction d :
                                net.minecraft.util.math.Direction.values()) {
                            final net.minecraft.block.state.BlockState nb =
                                    stateAt(w, c.pos.offset(d));
                            if (nb == null || !nb.getBlock().isOpaqueCube()) {
                                quads(w, m, d, c.pos, now, mv, cx, cy, cz, atlas, blend);
                            }
                        }
                    }
                }
                final boolean oldHid = old.getBlock().isOpaqueCube(),
                        nowHides = now.getBlock().isOpaqueCube();
                if (oldHid && !nowHides) {
                    for (net.minecraft.util.math.Direction d :
                            net.minecraft.util.math.Direction.values()) {
                        final net.minecraft.util.math.BlockPos np = c.pos.offset(d);
                        final net.minecraft.block.state.BlockState nb = stateAt(w, np);
                        if (!renders(nb) || PacketTrack.BLOCKS.containsKey(np.toLong())) {
                            continue;
                        }
                        final net.minecraft.client.resource.model.BakedModel m =
                                br.getModel(nb, w, np);
                        if (m != null) {
                            final boolean blend =
                                    String.valueOf(nb.getBlock().getRenderLayer())
                                            .contains("TRANSLUCENT");
                            quads(w, m, d.getOpposite(), np, nb, mv, cx, cy, cz, atlas, blend);
                        }
                    }
                }
            }
            close();
            HitchShadow.geometry(
                    GB,
                    GB.position(),
                    bFirst,
                    bCount,
                    bTex,
                    bMode,
                    bBlend,
                    bSrc,
                    bDst,
                    bMask,
                    bn,
                    mv,
                    pj,
                    fog,
                    lightTex);
            GB.clear();
        } catch (Throwable t) {
            GB.clear();
            bn = 0;
        }
    }

    static final class Chests {
        int n;
        final int[] pos = new int[ChestBatch.SNAP_MAX * 3],
                slot = new int[ChestBatch.SNAP_MAX],
                viewers = new int[ChestBatch.SNAP_MAX];
        final float[] f = new float[ChestBatch.SNAP_MAX * 8];
        final boolean[] dbl = new boolean[ChestBatch.SNAP_MAX];
        float td;
        long at;
    }

    private static final int[] chestTex = new int[7];
    private static long chestTexAt;

    static void snapChests(net.minecraft.client.Minecraft mc, Chests c, float td) {
        final int n = Math.min(ChestBatch.snapN, ChestBatch.SNAP_MAX);
        c.n = n;
        System.arraycopy(ChestBatch.snapPos, 0, c.pos, 0, n * 3);
        System.arraycopy(ChestBatch.snapSlot, 0, c.slot, 0, n);
        System.arraycopy(ChestBatch.snapViewers, 0, c.viewers, 0, n);
        System.arraycopy(ChestBatch.snapF, 0, c.f, 0, n * 8);
        System.arraycopy(ChestBatch.snapDbl, 0, c.dbl, 0, n);
        c.td = td;
        c.at = System.nanoTime();
        if (c.at - chestTexAt > 5_000_000_000L) {
            chestTexAt = c.at;
            try {
                for (int i = 0; i < 7; i++) {
                    final net.minecraft.resource.Identifier id = ChestBatch.chestTexture(i);
                    final net.minecraft.client.render.texture.Texture t =
                            id == null ? null : mc.getTextureManager().get(id);
                    chestTex[i] = t == null ? 0 : t.getGlId();
                }
            } catch (Throwable ignored) {
            }
        }
    }

    private static final float[] CQ = new float[72 * 10 * 2];

    static int drawChests(
            Chests c,
            double ticks,
            double[] mv,
            float[] pj,
            double cx,
            double cy,
            double cz,
            Hitchless.FogSnap fog,
            int lightTex,
            float[] boxMin,
            float[] boxMax,
            int boxes,
            double frameCamX,
            double frameCamY,
            double frameCamZ,
            boolean[] moved) {
        if (c == null || c.n == 0) {
            return 0;
        }
        int drew = 0;
        try {
            GB.clear();
            bn = 0;
            final double P = c.td + Math.max(0.0, ticks);
            final int nt = (int) Math.floor(P);
            final float frac = (float) (P - nt);
            for (int i = 0; i < c.n; i++) {
                final int px = c.pos[i * 3], py = c.pos[i * 3 + 1], pz = c.pos[i * 3 + 2];
                final long key = new net.minecraft.util.math.BlockPos(px, py, pz).toLong();
                int viewers = c.viewers[i];
                final int sent = PacketTrack.chestViewers(key, c.at);
                if (sent >= 0) {
                    viewers = sent;
                }
                float prog = c.f[i * 8 + 6], last = c.f[i * 8 + 7];
                for (int k = 0; k < nt && k < 40; k++) {
                    last = prog;
                    prog = viewers > 0 ? Math.min(1.0F, prog + 0.1F) : Math.max(0.0F, prog - 0.1F);
                }
                float h = last + (prog - last) * (nt == 0 ? c.td + (float) ticks : frac);
                final float h0 = c.f[i * 8 + 7] + (c.f[i * 8 + 6] - c.f[i * 8 + 7]) * c.td;
                if (Math.abs(h - h0) < 1.0e-3F) {
                    continue;
                }
                h = 1.0F - h;
                h = 1.0F - h * h * h;
                final float lid = -(h * (float) Math.PI / 2.0F);
                final int floats =
                        ChestBatch.chestQuads(
                                CQ,
                                c.dbl[i],
                                lid,
                                c.f[i * 8],
                                c.f[i * 8 + 1],
                                c.f[i * 8 + 2],
                                c.f[i * 8 + 3],
                                (float) (px - cx),
                                (float) (py - cy) + 1.0F,
                                (float) (pz - cz) + 1.0F,
                                c.f[i * 8 + 4],
                                c.f[i * 8 + 5]);
                if (floats == 0 || GB.remaining() < floats / 10 * 32) {
                    continue;
                }
                batch(chestTex[c.slot[i]], 7, false, 0, 0, true);
                for (int o = 0; o < floats; o += 10) {
                    vert(
                            mv,
                            CQ[o],
                            CQ[o + 1],
                            CQ[o + 2],
                            CQ[o + 3],
                            CQ[o + 4],
                            rgba(1, 1, 1, 1),
                            (int) CQ[o + 8],
                            (int) CQ[o + 9],
                            CQ[o + 5],
                            CQ[o + 6],
                            CQ[o + 7],
                            true);
                }
                hide(
                        px + 0.5, py + 0.5, pz + 0.5, boxMin, boxMax, boxes, frameCamX, frameCamY,
                        frameCamZ, moved);
                drew++;
            }
            close();
            if (drew > 0) {
                HitchShadow.geometry(
                        GB,
                        GB.position(),
                        bFirst,
                        bCount,
                        bTex,
                        bMode,
                        bBlend,
                        bSrc,
                        bDst,
                        bMask,
                        bn,
                        mv,
                        pj,
                        fog,
                        lightTex);
            }
            GB.clear();
        } catch (Throwable t) {
            GB.clear();
            bn = 0;
        }
        return drew;
    }

    static final class Decor {
        int banners;
        final int[] bPos = new int[BeBatch.BANNER_MAX * 3], bTex = new int[BeBatch.BANNER_MAX];
        final float[] bF = new float[BeBatch.BANNER_MAX * 8];
        final boolean[] bStanding = new boolean[BeBatch.BANNER_MAX];
        int books;
        final int[] kPos = new int[8 * 3];
        final float[] kF = new float[8 * 10];
        float td;
        long at;
    }

    private static volatile int bookTex;
    private static long bookTexAt;
    private static final net.minecraft.resource.Identifier BOOK =
            new net.minecraft.resource.Identifier("textures/entity/enchanting_table_book.png");

    static void snapDecor(
            net.minecraft.client.Minecraft mc,
            Decor d,
            float td,
            double camX,
            double camY,
            double camZ) {
        d.td = td;
        d.at = System.nanoTime();
        final int n = Math.min(BeBatch.bannerN, BeBatch.BANNER_MAX);
        d.banners = 0;
        try {
            for (int i = 0; i < n; i++) {
                final net.minecraft.client.render.texture.Texture t =
                        BeBatch.bannerTex[i] == null
                                ? null
                                : mc.getTextureManager().get(BeBatch.bannerTex[i]);
                if (t == null) {
                    continue;
                }
                final int k = d.banners++;
                d.bTex[k] = t.getGlId();
                d.bStanding[k] = BeBatch.bannerStanding[i];
                System.arraycopy(BeBatch.bannerPos, i * 3, d.bPos, k * 3, 3);
                System.arraycopy(BeBatch.bannerF, i * 8, d.bF, k * 8, 8);
            }
            d.books = 0;
            if (mc.world != null) {
                final java.util.List<?> bes = mc.world.blockEntities;
                for (int i = 0, size = bes.size(); i < size && d.books < 8; i++) {
                    final Object o = bes.get(i);
                    if (!(o instanceof net.minecraft.block.entity.EnchantingTableBlockEntity)) {
                        continue;
                    }
                    final net.minecraft.block.entity.EnchantingTableBlockEntity e =
                            (net.minecraft.block.entity.EnchantingTableBlockEntity) o;
                    final net.minecraft.util.math.BlockPos p = e.getPos();
                    final double dx = p.getX() + 0.5 - camX,
                            dy = p.getY() + 0.5 - camY,
                            dz = p.getZ() + 0.5 - camZ;
                    if (dx * dx + dy * dy + dz * dz > 32.0 * 32.0) {
                        continue;
                    }
                    final int k = d.books++;
                    d.kPos[k * 3] = p.getX();
                    d.kPos[k * 3 + 1] = p.getY();
                    d.kPos[k * 3 + 2] = p.getZ();
                    final float[] f = d.kF;
                    f[k * 10] = e.ticks;
                    f[k * 10 + 1] = e.pageAngle;
                    f[k * 10 + 2] = e.lastPageAngle;
                    f[k * 10 + 3] = e.flip;
                    f[k * 10 + 4] = e.lastFlip;
                    f[k * 10 + 5] = e.pageTurningSpeed;
                    f[k * 10 + 6] = e.lastPageTurningSpeed;
                    f[k * 10 + 7] = e.pageRotation;
                    f[k * 10 + 8] = e.lastPageRotation;
                    f[k * 10 + 9] = e.rotation;
                }
            }
            if (d.at - bookTexAt > 5_000_000_000L) {
                bookTexAt = d.at;
                final net.minecraft.client.render.texture.Texture t =
                        mc.getTextureManager().get(BOOK);
                bookTex = t == null ? 0 : t.getGlId();
            }
        } catch (Throwable t) {
            d.banners = 0;
            d.books = 0;
        }
    }

    private static final float[] BQ = new float[3 * 64 * 10];
    private static net.minecraft.client.render.model.block.entity.EnchantingTableBookModel
            bookModel;
    private static float[][] bookMesh;

    private static void hide(
            double wx,
            double wy,
            double wz,
            float[] boxMin,
            float[] boxMax,
            int boxes,
            double fcx,
            double fcy,
            double fcz,
            boolean[] moved) {
        final double bx = wx - fcx, by = wy - fcy, bz = wz - fcz;
        for (int b = 0; b < boxes; b++) {
            if (bx >= boxMin[b * 3]
                    && bx <= boxMax[b * 3]
                    && by >= boxMin[b * 3 + 1]
                    && by <= boxMax[b * 3 + 1]
                    && bz >= boxMin[b * 3 + 2]
                    && bz <= boxMax[b * 3 + 2]) {
                moved[b] = true;
            }
        }
    }

    private static double wrapRad(double a) {
        while (a >= Math.PI) {
            a -= Math.PI * 2.0;
        }
        while (a < -Math.PI) {
            a += Math.PI * 2.0;
        }
        return a;
    }

    static int drawDecor(
            Decor d,
            double ticks,
            double[] mv,
            float[] pj,
            double cx,
            double cy,
            double cz,
            Hitchless.FogSnap fog,
            int lightTex,
            float[] boxMin,
            float[] boxMax,
            int boxes,
            double fcx,
            double fcy,
            double fcz,
            boolean[] moved) {
        if (d == null || d.banners == 0 && d.books == 0) {
            return 0;
        }
        int drew = 0;
        try {
            final net.minecraft.client.world.ClientWorld w =
                    net.minecraft.client.Minecraft.getInstance().world;
            GB.clear();
            bn = 0;
            for (int i = 0; i < d.banners; i++) {
                final float[] f = d.bF;
                final int px = d.bPos[i * 3], py = d.bPos[i * 3 + 1], pz = d.bPos[i * 3 + 2];
                final double n = px * 7 + py * 9 + pz * 13 + f[i * 8 + 7] + ticks;
                final float rotX =
                        (float) ((-0.0125 + 0.01 * Math.cos(n * Math.PI * 0.02)) * Math.PI);
                final int floats =
                        BeBatch.bannerQuads(
                                BQ,
                                d.bStanding[i],
                                rotX,
                                f[i * 8],
                                f[i * 8 + 1],
                                (float) (px + 0.5 - cx),
                                (float) (py - cy) + f[i * 8 + 2],
                                (float) (pz + 0.5 - cz),
                                f[i * 8 + 3],
                                f[i * 8 + 4],
                                f[i * 8 + 5],
                                f[i * 8 + 6]);
                if (floats == 0 || GB.remaining() < floats / 10 * 32) {
                    continue;
                }
                batch(d.bTex[i], 7, false, 0, 0, true);
                for (int o = 0; o < floats; o += 10) {
                    vert(
                            mv,
                            BQ[o],
                            BQ[o + 1],
                            BQ[o + 2],
                            BQ[o + 3],
                            BQ[o + 4],
                            rgba(1, 1, 1, 1),
                            (int) BQ[o + 8],
                            (int) BQ[o + 9],
                            BQ[o + 5],
                            BQ[o + 6],
                            BQ[o + 7],
                            true);
                }
                hide(px + 0.5, py + 0.5, pz + 0.5, boxMin, boxMax, boxes, fcx, fcy, fcz, moved);
                hide(px + 0.5, py + 1.5, pz + 0.5, boxMin, boxMax, boxes, fcx, fcy, fcz, moved);
                drew++;
            }
            if (d.books > 0 && bookTex != 0) {
                if (bookModel == null) {
                    bookModel =
                            new net.minecraft.client.render.model.block.entity
                                    .EnchantingTableBookModel();
                    final java.util.List<?> parts =
                            ((net.minecraft.client.render.model.Model) bookModel).parts;
                    bookMesh = new float[parts.size()][];
                    for (int k = 0; k < parts.size(); k++) {
                        bookMesh[k] =
                                EntityEngine.mesh(
                                        (net.minecraft.client.render.model.ModelPart) parts.get(k));
                    }
                }
                final double P = d.td + Math.max(0.0, ticks);
                final int nt = (int) Math.floor(P);
                final float pt = (float) (P - nt);
                for (int i = 0; i < d.books; i++) {
                    final float[] f = d.kF;
                    final int px = d.kPos[i * 3], py = d.kPos[i * 3 + 1], pz = d.kPos[i * 3 + 2];
                    float tk = f[i * 10], page = f[i * 10 + 1], pagePrev = f[i * 10 + 2];
                    float spread = f[i * 10 + 5],
                            spreadPrev = f[i * 10 + 6],
                            rot = f[i * 10 + 7],
                            rotPrev = f[i * 10 + 8];
                    final double ddx = cx - (px + 0.5),
                            ddz = cz - (pz + 0.5),
                            ddy = cy - (py + 0.5);
                    final boolean near = ddx * ddx + ddy * ddy + ddz * ddz < 9.0;
                    for (int k = 0; k < nt && k < 200; k++) {
                        spreadPrev = spread;
                        rotPrev = rot;
                        pagePrev = page;
                        final double target = near ? Math.atan2(ddz, ddx) : rot + 0.02;
                        spread =
                                near
                                        ? Math.min(1.0F, spread + 0.1F)
                                        : Math.max(0.0F, spread - 0.1F);
                        rot = (float) (rot + wrapRad(target - rot) * 0.4);
                        tk++;
                    }
                    final float fT = tk + pt;
                    float f3 = pagePrev + (page - pagePrev) * pt + 0.25F,
                            f4 = pagePrev + (page - pagePrev) * pt + 0.75F;
                    f3 = (f3 - (float) Math.floor(f3)) * 1.6F - 0.3F;
                    f4 = (f4 - (float) Math.floor(f4)) * 1.6F - 0.3F;
                    f3 = Math.max(0.0F, Math.min(1.0F, f3));
                    f4 = Math.max(0.0F, Math.min(1.0F, f4));
                    final float sp = spreadPrev + (spread - spreadPrev) * pt;
                    final double r = rotPrev + wrapRad(rot - rotPrev) * pt;
                    ((net.minecraft.client.render.model.Model) bookModel)
                            .setAngles(fT, f3, f4, sp, 0.0F, 0.0625F, null);
                    final double ox = px + 0.5 - cx,
                            oy = py + 0.75 + 0.1 + Math.sin(fT * 0.1) * 0.01 - cy,
                            oz = pz + 0.5 - cz;
                    final double ya = -r, za = Math.toRadians(80.0);
                    final double cya = Math.cos(ya),
                            sya = Math.sin(ya),
                            cza = Math.cos(za),
                            sza = Math.sin(za);
                    final int light =
                            w == null
                                    ? 0xF000F0
                                    : w.getLightColor(
                                            new net.minecraft.util.math.BlockPos(px, py, pz), 0);
                    batch(bookTex, 7, false, 0, 0, true);
                    final java.util.List<?> parts =
                            ((net.minecraft.client.render.model.Model) bookModel).parts;
                    for (int k = 0; k < parts.size() && k < bookMesh.length; k++) {
                        final net.minecraft.client.render.model.ModelPart part =
                                (net.minecraft.client.render.model.ModelPart) parts.get(k);
                        final float[] m = bookMesh[k];
                        if (m == null
                                || part.invisible
                                || !part.visible
                                || GB.remaining() < m.length / 8 * 32) {
                            continue;
                        }
                        final float cx0 = (float) Math.cos(part.rotationX),
                                sx0 = (float) Math.sin(part.rotationX);
                        final float cy0 = (float) Math.cos(part.rotationY),
                                sy0 = (float) Math.sin(part.rotationY);
                        final float cz0 = (float) Math.cos(part.rotationZ),
                                sz0 = (float) Math.sin(part.rotationZ);
                        final float tx0 = part.translateX + part.pivotX * 0.0625F,
                                ty0 = part.translateY + part.pivotY * 0.0625F,
                                tz0 = part.translateZ + part.pivotZ * 0.0625F;
                        for (int v = 0; v < m.length; v += 8) {
                            double x = m[v] * 0.0625, y = m[v + 1] * 0.0625, z = m[v + 2] * 0.0625;
                            double nx = m[v + 5], ny = m[v + 6], nz = m[v + 7];
                            double y1 = cx0 * y - sx0 * z, z1 = sx0 * y + cx0 * z;
                            y = y1;
                            z = z1;
                            double ny1 = cx0 * ny - sx0 * nz, nz1 = sx0 * ny + cx0 * nz;
                            ny = ny1;
                            nz = nz1;
                            double x1 = cy0 * x + sy0 * z;
                            z1 = -sy0 * x + cy0 * z;
                            x = x1;
                            z = z1;
                            double nx1 = cy0 * nx + sy0 * nz;
                            nz1 = -sy0 * nx + cy0 * nz;
                            nx = nx1;
                            nz = nz1;
                            x1 = cz0 * x - sz0 * y;
                            y1 = sz0 * x + cz0 * y;
                            x = x1;
                            y = y1;
                            nx1 = cz0 * nx - sz0 * ny;
                            ny1 = sz0 * nx + cz0 * ny;
                            nx = nx1;
                            ny = ny1;
                            x += tx0;
                            y += ty0;
                            z += tz0;
                            x1 = cza * x - sza * y;
                            y1 = sza * x + cza * y;
                            x = x1;
                            y = y1;
                            nx1 = cza * nx - sza * ny;
                            ny1 = sza * nx + cza * ny;
                            nx = nx1;
                            ny = ny1;
                            x1 = cya * x + sya * z;
                            z1 = -sya * x + cya * z;
                            x = x1;
                            z = z1;
                            nx1 = cya * nx + sya * nz;
                            nz1 = -sya * nx + cya * nz;
                            nx = nx1;
                            nz = nz1;
                            vert(
                                    mv,
                                    ox + x,
                                    oy + y,
                                    oz + z,
                                    m[v + 3],
                                    m[v + 4],
                                    rgba(1, 1, 1, 1),
                                    light & 0xFFFF,
                                    light >>> 16,
                                    (float) nx,
                                    (float) ny,
                                    (float) nz,
                                    true);
                        }
                    }
                    hide(px + 0.5, py + 0.5, pz + 0.5, boxMin, boxMax, boxes, fcx, fcy, fcz, moved);
                    hide(px + 0.5, py + 1.0, pz + 0.5, boxMin, boxMax, boxes, fcx, fcy, fcz, moved);
                    drew++;
                }
            }
            close();
            if (drew > 0) {
                HitchShadow.geometry(
                        GB,
                        GB.position(),
                        bFirst,
                        bCount,
                        bTex,
                        bMode,
                        bBlend,
                        bSrc,
                        bDst,
                        bMask,
                        bn,
                        mv,
                        pj,
                        fog,
                        lightTex);
            }
            GB.clear();
        } catch (Throwable t) {
            GB.clear();
            bn = 0;
        }
        return drew;
    }

    private static volatile int fontTex, gs = 2, scrW, scrH, chatWpx = 320, chatHpx = 180;
    private static volatile float chatScale = 1.0F, chatOpacity = 1.0F;
    private static volatile boolean hudVisible, chatVisible, titleShowing, actionShowing;
    private static volatile int[] charW = new int[256], colors = new int[32];
    private static long fontAt;

    static void snapHud(net.minecraft.client.Minecraft mc) {
        try {
            final net.minecraft.client.options.GameOptions o = mc.options;
            scrW = mc.width;
            scrH = mc.height;
            int scale = 1;
            final int max = o.guiScale == 0 ? 1000 : o.guiScale;
            while (scale < max && mc.width / (scale + 1) >= 320 && mc.height / (scale + 1) >= 240) {
                scale++;
            }
            if (mc.isUnicode() && scale % 2 != 0 && scale != 1) {
                scale--;
            }
            gs = scale;
            chatScale = o.chatScale;
            chatOpacity = o.chatOpacity * 0.9F + 0.1F;
            chatWpx = net.minecraft.client.gui.chat.ChatGui.getWidth(o.chatWidth);
            chatHpx = net.minecraft.client.gui.chat.ChatGui.getHeight(o.unfocusedChatHeight);
            hudVisible = !o.hideGui && mc.screen == null;
            chatVisible = o.chatVisibility != null && o.chatVisibility.ordinal() == 0;
            final dev.apex.mixin.ShadowGuiAccessor g = (dev.apex.mixin.ShadowGuiAccessor) mc.gui;
            titleShowing = g.nyxel$titleTime() > 0;
            actionShowing = g.nyxel$overlayTimer() > 0;
            final long now = System.nanoTime();
            if (now - fontAt > 2_000_000_000L) {
                fontAt = now;
                final dev.apex.mixin.ShadowFontAccessor f =
                        (dev.apex.mixin.ShadowFontAccessor) mc.textRenderer;
                charW = f.nyxel$widths().clone();
                colors = f.nyxel$colors().clone();
                final net.minecraft.client.render.texture.Texture t =
                        mc.getTextureManager().get(f.nyxel$font());
                fontTex = t == null ? 0 : t.getGlId();
            }
        } catch (Throwable t) {
            hudVisible = false;
        }
    }

    static final float[] chatRect = new float[4], erase0 = new float[4], erase1 = new float[4];
    static float chatShift, keepR;
    private static final java.util.ArrayList<String> lines = new java.util.ArrayList<>();
    private static int newLines;

    private static int width(String s) {
        int w = 0;
        boolean bold = false;
        for (int i = 0; i < s.length(); i++) {
            final char ch = s.charAt(i);
            if (ch == '§' && i + 1 < s.length()) {
                final char c = Character.toLowerCase(s.charAt(++i));
                if (c == 'l') {
                    bold = true;
                } else if (c == 'r' || "0123456789abcdef".indexOf(c) >= 0) {
                    bold = false;
                }
                continue;
            }
            final int idx = ch < 256 ? ch : '?';
            w += charW[idx] + (bold ? 1 : 0);
        }
        return w;
    }

    private static void wrap(String text, int max, java.util.List<String> out) {
        String rest = text, carry = "";
        while (!rest.isEmpty()) {
            int cut = rest.length();
            while (cut > 1 && width(rest.substring(0, cut)) > max) {
                final int sp = rest.lastIndexOf(' ', cut - 1);
                cut = sp > 0 ? sp : cut - 1;
            }
            final String line = carry + rest.substring(0, cut);
            out.add(line);
            final int last = line.lastIndexOf('§');
            if (last >= 0 && last + 1 < line.length()) {
                carry = "§" + line.charAt(last + 1);
            }
            rest = rest.substring(cut).replaceFirst("^ ", "");
        }
    }

    static void prepareHud(long now) {
        chatShift = 0.0F;
        java.util.Arrays.fill(erase0, 0.0F);
        java.util.Arrays.fill(erase1, 0.0F);
        lines.clear();
        newLines = 0;
        if (!hudVisible || fontTex == 0) {
            return;
        }
        final float s = gs;
        if (chatVisible) {
            final java.util.List<String> msgs = new java.util.ArrayList<>();
            for (Object[] m : PacketTrack.CHAT) {
                msgs.add((String) m[0]);
            }
            for (String m : msgs) {
                wrap(m, (int) (chatWpx / chatScale), lines);
            }
            newLines = lines.size();
            if (newLines > 0) {
                chatRect[0] = 2.0F * s;
                chatRect[1] = 28.0F * s;
                chatRect[2] = (2.0F + (chatWpx + 4.0F) * chatScale) * s;
                chatRect[3] = (28.0F + chatHpx * chatScale) * s;
                chatShift = newLines * 9.0F * chatScale * s;
            }
        }
        if (PacketTrack.actionBar != null && actionShowing) {
            erase0[0] = 0.0F;
            erase0[1] = 58.0F * s;
            erase0[2] = scrW;
            erase0[3] = 74.0F * s;
        }
        if ((PacketTrack.title != null || PacketTrack.titleCleared) && titleShowing) {
            erase1[0] = 0.0F;
            erase1[1] = scrH / 2.0F - 30.0F * s;
            erase1[2] = scrW;
            erase1[3] = scrH / 2.0F + 46.0F * s;
            keepR = 9.0F * s;
        }
    }

    private static int progT, vaoT, vboT, uScreen;
    private static boolean textTried, textOk;
    private static final ByteBuffer TB =
            ByteBuffer.allocateDirect(1 << 19).order(ByteOrder.nativeOrder());

    private static MethodHandle h(String cls, String name, Class<?> ret, Class<?>... args)
            throws Exception {
        return MethodHandles.publicLookup()
                .findStatic(
                        Class.forName("org.lwjgl.opengl." + cls),
                        name,
                        MethodType.methodType(ret, args));
    }

    private static boolean textReady() {
        if (textTried) {
            return textOk;
        }
        textTried = true;
        try {
            final Class<?> V = void.class,
                    I = int.class,
                    J = long.class,
                    Z = boolean.class,
                    F = float.class,
                    S = CharSequence.class;
            final int vs = (int) GL20C.glCreateShader(0x8B31),
                    fs = (int) GL20C.glCreateShader(0x8B30);
            GL20C.glShaderSource(
                    vs,
                    (CharSequence)
                            ("#version 150\n"
                                    + "in vec2 aPos; in vec2 aUv; in vec4 aCol; uniform vec2 screen; out vec2 vUv; out vec4 vCol;\n"
                                    + "void main() { gl_Position = vec4(aPos.x / screen.x * 2.0 - 1.0, 1.0 - aPos.y / screen.y * 2.0, 0.0, 1.0); vUv = aUv; vCol = aCol; }\n"));
            GL20C.glShaderSource(
                    fs,
                    (CharSequence)
                            ("#version 150\n"
                                    + "uniform sampler2D font; uniform int solid; in vec2 vUv; in vec4 vCol; out vec4 o;\n"
                                    + "void main() { vec4 c = solid != 0 ? vCol : texture(font, vUv) * vCol; if (c.a < 0.004) discard; o = c; }\n"));
            GL20C.glCompileShader(vs);
            GL20C.glCompileShader(fs);
            progT = (int) GL20C.glCreateProgram();
            GL20C.glAttachShader(progT, vs);
            GL20C.glAttachShader(progT, fs);
            GL20C.glBindAttribLocation(progT, 0, (CharSequence) "aPos");
            GL20C.glBindAttribLocation(progT, 1, (CharSequence) "aUv");
            GL20C.glBindAttribLocation(progT, 2, (CharSequence) "aCol");
            GL20C.glLinkProgram(progT);
            if ((int) GL20C.glGetProgrami(progT, 0x8B82) == 0) {
                throw new IllegalStateException("text program did not link");
            }
            GL20C.glUseProgram(progT);
            GL20C.glUniform1i((int) GL20C.glGetUniformLocation(progT, (CharSequence) "font"), 0);
            uScreen = (int) GL20C.glGetUniformLocation(progT, (CharSequence) "screen");
            GL20C.glUseProgram(0);
            vaoT = (int) GL30C.glGenVertexArrays();
            vboT = (int) GL15C.glGenBuffers();
            GL30C.glBindVertexArray(vaoT);
            GL15C.glBindBuffer(0x8892, vboT);
            GL15C.glBufferData(0x8892, (long) TB.capacity(), 0x88E8);
            GL20C.glVertexAttribPointer(0, 2, 0x1406, false, 24, 0L);
            GL20C.glVertexAttribPointer(1, 2, 0x1406, false, 24, 8L);
            GL20C.glVertexAttribPointer(2, 4, 0x1401, true, 24, 16L);
            for (int a = 0; a < 3; a++) {
                GL20C.glEnableVertexAttribArray(a);
            }
            GL30C.glBindVertexArray(0);
            GL15C.glBindBuffer(0x8892, 0);
            textOk = true;
        } catch (Throwable t) {
            Apex.LOG.warn("Hitchless: HUD text off", t);
            textOk = false;
        }
        return textOk;
    }

    private static void tq(
            float x0,
            float y0,
            float x1,
            float y1,
            float u0,
            float v0,
            float u1,
            float v1,
            int col) {
        if (TB.remaining() < 6 * 24) {
            return;
        }
        final float[][] p = {
            {x0, y0, u0, v0},
            {x0, y1, u0, v1},
            {x1, y1, u1, v1},
            {x0, y0, u0, v0},
            {x1, y1, u1, v1},
            {x1, y0, u1, v0}
        };
        for (float[] q : p) {
            TB.putFloat(q[0]).putFloat(q[1]).putFloat(q[2]).putFloat(q[3]).putInt(col);
            TB.putInt(0);
        }
    }

    private static void text(
            String s, float x, float y, float k, int rgb, float alpha, boolean shadow) {
        for (int pass = shadow ? 0 : 1; pass < 2; pass++) {
            final float off = pass == 0 ? 1.0F : 0.0F;
            int col = pass == 0 ? (rgb & 0xFCFCFC) >> 2 : rgb;
            boolean bold = false;
            float cx = x;
            for (int i = 0; i < s.length(); i++) {
                final char ch = s.charAt(i);
                if (ch == '§' && i + 1 < s.length()) {
                    final char c = Character.toLowerCase(s.charAt(++i));
                    final int ci = "0123456789abcdef".indexOf(c);
                    if (ci >= 0) {
                        col = colors[ci + (pass == 0 ? 16 : 0)] & 0xFFFFFF;
                        bold = false;
                    } else if (c == 'l') {
                        bold = true;
                    } else if (c == 'r') {
                        col = pass == 0 ? (rgb & 0xFCFCFC) >> 2 : rgb;
                        bold = false;
                    }
                    continue;
                }
                final int idx = ch < 256 ? ch : '?';
                final int w = charW[idx];
                if (ch != ' ' && w > 0) {
                    final float u0 = (idx % 16) * 8 / 128.0F, v0 = (idx / 16) * 8 / 128.0F;
                    final float gw = w - 1.01F;
                    final float X0 = (cx + off) * k,
                            Y0 = (y + off) * k,
                            X1 = (cx + off + gw) * k,
                            Y1 = (y + off + 7.99F) * k;
                    final int c =
                            rgba(
                                    (col >> 16 & 255) / 255.0F,
                                    (col >> 8 & 255) / 255.0F,
                                    (col & 255) / 255.0F,
                                    alpha);
                    tq(X0, Y0, X1, Y1, u0, v0, u0 + gw / 128.0F, v0 + 7.99F / 128.0F, c);
                    if (bold) {
                        tq(
                                X0 + k,
                                Y0,
                                X1 + k,
                                Y1,
                                u0,
                                v0,
                                u0 + gw / 128.0F,
                                v0 + 7.99F / 128.0F,
                                c);
                    }
                }
                cx += w + (bold ? 1 : 0);
            }
        }
    }

    static void drawHud(long now) {
        if (!hudVisible || fontTex == 0 || !textReady()) {
            return;
        }
        final String bar = PacketTrack.actionBar,
                ti = PacketTrack.title,
                sub = PacketTrack.subtitle;
        if (newLines == 0 && bar == null && ti == null) {
            return;
        }
        try {
            TB.clear();
            final float g = gs, W = scrW / g, H = scrH / g;
            final int a = (int) (255.0F * chatOpacity);
            for (int i = 0; i < newLines; i++) {
                final float yb = H - 28.0F - i * 9.0F * chatScale;
                tq(
                        2.0F * g,
                        (yb - 9.0F * chatScale) * g,
                        (2.0F + (chatWpx + 4.0F) * chatScale) * g,
                        yb * g,
                        0,
                        0,
                        0,
                        0,
                        rgba(0, 0, 0, a / 2 / 255.0F));
            }
            final int solid = TB.position() / 24;
            for (int i = 0; i < newLines; i++) {
                final String line = lines.get(newLines - 1 - i);
                final float yb = H - 28.0F - i * 9.0F * chatScale;
                text(
                        line,
                        (2.0F) / chatScale,
                        (yb - 8.0F * chatScale) / chatScale,
                        g * chatScale,
                        0xFFFFFF,
                        a / 255.0F,
                        true);
            }
            if (bar != null) {
                final double t = (now - PacketTrack.actionBarAt) / 50_000_000.0;
                if (t < 60.0) {
                    final float al = (float) Math.min(1.0, (60.0 - t) / 20.0);
                    text(
                            bar,
                            W / 2.0F - width(bar) / 2.0F,
                            H - 68.0F - 4.0F,
                            g,
                            0xFFFFFF,
                            al,
                            false);
                }
            }
            if (ti != null) {
                final double t = (now - PacketTrack.titleAt) / 50_000_000.0;
                final int in = PacketTrack.titleIn,
                        stay = PacketTrack.titleStay,
                        out = PacketTrack.titleOut;
                if (t < in + stay + out) {
                    final float al =
                            (float)
                                    (t < in
                                            ? t / Math.max(1, in)
                                            : t > in + stay
                                                    ? (in + stay + out - t) / Math.max(1, out)
                                                    : 1.0);
                    if (al > 0.02F) {
                        text(
                                ti,
                                (W / 2.0F) / 4.0F - width(ti) / 2.0F,
                                (H / 2.0F) / 4.0F - 10.0F,
                                g * 4.0F,
                                0xFFFFFF,
                                al,
                                true);
                        if (sub != null) {
                            text(
                                    sub,
                                    (W / 2.0F) / 2.0F - width(sub) / 2.0F,
                                    (H / 2.0F) / 2.0F + 5.0F,
                                    g * 2.0F,
                                    0xFFFFFF,
                                    al,
                                    true);
                        }
                    }
                }
            }
            final int verts = TB.position() / 24;
            if (verts == 0) {
                return;
            }
            TB.flip();
            GL30C.glBindFramebuffer(0x8D40, Hitchless.raceTarget);
            GL11C.glViewport(0, 0, scrW, scrH);
            GL20C.glUseProgram(progT);
            GL20C.glUniform2f(uScreen, (float) scrW, (float) scrH);
            final int uSolid = (int) GL20C.glGetUniformLocation(progT, (CharSequence) "solid");
            GL30C.glBindVertexArray(vaoT);
            GL15C.glBindBuffer(0x8892, vboT);
            GL15C.glBufferSubData(0x8892, 0L, TB);
            TB.clear();
            GL11C.glDisable(0x0B71);
            GL11C.glEnable(0x0BE2);
            GL11C.glBlendFunc(0x0302, 0x0303);
            GL13C.glActiveTexture(0x84C0);
            GL11C.glBindTexture(0x0DE1, fontTex);
            if (solid > 0) {
                GL20C.glUniform1i(uSolid, 1);
                GL11C.glDrawArrays(4, 0, solid);
            }
            GL20C.glUniform1i(uSolid, 0);
            GL11C.glDrawArrays(4, solid, verts - solid);
            GL11C.glDisable(0x0BE2);
            GL11C.glBindTexture(0x0DE1, 0);
            GL15C.glBindBuffer(0x8892, 0);
            GL30C.glBindVertexArray(0);
            GL20C.glUseProgram(0);
        } catch (Throwable t) {
            textOk = false;
            Apex.LOG.warn("Hitchless: HUD text off after an error", t);
        }
    }
}
