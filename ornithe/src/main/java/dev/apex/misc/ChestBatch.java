package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.cull.BeLight;
import dev.apex.cull.CullEngine;
import dev.apex.cull.Cullable;
import java.nio.FloatBuffer;
import java.util.Calendar;
import net.minecraft.block.Block;
import net.minecraft.block.ChestBlock;
import net.minecraft.block.entity.BlockEntity;
import net.minecraft.block.entity.ChestBlockEntity;
import net.minecraft.block.entity.EnderChestBlockEntity;
import net.minecraft.client.render.block.entity.BlockEntityRenderDispatcher;
import net.minecraft.client.render.model.block.entity.ChestModel;
import net.minecraft.client.render.model.block.entity.LargeChestModel;
import net.minecraft.resource.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL15;

public final class ChestBatch {
    private ChestBatch() {}

    private static final int STRIDE = 10;
    private static final int TEX = 7;
    private static final float K = 0.0625F;

    private static Identifier[] ids;
    private static float[] baseS, lidS, lockS, baseD, lidD, lockD;
    private static boolean ready, xmas, failed, open;
    private static final float[][] out = new float[TEX][];
    private static final int[] count = new int[TEX];
    private static int queued;
    private static long digest;

    static long takeDigest() {
        final long h = digest;
        digest = 0L;
        return h;
    }

    private static java.nio.ByteBuffer bbuf =
            java.nio.ByteBuffer.allocateDirect((1 << 14) * 4)
                    .order(java.nio.ByteOrder.nativeOrder());
    private static FloatBuffer buf = bbuf.asFloatBuffer();

    private static int[][] pm;
    private static boolean plinthBad;

    private static float[] blocks(float[] src) {
        final float[] o = src.clone();
        for (int i = 0; i < o.length; i += 8) {
            o[i] *= K;
            o[i + 1] *= K;
            o[i + 2] *= K;
        }
        return o;
    }

    private static boolean plinth(
            int slot,
            boolean dbl,
            int k,
            float lid,
            float shiftX,
            float shiftZ,
            float tx,
            float ty,
            float tz,
            float lu,
            float lv) {
        if (plinthBad || !Legion.on() || Hitchless.layerPass()) {
            return false;
        }
        if (pm == null) {
            final int[][] m = {
                Legion.quadMesh(blocks(baseS)),
                Legion.quadMesh(blocks(lidS)),
                Legion.quadMesh(blocks(lockS)),
                Legion.quadMesh(blocks(baseD)),
                Legion.quadMesh(blocks(lidD)),
                Legion.quadMesh(blocks(lockD))
            };
            for (int[] g : m) {
                if (g == null || g.length == 0) {
                    plinthBad = true;
                    return false;
                }
            }
            pm = m;
        }
        final int o = dbl ? 3 : 0;
        final float lockPx = slot == 6 ? 8.0F : dbl ? 16.0F : 8.0F;
        BlockEntityRenderDispatcher.INSTANCE.textureManager.bind(ids[slot]);
        LegionState.lightmap(33985, lu, lv);
        GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.pushMatrix();
        GlStateManager.translated(tx, ty, tz);
        GlStateManager.scalef(1.0F, -1.0F, -1.0F);
        GlStateManager.translated(shiftX + 0.5F, 0.5, shiftZ + 0.5F);
        GlStateManager.rotatef(k, 0.0F, 1.0F, 0.0F);
        GlStateManager.translated(-0.5, -0.5, -0.5);
        boolean ok;
        GlStateManager.pushMatrix();
        GlStateManager.translated(K, 6.0F * K, K);
        ok = Legion.meshQueue(pm[o], -1);
        GlStateManager.popMatrix();
        if (ok) {
            GlStateManager.pushMatrix();
            GlStateManager.translated(K, 7.0F * K, 15.0F * K);
            GlStateManager.rotatef((float) Math.toDegrees(lid), 1.0F, 0.0F, 0.0F);
            ok = Legion.meshQueue(pm[o + 1], -1);
            GlStateManager.popMatrix();
        }
        if (ok) {
            GlStateManager.pushMatrix();
            GlStateManager.translated(lockPx * K, 7.0F * K, 15.0F * K);
            GlStateManager.rotatef((float) Math.toDegrees(lid), 1.0F, 0.0F, 0.0F);
            ok = Legion.meshQueue(pm[o + 2], -1);
            GlStateManager.popMatrix();
        }
        GlStateManager.popMatrix();
        return ok;
    }

    private static void init() {
        Calendar c = Calendar.getInstance();
        xmas = c.get(2) + 1 == 12 && c.get(5) >= 24 && c.get(5) <= 26;
        ids =
                new Identifier[] {
                    new Identifier("textures/entity/chest/normal.png"),
                    new Identifier("textures/entity/chest/normal_double.png"),
                    new Identifier("textures/entity/chest/trapped.png"),
                    new Identifier("textures/entity/chest/trapped_double.png"),
                    new Identifier("textures/entity/chest/christmas.png"),
                    new Identifier("textures/entity/chest/christmas_double.png"),
                    new Identifier("textures/entity/chest/ender.png")
                };
        ChestModel s = new ChestModel();
        ChestModel d = new LargeChestModel();
        baseS = EntityEngine.mesh(s.base);
        lidS = EntityEngine.mesh(s.lid);
        lockS = EntityEngine.mesh(s.lock);
        baseD = EntityEngine.mesh(d.base);
        lidD = EntityEngine.mesh(d.lid);
        lockD = EntityEngine.mesh(d.lock);
        if (baseS == null
                || lidS == null
                || lockS == null
                || baseD == null
                || lidD == null
                || lockD == null) {
            throw new IllegalStateException("chest model is not made of quads");
        }
        for (int i = 0; i < TEX; i++) {
            out[i] = new float[(72 * STRIDE) * 64];
        }
        ready = true;
    }

    static final int SNAP_MAX = 64;
    static int snapN;
    static final int[] snapPos = new int[SNAP_MAX * 3],
            snapSlot = new int[SNAP_MAX],
            snapViewers = new int[SNAP_MAX];
    static final float[] snapF = new float[SNAP_MAX * 8];
    static final boolean[] snapDbl = new boolean[SNAP_MAX];

    static Identifier chestTexture(int slot) {
        return ids == null ? null : ids[slot];
    }

    static int chestQuads(
            float[] o,
            boolean dbl,
            float lid,
            float cy,
            float sy,
            float shiftX,
            float shiftZ,
            float tx,
            float ty,
            float tz,
            float lu,
            float lv) {
        if (!ready) {
            return 0;
        }
        final float[] base = dbl ? baseD : baseS,
                lidM = dbl ? lidD : lidS,
                lock = dbl ? lockD : lockS;
        final float lockPx = dbl ? 16.0F : 8.0F;
        int at =
                emit(
                        o, 0, base, 1.0F, 6.0F, 1.0F, 0.0F, cy, sy, shiftX, shiftZ, tx, ty, tz, lu,
                        lv);
        at = emit(o, at, lidM, 1.0F, 7.0F, 15.0F, lid, cy, sy, shiftX, shiftZ, tx, ty, tz, lu, lv);
        at =
                emit(
                        o, at, lock, lockPx, 7.0F, 15.0F, lid, cy, sy, shiftX, shiftZ, tx, ty, tz,
                        lu, lv);
        return at;
    }

    public static void begin() {
        open = (!failed);
        queued = 0;
        if (!Hitchless.layerPass()) {
            snapN = 0;
        }
        for (int i = 0; i < TEX; i++) {
            count[i] = 0;
        }
    }

    public static boolean enqueue(
            BlockEntity te, float pt, World world, double camX, double camY, double camZ) {
        if (!open || !(te instanceof ChestBlockEntity || te instanceof EnderChestBlockEntity)) {
            return false;
        }
        try {
            return te instanceof ChestBlockEntity
                    ? add((ChestBlockEntity) te, pt, world, camX, camY, camZ)
                    : addEnder((EnderChestBlockEntity) te, pt, world, camX, camY, camZ);
        } catch (Throwable t) {
            failed = true;
            open = false;
            System.err.println("[Apex] Chest batching switched off: " + t);
            return false;
        }
    }

    private static int lightOf(BlockEntity c, World world, BlockPos pos) {
        if (c instanceof BeLight) {
            final BeLight bl = (BeLight) c;
            final int now = dev.apex.Apex.tick;
            final int stamp = bl.apex$lightStamp();
            if (stamp >= 0 && now >= stamp && now - stamp < 4) {
                return bl.apex$lightValue();
            }
            final int light = world.getLightColor(pos, 0);
            bl.apex$setLight(now, light);
            return light;
        }
        return world.getLightColor(pos, 0);
    }

    private static int angle(int meta) {
        return meta == 2 ? 180 : meta == 4 ? 90 : meta == 5 ? -90 : 0;
    }

    private static float lidAngle(float h) {
        h = 1.0F - h;
        h = 1.0F - h * h * h;
        return -(h * (float) Math.PI / 2.0F);
    }

    private static void queue(
            int slot,
            float[] base,
            float[] lidM,
            float[] lock,
            float lockPx,
            float lid,
            float cy,
            float sy,
            float shiftX,
            float shiftZ,
            float tx,
            float ty,
            float tz,
            float lu,
            float lv) {
        float[] arr = out[slot];
        int at = count[slot];
        if (at + 72 * STRIDE > arr.length) {
            arr = java.util.Arrays.copyOf(arr, Math.max(arr.length * 2, at + 72 * STRIDE));
            out[slot] = arr;
        }
        at =
                emit(
                        arr, at, base, 1.0F, 6.0F, 1.0F, 0.0F, cy, sy, shiftX, shiftZ, tx, ty, tz,
                        lu, lv);
        at =
                emit(
                        arr, at, lidM, 1.0F, 7.0F, 15.0F, lid, cy, sy, shiftX, shiftZ, tx, ty, tz,
                        lu, lv);
        at =
                emit(
                        arr, at, lock, lockPx, 7.0F, 15.0F, lid, cy, sy, shiftX, shiftZ, tx, ty, tz,
                        lu, lv);
        count[slot] = at;
        queued++;
    }

    private static boolean add(
            ChestBlockEntity c, float pt, World world, double camX, double camY, double camZ) {
        if (!ready) {
            init();
        }
        if (!c.hasWorld()) {
            return false;
        }
        final BlockPos pos = c.getPos();
        final double d = pos.getX() - BlockEntityRenderDispatcher.offsetX,
                e = pos.getY() - BlockEntityRenderDispatcher.offsetY,
                f = pos.getZ() - BlockEntityRenderDispatcher.offsetZ;
        if (CullEngine.I.isActive() && ((Cullable) (Object) c).apex$isCulled()) {
            return true;
        }
        final double dx = pos.getX() + 0.5 - camX,
                dy = pos.getY() + 0.5 - camY,
                dz = pos.getZ() + 0.5 - camZ;
        if (dx * dx + dy * dy + dz * dz >= c.getSquaredViewDistance()) {
            return true;
        }

        Block block = c.getBlock();
        int meta = c.getBlockMetadata();
        if (block instanceof ChestBlock && meta == 0) {
            ((ChestBlock) block).updateState(c.getWorld(), pos, c.getWorld().getBlockState(pos));
            meta = c.getBlockMetadata();
        }
        c.updateShape();
        if (c.northNeighbor != null || c.westNeighbor != null) {
            return true;
        }
        final boolean dbl = c.eastNeighbor != null || c.southNeighbor != null;

        final int light = lightOf(c, world, pos);
        final float lu = light % 65536, lv = light / 65536;

        final int k = angle(meta);
        float shiftX = 0.0F, shiftZ = 0.0F;
        if (meta == 2 && c.eastNeighbor != null) shiftX = 1.0F;
        if (meta == 5 && c.southNeighbor != null) shiftZ = -1.0F;

        float h = c.lastAnimationProgress + (c.animationProgress - c.lastAnimationProgress) * pt;
        if (c.northNeighbor != null) {
            float l =
                    c.northNeighbor.lastAnimationProgress
                            + (c.northNeighbor.animationProgress
                                            - c.northNeighbor.lastAnimationProgress)
                                    * pt;
            if (l > h) h = l;
        }
        if (c.westNeighbor != null) {
            float l =
                    c.westNeighbor.lastAnimationProgress
                            + (c.westNeighbor.animationProgress
                                            - c.westNeighbor.lastAnimationProgress)
                                    * pt;
            if (l > h) h = l;
        }
        final float lid = lidAngle(h);

        final int type = xmas ? 2 : (c.getChestType() == 1 ? 1 : 0);
        final int slot = (type == 2 ? 4 : type == 1 ? 2 : 0) + (dbl ? 1 : 0);

        final float rad = k * (float) (Math.PI / 180.0);
        final float cy = (float) Math.cos(rad), sy = (float) Math.sin(rad);

        if (snapN < SNAP_MAX && !Hitchless.layerPass()) {
            final int q = snapN++;
            snapPos[q * 3] = pos.getX();
            snapPos[q * 3 + 1] = pos.getY();
            snapPos[q * 3 + 2] = pos.getZ();
            snapSlot[q] = slot;
            snapDbl[q] = dbl;
            snapViewers[q] = c.viewerCount;
            float pr = c.animationProgress, lp = c.lastAnimationProgress;
            if (c.northNeighbor != null && c.northNeighbor.animationProgress > pr) {
                pr = c.northNeighbor.animationProgress;
                lp = c.northNeighbor.lastAnimationProgress;
            }
            if (c.westNeighbor != null && c.westNeighbor.animationProgress > pr) {
                pr = c.westNeighbor.animationProgress;
                lp = c.westNeighbor.lastAnimationProgress;
            }
            snapF[q * 8] = cy;
            snapF[q * 8 + 1] = sy;
            snapF[q * 8 + 2] = shiftX;
            snapF[q * 8 + 3] = shiftZ;
            snapF[q * 8 + 4] = lu;
            snapF[q * 8 + 5] = lv;
            snapF[q * 8 + 6] = pr;
            snapF[q * 8 + 7] = lp;
        }
        final float tx = (float) d, ty = (float) e + 1.0F, tz = (float) f + 1.0F;
        if (plinth(slot, dbl, k, lid, shiftX, shiftZ, tx, ty, tz, lu, lv)) {
            return true;
        }
        queue(
                slot,
                dbl ? baseD : baseS,
                dbl ? lidD : lidS,
                dbl ? lockD : lockS,
                dbl ? 16.0F : 8.0F,
                lid,
                cy,
                sy,
                shiftX,
                shiftZ,
                tx,
                ty,
                tz,
                lu,
                lv);
        return true;
    }

    private static boolean addEnder(
            EnderChestBlockEntity c, float pt, World world, double camX, double camY, double camZ) {
        if (!ready) {
            init();
        }
        if (!c.hasWorld()) {
            return false;
        }
        final BlockPos pos = c.getPos();
        final double d = pos.getX() - BlockEntityRenderDispatcher.offsetX,
                e = pos.getY() - BlockEntityRenderDispatcher.offsetY,
                f = pos.getZ() - BlockEntityRenderDispatcher.offsetZ;
        if (CullEngine.I.isActive() && ((Cullable) (Object) c).apex$isCulled()) {
            return true;
        }
        final double dx = pos.getX() + 0.5 - camX,
                dy = pos.getY() + 0.5 - camY,
                dz = pos.getZ() + 0.5 - camZ;
        if (dx * dx + dy * dy + dz * dz >= c.getSquaredViewDistance()) {
            return true;
        }
        final int meta = c.getBlockMetadata();
        final int light = lightOf(c, world, pos);
        final float lu = light % 65536, lv = light / 65536;
        final int k = angle(meta);
        float h = c.lastAnimationProgress + (c.animationProgress - c.lastAnimationProgress) * pt;
        final float lid = lidAngle(h);
        final float rad = k * (float) (Math.PI / 180.0);
        final float cy = (float) Math.cos(rad), sy = (float) Math.sin(rad);
        final int slot = 6;
        final float tx = (float) d, ty = (float) e + 1.0F, tz = (float) f + 1.0F;
        if (plinth(slot, false, k, lid, 0.0F, 0.0F, tx, ty, tz, lu, lv)) {
            return true;
        }
        queue(slot, baseS, lidS, lockS, 8.0F, lid, cy, sy, 0.0F, 0.0F, tx, ty, tz, lu, lv);
        return true;
    }

    private static int emit(
            float[] o,
            int at,
            float[] src,
            float px,
            float py,
            float pz,
            float rx,
            float cy,
            float sy,
            float shiftX,
            float shiftZ,
            float tx,
            float ty,
            float tz,
            float lu,
            float lv) {
        final float cx = (float) Math.cos(rx), sx = (float) Math.sin(rx);
        final int n = src.length / 8;
        for (int i = 0; i < n; i++) {
            final int s = i * 8;
            float x = src[s] * K, y = src[s + 1] * K, z = src[s + 2] * K;
            float nx = src[s + 5], ny = src[s + 6], nz = src[s + 7];
            float y1 = cx * y - sx * z, z1 = sx * y + cx * z;
            float ny1 = cx * ny - sx * nz, nz1 = sx * ny + cx * nz;
            x += px * K;
            y = y1 + py * K;
            z = z1 + pz * K;
            ny = ny1;
            nz = nz1;
            x -= 0.5F;
            y -= 0.5F;
            z -= 0.5F;
            float x2 = cy * x + sy * z, z2 = -sy * x + cy * z;
            float nx2 = cy * nx + sy * nz, nz2 = -sy * nx + cy * nz;
            x = x2 + shiftX + 0.5F;
            y = y + 0.5F;
            z = z2 + shiftZ + 0.5F;
            o[at] = tx + x;
            o[at + 1] = ty - y;
            o[at + 2] = tz - z;
            o[at + 3] = src[s + 3];
            o[at + 4] = src[s + 4];
            o[at + 5] = nx2;
            o[at + 6] = -ny;
            o[at + 7] = -nz2;
            o[at + 8] = lu;
            o[at + 9] = lv;
            at += STRIDE;
        }
        return at;
    }

    public static void flush() {
        if (!open || queued == 0) {
            return;
        }

        open = false;
        final int prevBuffer = Bindings.arrayBuffer();
        final int prevClient = Bindings.clientTexture();
        try {
            final net.minecraft.client.render.texture.TextureManager tm =
                    BlockEntityRenderDispatcher.INSTANCE.textureManager;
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
            final int[] first = new int[TEX];
            for (int t = 0; t < TEX; t++) {
                first[t] = total / STRIDE;
                total += count[t];
            }
            long h = digest * 31L + total;
            for (int t = 0; t < TEX; t++) {
                final float[] d = out[t];
                for (int k = 0, e = count[t]; k < e; k++) {
                    h = h * 31L + Float.floatToRawIntBits(d[k]);
                }
            }
            digest = h;
            boolean shared = false;
            if (total > 0) {
                if (buf.capacity() < total) {
                    bbuf =
                            java.nio.ByteBuffer.allocateDirect((total + (total >> 1)) * 4)
                                    .order(java.nio.ByteOrder.nativeOrder());
                    buf = bbuf.asFloatBuffer();
                }
                buf.clear();
                for (int t = 0; t < TEX; t++) {
                    if (count[t] > 0) {
                        buf.put(out[t], 0, count[t]);
                    }
                }
                final int vbo = StreamVbo.begin(bbuf, total * 4, STRIDE * 4);
                if (vbo >= 0) {
                    ArrayDraw.on(vbo, STRIDE * 4);
                    shared = true;
                }
            }
            for (int t = 0; t < TEX; t++) {
                final int floats = count[t];
                if (floats == 0) {
                    continue;
                }
                tm.bind(ids[t]);
                if (shared) {
                    GL11.glDrawArrays(GL11.GL_QUADS, first[t], floats / STRIDE);
                    count[t] = 0;
                    continue;
                }
                if (buf.capacity() < floats) {
                    bbuf =
                            java.nio.ByteBuffer.allocateDirect((floats + (floats >> 1)) * 4)
                                    .order(java.nio.ByteOrder.nativeOrder());
                    buf = bbuf.asFloatBuffer();
                }
                buf.clear();
                buf.put(out[t], 0, floats);
                final int bytes = STRIDE * 4;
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
                GL11.glDrawArrays(GL11.GL_QUADS, 0, floats / STRIDE);
                if (vbo >= 0) {
                    StreamVbo.end();
                }
                GL11.glDisableClientState(32888);
                GL13.glClientActiveTexture(33984);
                GL11.glDisableClientState(32885);
                GL11.glDisableClientState(32888);
                GL11.glDisableClientState(32884);
                count[t] = 0;
            }
            GlStateManager.disableRescaleNormal();
        } catch (Throwable t) {
            failed = true;
            System.err.println("[Apex] Chest batching switched off: " + t);
        } finally {
            ArrayDraw.off();
            GL13.glClientActiveTexture(prevClient);
            if (prevBuffer != 0) {
                GL15.glBindBuffer(34962, prevBuffer);
            }
            queued = 0;
        }
    }

    public static void end() {
        if (queued != 0) {
            failed = true;
            open = false;
            queued = 0;
            System.err.println("[Apex] Chest batching switched off: flush point not reached");
        }
    }
}
