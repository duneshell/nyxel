package dev.apex.misc;

import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.living.ArmorStandEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.math.Rotation;

public final class Tableau {
    private Tableau() {}

    public interface Holder {
        Object apex$tableau();

        void apex$setTableau(Object o);
    }

    static final class Rec {
        final StillCache.E entry = StillCache.newWhole();
        final Object[] tag = new Object[5];
        final int[] tagHash = new int[5];
        Legion.Cached lg, lgFirst;
        boolean ench, lookEnch;
        int lookTick = Integer.MIN_VALUE;
        long lookVal;
        long lookBase, lookBaseVal;
        float lgYaw = Float.NaN, capYaw = Float.NaN, listYaw = Float.NaN;
        long lgLook, lgUntil;
        int lgBlocked;
        String capKind = "";
        long strictAt;
        boolean strict, posedReady, wantPose, player;
        float expH, expI, expJ, expG, expB, expAmt, expPt, babyMul = 1.0F;
        float expPrev, expSw, itemBob, itemBob0, itemSpin, itemYaw, itemY, scaleCap;
        boolean itemHave;
        Legion.Cached itemChecked;
        int rigidFail;
        long rigidOff;
        boolean spdZero, posZero;
        float expX, expY, capX, capY;
        int expTime;
        float capB, capF;
        double limb;
        int lastTime = Integer.MIN_VALUE;
        final Legion.Pose pose = new Legion.Pose();
        Legion.Cached shLg, shFirst;
        HitchShadow.Extras shExtras;
        final HitchShadow.Extras[] shRing = new HitchShadow.Extras[32];
        int shRingN;
        boolean shCap, shPosed;
        float shCapB, shCapF;
        long shAt;
        float liveLu = Float.NaN, liveLv;
        long shLook, shLookNext;
        boolean capSneak;
    }

    public static final int CAPTURE = 3;
    public static boolean capturing;
    public static boolean shadowCapturing;
    public static int capMiss;
    private static String capRej = "";
    private static int capN0;
    private static final float[] capInv = new float[12], orig = new float[12];
    private static final java.nio.FloatBuffer mvb = org.lwjgl.BufferUtils.createFloatBuffer(16);
    private static long stLast;
    private static int statFrame = -1;

    private static void stats() {
        final int fr = PlayerLod.frame();
        if (fr == statFrame) {
            return;
        }
        statFrame = fr;
        final long now = System.nanoTime();
        if (now - stLast > 10_000_000_000L) {
            capWhy = null;
            stLast = now;
        }
    }

    private static void turn(float[] m, float deg) {
        final double a = Math.toRadians(deg);
        final float c = (float) Math.cos(a), s = (float) Math.sin(a);
        final float x0 = m[0], y0 = m[1], z0 = m[2], x2 = m[6], y2 = m[7], z2 = m[8];
        m[0] = c * x0 - s * x2;
        m[1] = c * y0 - s * y2;
        m[2] = c * z0 - s * z2;
        m[6] = s * x0 + c * x2;
        m[7] = s * y0 + c * y2;
        m[8] = s * z0 + c * z2;
    }

    private static double yShift;
    private static float scaleRatio = 1.0F, pivotY;
    public static Object laneNone;

    private static void origin(double x, double y, double z, float[] o) {
        MatrixMirror.modelview(mvb);
        final float fx = (float) x, fy = (float) y, fz = (float) z;
        for (int r = 0; r < 3; r++) {
            final float a = mvb.get(r), b = mvb.get(4 + r), c = mvb.get(8 + r);
            o[r] = a;
            o[3 + r] = b;
            o[6 + r] = c;
            o[9 + r] = a * fx + b * fy + c * fz + mvb.get(12 + r);
        }
        mvb.clear();
    }

    private static boolean invert(float[] m, float[] o) {
        final float a = m[0],
                b = m[3],
                c = m[6],
                d = m[1],
                e = m[4],
                f = m[7],
                g = m[2],
                h = m[5],
                i = m[8];
        final float A = e * i - f * h, B = -(d * i - f * g), C = d * h - e * g;
        final float det = a * A + b * B + c * C;
        if (Math.abs(det) < 1.0e-12F) {
            return false;
        }
        final float s = 1.0F / det;
        final float r00 = A * s, r01 = -(b * i - c * h) * s, r02 = (b * f - c * e) * s;
        final float r10 = B * s, r11 = (a * i - c * g) * s, r12 = -(a * f - c * d) * s;
        final float r20 = C * s, r21 = -(a * h - b * g) * s, r22 = (a * e - b * d) * s;
        o[0] = r00;
        o[1] = r10;
        o[2] = r20;
        o[3] = r01;
        o[4] = r11;
        o[5] = r21;
        o[6] = r02;
        o[7] = r12;
        o[8] = r22;
        o[9] = -(r00 * m[9] + r01 * m[10] + r02 * m[11]);
        o[10] = -(r10 * m[9] + r11 * m[10] + r12 * m[11]);
        o[11] = -(r20 * m[9] + r21 * m[10] + r22 * m[11]);
        return true;
    }

    private static int instanced(
            Object e,
            Rec r,
            long look,
            double x,
            double y,
            double z,
            Legion.Pose pose,
            boolean hurt,
            float yaw) {
        if (!Legion.on() || StreamVbo.compileDepth > 0) {
            return -1;
        }
        if (e instanceof net.minecraft.entity.Entity
                && ((net.minecraft.entity.Entity) e).isOnFire()) {
            look = mix(look, 0xF17EL);
        }
        final int frame = PlayerLod.frame();
        if (r.lgLook != look) {
            r.lgLook = look;
            r.lg = null;
            r.lgFirst = null;
        }
        if (frame < r.lgBlocked) {
            return -1;
        }
        final long now = System.nanoTime();
        stats();
        if (r.lg != null && now < r.lgUntil) {
            origin(x, y + yShift, z, orig);
            yShift = 0.0;
            final boolean turned = !Float.isNaN(yaw) && !Float.isNaN(r.lgYaw) && yaw != r.lgYaw;
            if (turned) {
                turn(orig, r.lgYaw - yaw);
            }
            if (scaleRatio != 1.0F) {
                final float k = scaleRatio, q = (1.0F - k) * pivotY;
                orig[9] += q * orig[3];
                orig[10] += q * orig[4];
                orig[11] += q * orig[5];
                for (int i = 0; i < 9; i++) {
                    orig[i] *= k;
                }
                scaleRatio = 1.0F;
            }
            final boolean posedNow = pose != null && r.posedReady;
            if (pose != null && !posedNow) {
                r.lg = null;
                return NONE;
            }
            if (posedNow
                    ? Legion.requeuePosed(r.lg, orig, LegionState.lu, LegionState.lv, now, pose)
                    : Legion.requeue(r.lg, orig, LegionState.lu, LegionState.lv, now)) {
                return REPLAYED;
            }
            r.lg = null;
            return NONE;
        }
        r.lg = null;
        if (hurt || r.lgFirst != null && now - r.lgFirst.t < 400_000_000L) {
            return NONE;
        }
        r.wantPose = pose != null;
        r.posedReady = false;
        r.capYaw = yaw;
        Legion.attach = 0;
        origin(x, y, z, orig);
        if (!invert(orig, capInv)) {
            return NONE;
        }
        capN0 = Legion.queued();
        capMiss = 0;
        capRej = Legion.rejState();
        r.capKind =
                e.getClass().getSimpleName()
                        + (e instanceof net.minecraft.entity.Entity
                                        && ((net.minecraft.entity.Entity) e).isInvisible()
                                ? " invisible"
                                : "")
                        + (e instanceof ArmorStandEntity ? hologramWhy((ArmorStandEntity) e) : "");
        capturing = true;
        current = r;
        return CAPTURE;
    }

    public static void leak(net.minecraft.entity.Entity e) {
        if (capturing) {
            abortCapture();
        }
    }

    public static void abortCapture() {
        Legion.attach = 0;
        current = null;
        capturing = false;
        shadowCapturing = false;
    }

    public static volatile String capWhy;

    public static void finishCapture() {
        Legion.attach = 0;
        final Rec r = current;
        current = null;
        final boolean was = capturing;
        capturing = false;
        shadowCapturing = false;
        if (r == null || !r.shCap) {
            HitchShadow.extrasEnd();
        }
        if (r == null || !was) {
            return;
        }
        final Legion.Cached c = capMiss == 0 ? Legion.capture(capN0, capInv) : null;
        if (r.shCap) {
            r.shCap = false;
            r.shAt = System.nanoTime();
            if (c != null && shadowCheck(r, c)) {
                if (c.glint && r.shFirst != null && c.sameShape(r.shFirst)) {
                    c.measure(r.shFirst);
                    r.shFirst = null;
                } else if (c.glint) {
                    r.shFirst = c;
                }
                r.shLg = c;
                r.shPosed = true;
                r.shLook = r.shLookNext;
                r.shExtras = HitchShadow.extrasTake();
                if (r.shExtras != null) {
                    r.shExtras.t = System.nanoTime();
                    r.shExtras.capB = r.shCapB;
                    r.shRing[r.shRingN++ & 31] = r.shExtras;
                }
            }
            HitchShadow.extrasEnd();
            return;
        }
        if (c != null && c.glint && (r.lgFirst == null || !c.sameShape(r.lgFirst))) {
            r.lgFirst = c;
        } else if (c != null) {
            if (c.glint) {
                c.measure(r.lgFirst);
            }
            r.lgFirst = null;
            r.lg = c;
            r.lgYaw = r.capYaw;
            r.lgUntil =
                    System.nanoTime()
                            + 8_000_000_000L
                            + ((System.identityHashCode(r) & 0xFFL) * 15_600_000L);
            if (r.wantPose) {
                checkPose(r, c);
            }
        } else {
            r.lg = null;
            r.lgFirst = null;
            if (capWhy == null) {
                capWhy =
                        (capMiss == 0
                                        ? "empty capture, nothing queued"
                                        : "capture drawn another way " + capMiss + "x")
                                + " ["
                                + r.capKind
                                + " rejects before "
                                + capRej
                                + " after "
                                + Legion.rejState()
                                + "]";
            }
            r.lgBlocked = PlayerLod.frame() + 3000;
        }
    }

    public static int beginPlayer(
            net.minecraft.entity.living.player.PlayerEntity e,
            double x,
            double y,
            double z,
            float pt) {
        if (inside || capturing) {
            return NONE;
        }
        try {
            final Rec r = held(e);
            r.player = true;
            final boolean posed = !strict(r);
            final boolean sneak = e.isSneaking();
            int useItem = 0;
            if (e.isUsingItem()) {
                final net.minecraft.item.ItemStack held = e.getStackInHand();
                useItem =
                        held != null && held.getUseAction() == net.minecraft.item.UseAction.BLOCK
                                ? 3
                                : -1;
            }
            if (e.deathTime != 0
                    || e.isInvisible()
                    || e.isSpectator()
                    || e.hasVehicle()
                    || useItem < 0
                    || e.isSleeping()
                    || !posed && (sneak || useItem != 0)
                    || sneak && capeShown(e)
                    || e
                                    instanceof
                                    net.minecraft.client.entity.living.player
                                            .LocalClientPlayerEntity
                            && (sneak
                                    || useItem != 0
                                    || e.handSwinging
                                    || e.handSwingProgress != 0.0F
                                    || e.lastHandSwingProgress != 0.0F)) {
                forget(r);
                return shadowOrSkip(e, r, x, y, z, pt, 1.0F, true);
            }
            final boolean hurt = e.hurtTime != 0;
            final boolean moving = e.handSwingAmount != 0.0F || e.prevHandSwingAmount != 0.0F;
            if (!posed && !stillRecordExact()) {
                forget(r);
                return shadowOrSkip(e, r, x, y, z, pt, 1.0F, true);
            } else if (posed && moving && capeShown(e)) {
                forget(r);
                return shadowOrSkip(e, r, x, y, z, pt, 1.0F, true);
            }
            final long look = playerLook(e, r, posed);
            Legion.Pose pose = null;
            if (posed) {
                pose =
                        livingPose(
                                e,
                                r,
                                pt,
                                useItem == 3 ? 3 : e.getStackInHand() != null ? 1 : 0,
                                swingOf(e, pt),
                                1.0F);
                if (pose == null) {
                    return NONE;
                }
                pose.overlay = hurt ? 0.3F : 0.0F;
                pose.sneak = sneak;
                pose.aim = false;
            }
            if (posed
                    && r.lg != null
                    && r.posedReady
                    && r.lgLook == look
                    && ReplayGame.skip(e, x, y, z)) {
                r.liveLu = LegionState.lu;
                r.liveLv = LegionState.lv;
                return REPLAYED;
            }
            yShift = posed ? (sneak ? -0.125 : 0.0) - (r.capSneak ? -0.125 : 0.0) : 0.0;
            final int inst = instanced(e, r, look, x, y, z, pose, hurt, Float.NaN);
            yShift = 0.0;
            if (inst == CAPTURE) {
                r.capSneak = sneak;
            }
            if (inst == REPLAYED) {
                r.liveLu = LegionState.lu;
                r.liveLv = LegionState.lv;
            }
            if (inst < 0 || inst == NONE) {
                return shadowOrSkip(e, r, x, y, z, pt, 1.0F, true);
            }
            return inst;
        } catch (ClassCastException notHeld) {
            return NONE;
        }
    }

    public static boolean lane(
            net.minecraft.client.render.entity.EntityRenderDispatcher disp,
            net.minecraft.entity.Entity entity,
            float f,
            double camX,
            double camY,
            double camZ) {
        if ((entity instanceof ArmorStandEntity)
                && !inside
                && !capturing
                && hologram(entity)
                && disp.textureManager != null
                && !disp.shouldRenderHitboxes()
                && !((dev.apex.mixin.DispatcherSolidAccessor) (Object) disp).apex$solid()) {
            final net.minecraft.client.render.entity.EntityRenderer<net.minecraft.entity.Entity>
                    hr = disp.getRenderer(entity);
            if (hr instanceof net.minecraft.client.render.entity.LivingEntityRenderer) {
                prime(entity);
                ((net.minecraft.client.render.entity.LivingEntityRenderer<
                                        net.minecraft.entity.living.LivingEntity>)
                                (Object) hr)
                        .renderNameTag(
                                (net.minecraft.entity.living.LivingEntity) entity,
                                entity.prevTickX + (entity.x - entity.prevTickX) * f - camX,
                                entity.prevTickY + (entity.y - entity.prevTickY) * f - camY,
                                entity.prevTickZ + (entity.z - entity.prevTickZ) * f - camZ);
                if (entity.isOnFire()) {
                    extras(
                            disp,
                            entity,
                            entity.prevTickX + (entity.x - entity.prevTickX) * f - camX,
                            entity.prevTickY + (entity.y - entity.prevTickY) * f - camY,
                            entity.prevTickZ + (entity.z - entity.prevTickZ) * f - camZ,
                            f);
                }
                return true;
            }
        }
        if ((entity instanceof ArmorStandEntity)
                && !inside
                && !capturing
                && !(entity.isInvisible() && !equipped((ArmorStandEntity) entity))
                && disp.textureManager != null
                && !((dev.apex.mixin.DispatcherSolidAccessor) (Object) disp).apex$solid()
                && disp.getRenderer(entity)
                        instanceof net.minecraft.client.render.entity.LivingEntityRenderer) {
            final net.minecraft.entity.living.LivingEntity s =
                    (net.minecraft.entity.living.LivingEntity) entity;
            final net.minecraft.client.render.entity.LivingEntityRenderer<
                            net.minecraft.entity.living.LivingEntity>
                    sr =
                            (net.minecraft.client.render.entity.LivingEntityRenderer<
                                            net.minecraft.entity.living.LivingEntity>)
                                    (Object) disp.getRenderer(entity);
            prime(s);
            final double sx = s.prevTickX + (s.x - s.prevTickX) * f - camX;
            final double sy = s.prevTickY + (s.y - s.prevTickY) * f - camY;
            final double sz = s.prevTickZ + (s.z - s.prevTickZ) * f - camZ;
            final float yaw = s.prevYaw + (s.yaw - s.prevYaw) * f;
            final int light = s.isOnFire() ? 15728880 : s.getLightLevel(f);
            lit(light);
            final int r = begin((ArmorStandEntity) entity, sx, sy, sz, f);
            if (r == NONE) {
                return false;
            }
            if (r == CAPTURE) {
                try {
                    sr.render(s, sx, sy, sz, yaw, f);
                } finally {
                    finishCapture();
                }
            } else if (r == RECORDING) {
                try {
                    sr.render(s, 0.0, 0.0, 0.0, yaw, f);
                } finally {
                    finish();
                }
            }
            sr.renderNameTag(s, sx, sy, sz);
            extras(disp, entity, sx, sy, sz, f);
            return true;
        }
        if ((entity instanceof net.minecraft.entity.ItemEntity)
                && !inside
                && !capturing
                && !entity.isInvisible()
                && disp.textureManager != null
                && !((dev.apex.mixin.DispatcherSolidAccessor) (Object) disp).apex$solid()
                && laneItem(disp, (net.minecraft.entity.ItemEntity) entity, f, camX, camY, camZ)) {
            return true;
        }
        if ((!inside)
                && !capturing
                && disp.textureManager != null
                && !((dev.apex.mixin.DispatcherSolidAccessor) (Object) disp).apex$solid()
                && (laneTnt(disp, entity, f, camX, camY, camZ)
                        || laneRigid(disp, entity, f, camX, camY, camZ))) {
            return true;
        }
        if (inside
                || capturing
                || !(entity instanceof net.minecraft.entity.living.LivingEntity)
                || entity instanceof ArmorStandEntity
                || disp.textureManager == null
                || ((dev.apex.mixin.DispatcherSolidAccessor) (Object) disp).apex$solid()) {
            return false;
        }
        final net.minecraft.entity.living.LivingEntity e =
                (net.minecraft.entity.living.LivingEntity) entity;
        final boolean player = e instanceof net.minecraft.entity.living.player.PlayerEntity;
        final net.minecraft.client.render.entity.EntityRenderer<net.minecraft.entity.Entity> rend =
                disp.getRenderer(e);
        if (!(rend instanceof net.minecraft.client.render.entity.LivingEntityRenderer)) {
            return false;
        }
        final net.minecraft.client.render.entity.LivingEntityRenderer<
                        net.minecraft.entity.living.LivingEntity>
                lr =
                        (net.minecraft.client.render.entity.LivingEntityRenderer<
                                        net.minecraft.entity.living.LivingEntity>)
                                (Object) rend;
        prime(e);
        final double x = e.prevTickX + (e.x - e.prevTickX) * f - camX;
        final double y = e.prevTickY + (e.y - e.prevTickY) * f - camY;
        final double z = e.prevTickZ + (e.z - e.prevTickZ) * f - camZ;
        int light = e.getLightLevel(f);
        if (e.isOnFire()) {
            light = 15728880;
        }
        lit(light);
        final int r =
                player
                        ? beginPlayer(
                                (net.minecraft.entity.living.player.PlayerEntity) e, x, y, z, f)
                        : beginMob(e, lr.getModel(), x, y, z, f);
        if (r == REPLAYED) {
            lr.renderNameTag(e, x, y, z);
            extras(disp, e, x, y, z, f);
            return true;
        }
        if (r == CAPTURE) {
            captureDraw(disp, e, f, x, y, z);
            return true;
        }
        laneNone = e;
        try {
            disp.renderSecondPass(e, f);
        } finally {
            laneNone = null;
        }
        return true;
    }

    private static void lit(int light) {
        if (LegionState.lu != light % 65536 || LegionState.lv != light / 65536) {
            com.mojang.blaze3d.platform.GLX.multiTexCoord2f(
                    com.mojang.blaze3d.platform.GLX.GL_TEXTURE1, light % 65536, light / 65536);
        }
        com.mojang.blaze3d.platform.GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private static void prime(net.minecraft.entity.Entity e) {
        if (e.time == 0) {
            e.prevTickX = e.x;
            e.prevTickY = e.y;
            e.prevTickZ = e.z;
        }
    }

    private static void hitbox(
            net.minecraft.client.render.entity.EntityRenderDispatcher disp,
            net.minecraft.entity.Entity e,
            double x,
            double y,
            double z,
            float f) {
        if (disp.shouldRenderHitboxes() && !e.isInvisible()) {
            ((dev.apex.mixin.DispatcherHitboxInvoker) (Object) disp)
                    .apex$hitbox(e, x, y, z, e.prevYaw + (e.yaw - e.prevYaw) * f, f);
        }
    }

    private static void extras(
            net.minecraft.client.render.entity.EntityRenderDispatcher disp,
            net.minecraft.entity.Entity e,
            double x,
            double y,
            double z,
            float f) {
        if (e.isOnFire()
                && !(e instanceof net.minecraft.entity.living.player.PlayerEntity
                        && ((net.minecraft.entity.living.player.PlayerEntity) e).isSpectator())) {
            final net.minecraft.client.render.entity.EntityRenderer<net.minecraft.entity.Entity>
                    er = disp.getRenderer(e);
            if (er != null) {
                ((dev.apex.mixin.RendererFireInvoker) (Object) er).apex$fire(e, x, y, z, f);
            }
        }
        hitbox(disp, e, x, y, z, f);
    }

    private static void captureDraw(
            net.minecraft.client.render.entity.EntityRenderDispatcher disp,
            net.minecraft.entity.Entity e,
            float f,
            double x,
            double y,
            double z) {
        final boolean hb = disp.shouldRenderHitboxes();
        if (hb) {
            disp.setRenderHitboxes(false);
        }
        try {
            disp.renderSecondPass(e, f);
        } finally {
            if (hb) {
                disp.setRenderHitboxes(true);
            }
            finishCapture();
        }
        extras(disp, e, x, y, z, f);
    }

    private static boolean laneTnt(
            net.minecraft.client.render.entity.EntityRenderDispatcher disp,
            net.minecraft.entity.Entity e,
            float f,
            double camX,
            double camY,
            double camZ) {
        if (!(e instanceof net.minecraft.entity.PrimedTntEntity)) {
            return false;
        }
        final int fuse = ((net.minecraft.entity.PrimedTntEntity) e).fuseTimer;
        final net.minecraft.client.render.entity.EntityRenderer<net.minecraft.entity.Entity> er =
                disp.getRenderer(e);
        final boolean flash = fuse / 5 % 2 == 0;
        if (er == null) {
            return false;
        }
        final float f2 = fuse - f + 1.0F;
        float f3 = f2 < 10.0F ? Math.max(0.0F, Math.min(1.0F, 1.0F - f2 / 10.0F)) : 0.0F;
        f3 *= f3;
        f3 *= f3;
        final float sc = 1.0F + f3 * 0.3F;
        final Rec r = otherRec(e);
        if (System.nanoTime() < r.rigidOff || flash && r.lg == null) {
            return false;
        }
        prime(e);
        final double x = e.prevTickX + (e.x - e.prevTickX) * f - camX;
        final double y = e.prevTickY + (e.y - e.prevTickY) * f - camY;
        final double z = e.prevTickZ + (e.z - e.prevTickZ) * f - camZ;
        final int light = e.getLightLevel(f);
        lit(light);
        final long h = mix(mix(0x7471L, e.getClass().hashCode()), light);
        scaleRatio = r.lg != null && r.scaleCap > 0.0F ? sc / r.scaleCap : 1.0F;
        pivotY = 0.5F;
        final int res = instanced(e, r, h, x, y, z, null, false, Float.NaN);
        scaleRatio = 1.0F;
        if (res == REPLAYED) {
            if (flash) {
                tntFlash(x, y, z, sc, f2);
            }
            er.postRender(e, x, y, z, e.prevYaw + (e.yaw - e.prevYaw) * f, f);
            hitbox(disp, e, x, y, z, f);
            return true;
        }
        if (res == CAPTURE && flash) {
            abortCapture();
            return false;
        }
        if (res == CAPTURE) {
            r.scaleCap = sc;
            captureDraw(disp, e, f, x, y, z);
            rigidCheck(r);
            return true;
        }
        return false;
    }

    private static void rigidCheck(Rec r) {
        if (r.lg == null && r.lgFirst == null && ++r.rigidFail >= 2) {
            r.rigidFail = 0;
            r.rigidOff = System.nanoTime() + 60_000_000_000L;
        }
    }

    private static void tntFlash(double x, double y, double z, float sc, float f2) {
        Legion.flush();
        com.mojang.blaze3d.platform.GlStateManager.pushMatrix();
        com.mojang.blaze3d.platform.GlStateManager.translatef(
                (float) x, (float) y + 0.5F, (float) z);
        if (f2 < 10.0F) {
            com.mojang.blaze3d.platform.GlStateManager.scalef(sc, sc, sc);
        }
        com.mojang.blaze3d.platform.GlStateManager.translatef(-0.5F, -0.5F, 1.5F);
        com.mojang.blaze3d.platform.GlStateManager.disableTexture();
        com.mojang.blaze3d.platform.GlStateManager.disableLighting();
        com.mojang.blaze3d.platform.GlStateManager.enableBlend();
        com.mojang.blaze3d.platform.GlStateManager.blendFunc(770, 772);
        com.mojang.blaze3d.platform.GlStateManager.color4f(
                1.0F, 1.0F, 1.0F, (1.0F - (f2 - 1.0F) / 100.0F) * 0.8F);
        com.mojang.blaze3d.platform.GlStateManager.polygonOffset(-3.0F, -3.0F);
        com.mojang.blaze3d.platform.GlStateManager.enablePolygonOffset();
        final net.minecraft.block.state.BlockState st =
                net.minecraft.block.Blocks.TNT.defaultState();
        final long key = Props.key(6, (long) net.minecraft.block.Block.serialize(st) << 6 | 32);
        if (!Props.replay(key)) {
            net.minecraft.client.Minecraft.getInstance()
                    .getBlockRenderDispatcher()
                    .render(st, 1.0F);
            Props.done();
        }
        com.mojang.blaze3d.platform.GlStateManager.polygonOffset(0.0F, 0.0F);
        com.mojang.blaze3d.platform.GlStateManager.disablePolygonOffset();
        com.mojang.blaze3d.platform.GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
        com.mojang.blaze3d.platform.GlStateManager.disableBlend();
        com.mojang.blaze3d.platform.GlStateManager.enableLighting();
        com.mojang.blaze3d.platform.GlStateManager.enableTexture();
        com.mojang.blaze3d.platform.GlStateManager.popMatrix();
    }

    private static boolean laneRigid(
            net.minecraft.client.render.entity.EntityRenderDispatcher disp,
            net.minecraft.entity.Entity e,
            float f,
            double camX,
            double camY,
            double camZ) {
        final boolean boat = e instanceof net.minecraft.entity.vehicle.BoatEntity;
        final boolean frame = e instanceof net.minecraft.entity.decoration.ItemFrameEntity;
        final boolean fall = e instanceof net.minecraft.entity.FallingBlockEntity;
        if (!(boat || frame || fall)) {
            return false;
        }
        final net.minecraft.client.render.entity.EntityRenderer<net.minecraft.entity.Entity> er =
                disp.getRenderer(e);
        final Rec r = otherRec(e);
        if (er == null || System.nanoTime() < r.rigidOff) {
            return false;
        }
        long h = mix(0xB0A7L, e.getClass().hashCode());
        float yaw = Float.NaN;
        if (boat) {
            final net.minecraft.entity.vehicle.BoatEntity b =
                    (net.minecraft.entity.vehicle.BoatEntity) e;
            if (b.getBreakingWindow() > 0 || b.getDamage() > 0.0F) {
                forget(r);
                return false;
            }
            yaw = e.prevYaw + (e.yaw - e.prevYaw) * f;
        } else if (frame) {
            final net.minecraft.entity.decoration.ItemFrameEntity fr =
                    (net.minecraft.entity.decoration.ItemFrameEntity) e;
            final ItemStack st = fr.getItemStackInItemFrame();
            h = mix(h, fr.rotation() + 1L);
            if (st != null && st.getItem() != null) {
                if (st.getItem() instanceof net.minecraft.item.FilledMapItem) {
                    return false;
                }
                h = mix(h, ((long) Item.getId(st.getItem()) << 20) ^ (st.getMetadata() & 0xFFFFFL));
                final NbtCompound nbt = st.getNbt();
                h = mix(h, nbt == null ? 11L : nbt.hashCode());
                h = mix(h, st.hasEnchantmentGlint() ? 7L : 9L);
            }
        } else {
            h = mix(h, ((net.minecraft.entity.FallingBlockEntity) e).getBlock().hashCode());
        }
        prime(e);
        final double x = e.prevTickX + (e.x - e.prevTickX) * f - camX;
        final double y = e.prevTickY + (e.y - e.prevTickY) * f - camY;
        final double z = e.prevTickZ + (e.z - e.prevTickZ) * f - camZ;
        final int light = e.isOnFire() ? 15728880 : e.getLightLevel(f);
        lit(light);
        final int res = instanced(e, r, h == 0L ? 1L : h, x, y, z, null, false, yaw);
        if (res == REPLAYED) {
            er.postRender(e, x, y, z, e.prevYaw + (e.yaw - e.prevYaw) * f, f);
            hitbox(disp, e, x, y, z, f);
            return true;
        }
        if (res == CAPTURE) {
            captureDraw(disp, e, f, x, y, z);
            rigidCheck(r);
            return true;
        }
        return false;
    }

    private static long itemOffUntil;

    private static float wrap(float d) {
        d %= 360.0F;
        return d > 180.0F ? d - 360.0F : d < -180.0F ? d + 360.0F : d;
    }

    private static boolean laneItem(
            net.minecraft.client.render.entity.EntityRenderDispatcher disp,
            net.minecraft.entity.ItemEntity e,
            float f,
            double camX,
            double camY,
            double camZ) {
        final ItemStack st = e.getItemStack();
        final net.minecraft.client.render.entity.EntityRenderer<net.minecraft.entity.Entity> ir =
                disp.getRenderer(e);
        if (st == null || st.getItem() == null || ir == null || System.nanoTime() < itemOffUntil) {
            return false;
        }
        prime(e);
        final double x = e.prevTickX + (e.x - e.prevTickX) * f - camX;
        final double y = e.prevTickY + (e.y - e.prevTickY) * f - camY;
        final double z = e.prevTickZ + (e.z - e.prevTickZ) * f - camZ;
        final boolean fire = e.isOnFire();
        final int light = fire ? 15728880 : e.getLightLevel(f);
        lit(light);
        final Rec r = otherRec(e);
        long h =
                mix(
                        0x17E3L,
                        ((long) Item.getId(st.getItem()) << 20) ^ (st.getMetadata() & 0xFFFFFL));
        h =
                mix(
                        h,
                        st.size > 48
                                ? 5L
                                : st.size > 32 ? 4L : st.size > 16 ? 3L : st.size > 1 ? 2L : 1L);
        final NbtCompound nbt = st.getNbt();
        h = mix(h, nbt == null ? 11L : nbt.hashCode());
        h = mix(h, (fire ? 17L : 19L) + (st.hasEnchantmentGlint() ? 23L : 29L));
        final float t = e.getAge() + f;
        final float bob =
                net.minecraft.util.math.MathHelper.sin(t / 10.0F + e.hoverHeight) * 0.1F + 0.1F;
        final float spin = -((t / 20.0F + e.hoverHeight) * 57.295776F);
        yShift = r.lg != null ? bob - r.itemBob : 0.0;
        final int res = instanced(e, r, h == 0L ? 1L : h, x, y, z, null, false, spin);
        yShift = 0.0;
        if (res == REPLAYED) {
            final float yw = e.prevYaw + (e.yaw - e.prevYaw) * f;
            ir.postRender(e, x, y, z, yw, f);
            hitbox(disp, e, x, y, z, f);
            return true;
        }
        if (res == CAPTURE) {
            r.itemBob = bob;
            captureDraw(disp, e, f, x, y, z);
            final Legion.Cached nc = r.lg;
            if (nc != null && nc != r.itemChecked) {
                r.itemChecked = nc;
                final float yawRec = (float) Math.toDegrees(Math.atan2(nc.data[6], nc.data[8])),
                        yRec = nc.data[10];
                if (r.itemHave) {
                    final float dS = wrap(-spin - r.itemSpin),
                            dR = wrap(yawRec - r.itemYaw),
                            dB = bob - r.itemBob0;
                    if (Math.abs(dS) > 8.0F && Math.abs(wrap(dR - dS)) > 3.0F
                            || Math.abs(dB) > 0.03F && Math.abs(yRec - r.itemY - dB) > 0.02F) {
                        itemOffUntil = System.nanoTime() + 120_000_000_000L;
                        r.lg = null;
                    }
                }
                r.itemSpin = -spin;
                r.itemYaw = yawRec;
                r.itemY = yRec;
                r.itemBob0 = bob;
                r.itemHave = true;
            }
            return true;
        }
        return false;
    }

    /**
     * A record without a pose is a still picture of the capture frame. A humanoid's arms sway with
     * the entity's age ({@code sin(age * 0.067) * 0.05}, {@code cos(age * 0.09) * 0.05 + 0.05}), so
     * the output vanilla computes changes every frame even for an entity that stands still: a still
     * record is exact for no frame but the one it was captured on (FIX P1.24).
     */
    static boolean stillRecordExact() {
        return false;
    }

    private static boolean strict(Rec r) {
        if (r.strict && System.nanoTime() - r.strictAt > 3_000_000_000L) {
            r.strict = false;
        }
        return r.strict;
    }

    private static void forget(Rec r) {
        r.lg = null;
        r.lgFirst = null;
        r.lgLook = 0L;
        r.posedReady = false;
    }

    private static Object capePart;

    private static boolean capeShown(net.minecraft.entity.living.player.PlayerEntity e) {
        if (!(e instanceof net.minecraft.client.entity.living.player.ClientPlayerEntity)
                || ((net.minecraft.client.entity.living.player.ClientPlayerEntity) e)
                                .getCapeTextureLocation()
                        == null) {
            return false;
        }
        if (capePart == null) {
            for (net.minecraft.client.render.model.PlayerModelPart p :
                    net.minecraft.client.render.model.PlayerModelPart.values()) {
                if (p.name().equals("CAPE")) {
                    capePart = p;
                }
            }
            if (capePart == null) {
                return true;
            }
        }
        return e.isModelPartVisible((net.minecraft.client.render.model.PlayerModelPart) capePart);
    }

    private static float swingOf(net.minecraft.entity.living.LivingEntity e, float pt) {
        float d = e.handSwingProgress - e.lastHandSwingProgress;
        if (d < 0.0F) {
            d += 1.0F;
        }
        return e.lastHandSwingProgress + d * pt;
    }

    private static float lerpAngle(float prev, float cur, float pt) {
        float d = cur - prev;
        while (d < -180.0F) {
            d += 360.0F;
        }
        while (d >= 180.0F) {
            d -= 360.0F;
        }
        return prev + pt * d;
    }

    private static Legion.Pose livingPose(
            net.minecraft.entity.living.LivingEntity e,
            Rec r,
            float pt,
            int rightItem,
            float swing,
            float babyMul) {
        final float b1 = lerpAngle(e.prevBodyYaw, e.bodyYaw, pt);
        final float hy = lerpAngle(e.prevHeadYaw, e.headYaw, pt);
        final float i1 = hy - b1;
        final float j1 = e.prevPitch + (e.pitch - e.prevPitch) * pt;
        if (!(r.player ? limbKnownP : limbKnownM)
                && (e.handSwingAmount > 0.02F || e.prevHandSwingAmount > 0.02F)) {
            r.lg = null;
            r.posedReady = false;
        }
        float g1 = e.prevHandSwingAmount + (e.handSwingAmount - e.prevHandSwingAmount) * pt;
        if (g1 > 1.0F) {
            g1 = 1.0F;
        }
        float h1 = e.time + pt;
        float sqX = 0.0F, sqY = 0.0F;
        final boolean squid = e instanceof net.minecraft.entity.living.mob.water.SquidEntity;
        final boolean bat = e instanceof net.minecraft.entity.living.mob.ambient.BatEntity;
        if (squid) {
            final net.minecraft.entity.living.mob.water.SquidEntity sq =
                    (net.minecraft.entity.living.mob.water.SquidEntity) e;
            h1 = sq.lastTentacleRotation + (sq.tentacleRotation - sq.lastTentacleRotation) * pt;
            sqX = sq.lastSquidPitch + (sq.squidPitch - sq.lastSquidPitch) * pt;
            sqY = sq.lastSquisYaw + (sq.squidYaw - sq.lastSquisYaw) * pt;
        } else if (bat) {
            sqX =
                    ((net.minecraft.entity.living.mob.ambient.BatEntity) e).isRoosting()
                            ? -0.1F
                            : net.minecraft.util.math.MathHelper.cos(h1 * 0.3F) * 0.1F;
        }
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.tamable.WolfEntity) {
            h1 = ((net.minecraft.entity.living.mob.passive.animal.tamable.WolfEntity) e).age();
        }
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.ChickenEntity) {
            final net.minecraft.entity.living.mob.passive.animal.ChickenEntity ck =
                    (net.minecraft.entity.living.mob.passive.animal.ChickenEntity) e;
            h1 =
                    (net.minecraft.util.math.MathHelper.sin(
                                            ck.prevFlapProgress
                                                    + (ck.flapProgress - ck.prevFlapProgress) * pt)
                                    + 1.0F)
                            * (ck.prevMaxWingDeviation
                                    + (ck.maxWingDeviation - ck.prevMaxWingDeviation) * pt);
        }
        final float amt = e.handSwingAmount;
        if (r.lastTime != Integer.MIN_VALUE && e.time != r.lastTime) {
            final int dt = e.time - r.lastTime;
            if (dt < 0 || dt > 200) {
                r.lg = null;
            }
            r.lastTime = e.time;
        }
        r.limb = e.handSwing;
        r.expH = h1;
        r.expI = i1;
        r.expJ = j1;
        r.expG = g1;
        r.expPrev = e.prevHandSwingAmount;
        r.expSw = e.handSwing;
        r.expB = b1;
        r.expAmt = amt;
        r.expPt = pt;
        r.expTime = e.time;
        r.babyMul = babyMul;
        final Legion.Pose p = r.pose;
        p.entity = e;
        p.pt = pt;
        p.g =
                r.player
                        ? limbCancelP ? 0.0F : r.spdZero ? r.expPrev * (1.0F - pt) : g1
                        : limbCancelM ? 0.0F : r.spdZero ? r.expPrev * (1.0F - pt) : g1;
        p.h = h1;
        p.i = i1;
        p.j = j1;
        p.swing = swing;
        p.rightItem = rightItem;
        p.baby = babyMul != 1.0F;
        p.sneak = false;
        p.aim = false;
        p.bodyDelta = r.capB - b1;
        p.usePre = false;
        if (squid || bat) {
            r.expX = sqX;
            r.expY = sqY;
            if (r.posedReady) {
                p.usePre = true;
                p.bodyDelta = 0.0F;
                if (squid) {
                    squidTurn(b1, sqX, sqY, r.capB, r.capX, r.capY, p.pre);
                } else {
                    java.util.Arrays.fill(p.pre, 0.0F);
                    p.pre[0] = 1.0F;
                    p.pre[4] = 1.0F;
                    p.pre[8] = 1.0F;
                    p.pre[10] = sqX - r.capX;
                    if (r.capB != b1) {
                        final double rad = Math.toRadians(r.capB - b1);
                        final float cs = (float) Math.cos(rad), sn = (float) Math.sin(rad);
                        p.pre[0] = cs;
                        p.pre[2] = -sn;
                        p.pre[6] = sn;
                        p.pre[8] = cs;
                    }
                }
            }
        }
        p.df = (float) ((r.limb - (r.posZero ? 0.0F : amt * (1.0F - pt))) * babyMul) - r.capF;
        return p;
    }

    private static boolean limbCancelP, limbCancelM, limbKnownP, limbKnownM;

    private static boolean walkOk(Rec r, float[] a) {
        final float bm = r.babyMul;
        if (r.expG > 0.02F) {
            if (r.player) {
                limbKnownP = true;
            } else {
                limbKnownM = true;
            }
        }
        if (r.expG > 0.02F && (a[1] <= 1.0e-4F || Math.abs(a[1] - r.expG) <= 1.0e-3F)) {
            final boolean off = a[1] <= 1.0e-4F;
            if (r.player) {
                limbCancelP = off;
            } else {
                limbCancelM = off;
            }
            if (off) {
                r.spdZero = true;
                return true;
            }
        }
        final boolean s0 = Math.abs(a[1] - r.expG) <= 1.0e-3F,
                s1 = Math.abs(a[1] - r.expPrev * (1.0F - r.expPt)) <= 1.0e-3F;
        final boolean p0 = Math.abs(a[0] / bm - (r.expSw - r.expAmt * (1.0F - r.expPt))) <= 1.0e-2F,
                p1 = Math.abs(a[0] / bm - r.expSw) <= 1.0e-2F;
        if (!(s0 || s1)) {
            return false;
        }
        r.spdZero = !s0 && s1 || s0 && s1 && r.spdZero;
        r.posZero = !p0 && p1 || p0 && p1 && r.posZero;
        return p0 || p1 || r.expAmt == 0.0F;
    }

    private static void checkPose(Rec r, Legion.Cached c) {
        final float[] a = c.bodyArgs();
        if (a == null
                || !r.player && !(c.allPosable() && c.sameModel())
                || a[5] == 0.0F
                || Math.abs(a[2] - r.expH) > 1.0e-3F
                || Math.abs(a[3] - r.expI) > 0.05F
                || Math.abs(a[4] - r.expJ) > 0.05F
                || !walkOk(r, a)) {
            r.posedReady = false;
            r.strictAt = System.nanoTime();
            r.strict = true;
            r.lg = null;
            r.lgLook = 0L;
            return;
        }
        r.capB = r.expB;
        r.capX = r.expX;
        r.capY = r.expY;
        r.capF = a[0];
        r.limb = a[0] / r.babyMul + (r.posZero ? 0.0F : r.expAmt * (1.0F - r.expPt));
        r.lastTime = r.expTime;
        r.posedReady = true;
    }

    private static void squidM(double yaw, double pitch, double spin, double[] o) {
        final double a = Math.toRadians(180.0 - yaw),
                b = Math.toRadians(pitch),
                c = Math.toRadians(spin);
        final double ca = Math.cos(a),
                sa = Math.sin(a),
                cb = Math.cos(b),
                sb = Math.sin(b),
                cc = Math.cos(c),
                sc = Math.sin(c);
        final double[][] ry1 = {{ca, 0, sa}, {0, 1, 0}, {-sa, 0, ca}};
        final double[][] rx = {{1, 0, 0}, {0, cb, -sb}, {0, sb, cb}};
        final double[][] ry2 = {{cc, 0, sc}, {0, 1, 0}, {-sc, 0, cc}};
        final double[][] t1 = new double[3][3], r = new double[3][3];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                t1[i][j] = ry1[i][0] * rx[0][j] + ry1[i][1] * rx[1][j] + ry1[i][2] * rx[2][j];
            }
        }
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                r[i][j] = t1[i][0] * ry2[0][j] + t1[i][1] * ry2[1][j] + t1[i][2] * ry2[2][j];
            }
        }
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                o[i * 3 + j] = r[i][j];
            }
            o[9 + i] = (i == 1 ? 0.5 : 0.0) + r[i][1] * -1.2;
        }
    }

    private static void squidTurn(
            float yaw,
            float pitch,
            float spin,
            float yaw0,
            float pitch0,
            float spin0,
            float[] out) {
        final double[] m = new double[12], m0 = new double[12];
        squidM(yaw, pitch, spin, m);
        squidM(yaw0, pitch0, spin0, m0);
        final double[] q = new double[9];
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                q[i * 3 + j] =
                        m[i * 3] * m0[j * 3]
                                + m[i * 3 + 1] * m0[j * 3 + 1]
                                + m[i * 3 + 2] * m0[j * 3 + 2];
            }
        }
        for (int i = 0; i < 3; i++) {
            for (int j = 0; j < 3; j++) {
                out[j * 3 + i] = (float) q[i * 3 + j];
            }
        }
        for (int i = 0; i < 3; i++) {
            out[9 + i] =
                    (float)
                            (m[9 + i]
                                    - (q[i * 3] * m0[9]
                                            + q[i * 3 + 1] * m0[10]
                                            + q[i * 3 + 2] * m0[11]));
        }
    }

    public static final class Shadow {
        Legion.Cached lg;
        float capB, capF, babyMul;
        double limb;
        float amt, prevAmt;
        int time;
        float pitch, prevPitch;
        boolean player, swinging;
        int swingTicks, swingLen, hurt, rightItem;
        float swingNow, swingPrev;
        float lu, lv;
        float td;
        boolean sneak, ride, aim;
        boolean fire;
        HitchShadow.Extras extras;
        HitchShadow.Extras[] ring;
        long period;
        int id;
        long at;
        float width, height, feet;
    }

    private static int shadowCapture(
            net.minecraft.entity.living.LivingEntity e,
            Rec r,
            double x,
            double y,
            double z,
            float pt,
            float babyMul) {
        if ((!Legion.on())
                || StreamVbo.compileDepth > 0
                || capturing
                || !Hitchless.ownsWindow()
                || Hitchless.layerPass()
                || e.isInvisible()
                || e.deathTime != 0) {
            return NONE;
        }
        final long now = System.nanoTime();
        long every = 1_000_000_000L + ((System.identityHashCode(r) & 0xFFL) * 1_000_000L);
        if (r.shExtras != null && x * x + y * y + z * z < 24.0 * 24.0) {
            final int fr = PlayerLod.frame();
            if (fr != fastFrame) {
                fastFrame = fr;
                fastLeft = 4;
            }
            if (fastLeft > 0) {
                every = 50_000_000L;
            }
        }
        if (r.shLg != null
                && now - r.shAt < every
                && !(r.shFirst != null && now - r.shAt > 400_000_000L)) {
            return NONE;
        }
        livingPose(e, r, pt, 0, swingOf(e, pt), babyMul);
        Legion.attach = 0;
        origin(x, y, z, orig);
        if (!invert(orig, capInv)) {
            return NONE;
        }
        if (every == 50_000_000L) {
            fastLeft--;
        }
        r.shCap = true;
        shadowCapturing = true;
        HitchShadow.extrasBegin(capInv);
        r.wantPose = false;
        capN0 = Legion.queued();
        capMiss = 0;
        capturing = true;
        current = r;
        return CAPTURE;
    }

    private static int shadowOrSkip(
            net.minecraft.entity.living.LivingEntity e,
            Rec r,
            double x,
            double y,
            double z,
            float pt,
            float babyMul,
            boolean pure) {
        if (e instanceof net.minecraft.entity.living.mob.water.SquidEntity
                || e instanceof net.minecraft.entity.living.mob.ambient.BatEntity) {
            return NONE;
        }
        final int c = shadowCapture(e, r, x, y, z, pt, babyMul);
        if (c == CAPTURE) {
            r.shLookNext = lookOf(e, r);
            return c;
        }
        if (!pure
                || r.shLg == null
                || !r.shPosed
                || r.shExtras != null
                || e.isInvisible()
                || e.deathTime != 0
                || System.nanoTime() - r.shAt > 1_500_000_000L
                || lookOf(e, r) != r.shLook) {
            return c;
        }
        if (ReplayGame.skip(e, x, y, z)) {
            r.liveLu = LegionState.lu;
            r.liveLv = LegionState.lv;
            return REPLAYED;
        }
        return c;
    }

    private static long lookOf(net.minecraft.entity.living.LivingEntity e, Rec r) {
        long h = mix(0x51ADL, e.getClass().hashCode());
        h = mix(h, e.isBaby() ? 1L : 2L);
        return equipment(e, r, h);
    }

    private static int fastFrame = -1, fastLeft;

    private static boolean shadowCheck(Rec r, Legion.Cached c) {
        float[] a = null;
        for (int i = 0; i < c.count; i++) {
            if (c.att[i] == 0
                    && c.pass[i] == 0
                    && c.par[i * 6 + 5] != 0.0F
                    && EntityEngine.shadowPosable(Legion.meshModelOf(c.mesh[i]))) {
                a = java.util.Arrays.copyOfRange(c.par, i * 6, i * 6 + 6);
                break;
            }
        }
        if (a == null
                || Math.abs(a[2] - r.expH) > 1.0e-3F
                || Math.abs(a[3] - r.expI) > 0.05F
                || Math.abs(a[4] - r.expJ) > 0.05F
                || Math.abs(a[1] - r.expG) > 1.0e-3F) {
            return false;
        }
        r.shCapB = r.expB;
        r.shCapF = a[0];
        return true;
    }

    public static Shadow shadowOf(net.minecraft.entity.Entity e, float td) {
        if (!(e instanceof net.minecraft.entity.living.LivingEntity)) {
            return null;
        }
        final net.minecraft.entity.living.LivingEntity l =
                (net.minecraft.entity.living.LivingEntity) e;
        if (e instanceof net.minecraft.entity.living.mob.water.SquidEntity
                || e instanceof net.minecraft.entity.living.mob.ambient.BatEntity) {
            return null;
        }
        Rec r = null;
        try {
            if (e instanceof net.minecraft.entity.living.player.PlayerEntity) {
                r = (Rec) ((Holder) (Object) e).apex$tableau();
            } else if (e.world == othersWorld) {
                r = OTHERS.get(e.getNetworkId());
            }
        } catch (ClassCastException notHeld) {
            return null;
        }
        if (r == null || l.deathTime != 0) {
            return null;
        }
        final Shadow s = new Shadow();
        if (r.lg != null && r.posedReady) {
            if (r.player && r.capSneak != l.isSneaking()) {
                return null;
            }
            s.lg = r.lg;
            s.capB = r.capB;
            s.capF = r.capF;
        } else if (r.shLg != null && r.shPosed) {
            s.lg = r.shLg;
            s.extras = r.shExtras;
            s.ring = r.shRing.clone();
            s.capB = r.shCapB;
            s.capF = r.shCapF;
        } else {
            return null;
        }
        s.babyMul = r.player ? 1.0F : l.isBaby() ? 3.0F : 1.0F;
        s.limb = l.handSwing;
        s.amt = l.handSwingAmount;
        s.prevAmt = l.prevHandSwingAmount;
        s.time = l.time;
        s.pitch = l.pitch;
        s.prevPitch = l.prevPitch;
        s.player = r.player;
        s.swinging = l.handSwinging;
        s.swingTicks = l.handSwingTicks;
        s.swingNow = l.handSwingProgress;
        s.swingPrev = l.lastHandSwingProgress;
        s.swingLen = 6;
        s.hurt = l.hurtTime;
        s.rightItem = r.player && l.getStackInHand() != null ? 1 : 0;
        s.sneak = l.isSneaking();
        s.id = l.getNetworkId();
        s.at = System.nanoTime();
        s.fire = l.isOnFire();
        s.width = l.width;
        s.height = l.height;
        s.feet = (float) (l.y - l.getShape().minY);
        s.ride = l.hasVehicle();
        if (l instanceof net.minecraft.entity.living.player.PlayerEntity) {
            final net.minecraft.entity.living.player.PlayerEntity pl =
                    (net.minecraft.entity.living.player.PlayerEntity) l;
            if (pl.isUsingItem() && pl.getStackInHand() != null) {
                final net.minecraft.item.UseAction ua = pl.getStackInHand().getUseAction();
                if (ua == net.minecraft.item.UseAction.BLOCK) {
                    s.rightItem = 3;
                } else if (ua == net.minecraft.item.UseAction.BOW) {
                    s.aim = true;
                }
            }
        }
        final float[] d = Legion.data(s.lg);
        s.lu = d[12];
        s.lv = d[13];
        if (s.lg == r.lg && !Float.isNaN(r.liveLu)) {
            s.lu = r.liveLu;
            s.lv = r.liveLv;
        }
        s.td = td;
        return s;
    }

    static Legion.Pose shadowPose(
            Shadow s,
            double ticks,
            float body,
            float head,
            double speed,
            Legion.Pose p,
            net.minecraft.entity.Entity e) {
        final double P = s.td + Math.max(0.0, ticks);
        final int n = (int) Math.floor(P);
        final float pt = (float) (P - n);
        float amt = s.amt, prev = s.prevAmt;
        double limb = s.limb;
        int st = s.swingTicks;
        boolean sw = s.swinging;
        float swNow = s.swingNow, swPrev = s.swingPrev;
        final float target = (float) Math.min(1.0, speed * 4.0);
        for (int k = 0; k < n; k++) {
            prev = amt;
            amt += (target - amt) * 0.4F;
            limb += amt;
            swPrev = swNow;
            if (sw) {
                st++;
                if (st >= s.swingLen) {
                    st = 0;
                    sw = false;
                }
            } else {
                st = 0;
            }
            swNow = st / (float) s.swingLen;
        }
        float g1 = prev + (amt - prev) * pt;
        if (g1 > 1.0F) {
            g1 = 1.0F;
        }
        float dsw = swNow - swPrev;
        if (dsw < 0.0F) {
            dsw += 1.0F;
        }
        p.entity = e;
        p.pt = pt;
        p.g = g1;
        p.h = s.time + n + pt;
        p.i = head - body;
        p.j = n == 0 ? s.prevPitch + (s.pitch - s.prevPitch) * pt : s.pitch;
        p.swing = s.player ? swPrev + dsw * pt : 0.0F;
        p.rightItem = s.rightItem;
        p.baby = s.babyMul != 1.0F;
        p.bodyDelta = s.capB - body;
        p.df = (float) ((limb - amt * (1.0F - pt)) * s.babyMul) - s.capF;
        p.overlay = s.hurt - n > 0 ? 0.3F : 0.0F;
        p.sneak = s.sneak;
        p.ride = s.ride;
        p.aim = s.aim;
        return p;
    }

    private static long playerLook(
            net.minecraft.entity.living.player.PlayerEntity e, Rec r, boolean posed) {
        r.ench = false;
        long h = 0x9A7E12L;
        if (!posed) {
            h = mix(h, Float.floatToRawIntBits(e.bodyYaw));
            h = mix(h, Float.floatToRawIntBits(e.headYaw));
            h = mix(h, Float.floatToRawIntBits(e.pitch));
            h = mix(h, e.time >> 1);
        }
        if (e instanceof net.minecraft.client.entity.living.player.ClientPlayerEntity) {
            final net.minecraft.client.entity.living.player.ClientPlayerEntity cp =
                    (net.minecraft.client.entity.living.player.ClientPlayerEntity) e;
            h = mix(h, System.identityHashCode(cp.getSkinTextureLocation()));
            h = mix(h, System.identityHashCode(cp.getCapeTextureLocation()));
            final String mt = cp.getModelType();
            h = mix(h, mt == null ? 0 : mt.hashCode());
        }
        long parts = 0L;
        final net.minecraft.client.render.model.PlayerModelPart[] all =
                net.minecraft.client.render.model.PlayerModelPart.values();
        for (int i = 0; i < all.length; i++) {
            if (e.isModelPartVisible(all[i])) {
                parts |= 1L << i;
            }
        }
        h = mix(h, parts);
        h = equipment(e, r, h);
        h = extras(e, h);
        return h == 0L ? 1L : h;
    }

    private static long equipment(net.minecraft.entity.living.LivingEntity e, Rec r, long h) {
        for (int i = 0; i < 5; i++) {
            final ItemStack st = i == 0 ? e.getStackInHand() : e.getArmor(i - 1);
            if (st == null) {
                h = mix(h, 3L);
                continue;
            }
            final Item item = st.getItem();
            if (item == null) {
                h = mix(h, 5L);
                continue;
            }
            if (st.hasEnchantmentGlint()) {
                r.ench = true;
                h = mix(h, 13L);
            }
            h = mix(h, ((long) Item.getId(item) << 20) ^ (st.getMetadata() & 0xFFFFFL));
            final NbtCompound nbt = st.getNbt();
            if (nbt == null) {
                r.tag[i] = null;
                h = mix(h, 11L);
            } else {
                if (r.tag[i] != nbt) {
                    r.tag[i] = nbt;
                    r.tagHash[i] = nbt.hashCode();
                }
                h = mix(h, r.tagHash[i]);
            }
        }
        return h;
    }

    private static final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<Rec> OTHERS =
            new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
    private static Object othersWorld;

    private static Rec otherRec(net.minecraft.entity.Entity e) {
        if (e.world != othersWorld) {
            othersWorld = e.world;
            OTHERS.clear();
        }
        if (OTHERS.size() > 4096) {
            OTHERS.clear();
        }
        final int id = e.getNetworkId();
        Rec r = OTHERS.get(id);
        if (r == null) {
            r = new Rec();
            OTHERS.put(id, r);
        }
        return r;
    }

    /**
     * Everything vanilla's mob render reads from the entity that the record does not already
     * encode.
     */
    static long mobLook(net.minecraft.entity.living.LivingEntity e, Rec r) {
        r.ench = false;
        long h = 0x30B5L;
        h = mix(h, e.getClass().hashCode());
        h = mix(h, e.isBaby() ? 1L : 2L);
        h = equipment(e, r, h);
        h = extras(e, h);
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.RabbitEntity) {
            final net.minecraft.entity.living.mob.passive.animal.RabbitEntity rb =
                    (net.minecraft.entity.living.mob.passive.animal.RabbitEntity) e;
            h = mix(h, rb.getSkin());
            h = mix(h, String.valueOf(rb.getName()).hashCode());
        }
        if (e instanceof net.minecraft.entity.living.mob.hostile.SkeletonEntity) {
            h =
                    mix(
                            h,
                            ((net.minecraft.entity.living.mob.hostile.SkeletonEntity) e).getType()
                                            == 1
                                    ? 0x71L
                                    : 0x72L);
        }
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.tamable.WolfEntity) {
            final net.minecraft.entity.living.mob.passive.animal.tamable.WolfEntity wf =
                    (net.minecraft.entity.living.mob.passive.animal.tamable.WolfEntity) e;
            h = mix(h, (wf.isTamed() ? 0x81L : 0x82L) ^ (wf.isAngry() ? 0x100L : 0L));
            h = mix(h, wf.getCollarColor().getId());
        }
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.tamable.OcelotEntity) {
            final net.minecraft.entity.living.mob.passive.animal.tamable.OcelotEntity oc =
                    (net.minecraft.entity.living.mob.passive.animal.tamable.OcelotEntity) e;
            h = mix(h, (long) oc.getVariant() << 4 | (oc.isTamed() ? 1L : 2L));
        }
        if (e instanceof net.minecraft.entity.living.mob.GhastEntity) {
            h =
                    mix(
                            h,
                            ((net.minecraft.entity.living.mob.GhastEntity) e).isCharging()
                                    ? 0x61L
                                    : 0x62L);
        }
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.SheepEntity) {
            final net.minecraft.entity.living.mob.passive.animal.SheepEntity sh =
                    (net.minecraft.entity.living.mob.passive.animal.SheepEntity) e;
            h = mix(h, sh.isSheared() ? 0x51L : 0x52L);
            h = mix(h, sh.getColor().getId());
        }
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.PigEntity) {
            h =
                    mix(
                            h,
                            ((net.minecraft.entity.living.mob.passive.animal.PigEntity) e)
                                            .isSaddled()
                                    ? 0x41L
                                    : 0x42L);
        }
        if (e instanceof net.minecraft.entity.living.mob.passive.VillagerEntity) {
            h =
                    mix(
                            h,
                            0x2000L
                                    + ((net.minecraft.entity.living.mob.passive.VillagerEntity) e)
                                            .getProfession());
        }
        if (e instanceof net.minecraft.entity.living.mob.hostile.ZombieEntity) {
            final net.minecraft.entity.living.mob.hostile.ZombieEntity zb =
                    (net.minecraft.entity.living.mob.hostile.ZombieEntity) e;
            h = mix(h, (zb.isVillager() ? 0x21L : 0x22L) ^ (zb.isConverting() ? 0x100L : 0L));
        }
        if (e instanceof net.minecraft.entity.living.mob.hostile.GuardianEntity) {
            h =
                    mix(
                            h,
                            ((net.minecraft.entity.living.mob.hostile.GuardianEntity) e).isElder()
                                    ? 0x91L
                                    : 0x92L);
        }
        if (e instanceof net.minecraft.entity.living.mob.SlimeEntity) {
            h = mix(h, ((net.minecraft.entity.living.mob.SlimeEntity) e).getSize());
        }
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.HorseBaseEntity) {
            final net.minecraft.entity.living.mob.passive.animal.HorseBaseEntity hs =
                    (net.minecraft.entity.living.mob.passive.animal.HorseBaseEntity) e;
            h =
                    mix(
                            h,
                            (long) hs.getType() << 24
                                    | (long) hs.getVariant() << 8
                                    | (hs.isSaddled() ? 1L : 0L)
                                    | (hs.hasChest() ? 2L : 0L));
            h = mix(h, hs.getArmor());
        }
        return h == 0L ? 1L : h;
    }

    /**
     * Inputs read by vanilla's render of any living entity: arrows stuck in it and the upside-down
     * flip of a "Dinnerbone"/"Grumm" name.
     */
    static long extras(net.minecraft.entity.living.LivingEntity e, long h) {
        h = mix(h, e.getStuckArrows());
        final String n = e.getName();
        if (n != null && n.length() >= 5) {
            final String t = net.minecraft.text.Formatting.strip(n);
            h = mix(h, "Dinnerbone".equals(t) || "Grumm".equals(t) ? 0x44L : 0x45L);
        }
        return h;
    }

    public static int beginMob(
            net.minecraft.entity.living.LivingEntity e,
            Object model,
            double x,
            double y,
            double z,
            float pt) {
        if (inside || capturing) {
            return NONE;
        }
        if (EntityEngine.posable(model) != 2) {
            return EntityEngine.shadowPosable(model)
                            && e.deathTime == 0
                            && !e.isOnFire()
                            && !e.isInvisible()
                    ? shadowOrSkip(
                            e,
                            otherRec(e),
                            x,
                            y,
                            z,
                            pt,
                            e.isBaby() ? 3.0F : 1.0F,
                            EntityEngine.pureKind(model))
                    : NONE;
        }
        final Rec r = otherRec(e);
        if (strict(r) || e.deathTime != 0 || e.isInvisible() || e.hasVehicle()) {
            forget(r);
            return NONE;
        }
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.tamable.WolfEntity) {
            final net.minecraft.entity.living.mob.passive.animal.tamable.WolfEntity wf =
                    (net.minecraft.entity.living.mob.passive.animal.tamable.WolfEntity) e;
            if (wf.isFurWet()) {
                forget(r);
                return NONE;
            }
        }
        if (e instanceof net.minecraft.entity.living.mob.IronGolemEntity) {
            final net.minecraft.entity.living.mob.IronGolemEntity ig =
                    (net.minecraft.entity.living.mob.IronGolemEntity) e;
            if (ig.handSwingAmount >= 0.01F
                    || ig.prevHandSwingAmount >= 0.01F
                    || ig.getLookingAtVillagerTicks() > 0) {
                forget(r);
                return NONE;
            }
        }
        if (e instanceof net.minecraft.entity.living.mob.hostile.WitchEntity
                && e.getStackInHand() != null) {
            forget(r);
            return NONE;
        }
        if (e instanceof net.minecraft.entity.living.mob.hostile.EndermanEntity) {
            final net.minecraft.entity.living.mob.hostile.EndermanEntity en =
                    (net.minecraft.entity.living.mob.hostile.EndermanEntity) e;
            if (en.isAngry()
                    || en.getCarriedBlock().getBlock().getMaterial()
                            != net.minecraft.block.material.Material.AIR) {
                forget(r);
                return NONE;
            }
        }
        if (e instanceof net.minecraft.entity.living.mob.hostile.CreeperEntity) {
            final net.minecraft.entity.living.mob.hostile.CreeperEntity cr =
                    (net.minecraft.entity.living.mob.hostile.CreeperEntity) e;
            if (cr.isCharged() || cr.getFuseTime(pt) != 0.0F) {
                forget(r);
                return NONE;
            }
        }
        if (e instanceof net.minecraft.entity.living.mob.hostile.GuardianEntity
                        && ((net.minecraft.entity.living.mob.hostile.GuardianEntity) e)
                                .hasBeamTarget()
                || e instanceof net.minecraft.entity.living.mob.hostile.boss.WitherEntity
                        && (((net.minecraft.entity.living.mob.hostile.boss.WitherEntity) e)
                                                .getInvulnerabilityTimer()
                                        > 0
                                || e.getHealth() <= e.getMaxHealth() / 2.0F)
                || e instanceof net.minecraft.entity.living.mob.passive.animal.HorseBaseEntity
                        && e.rider != null
                || e instanceof net.minecraft.entity.living.mob.SlimeEntity
                        && (Math.abs(((net.minecraft.entity.living.mob.SlimeEntity) e).stretch)
                                        > 1.0E-4F
                                || Math.abs(
                                                ((net.minecraft.entity.living.mob.SlimeEntity) e)
                                                        .lastStretch)
                                        > 1.0E-4F)) {
            forget(r);
            return NONE;
        }
        final boolean hurt = e.hurtTime != 0;
        if (e instanceof net.minecraft.entity.living.mob.passive.animal.SheepEntity
                && ((net.minecraft.entity.living.mob.passive.animal.SheepEntity) e).hasCustomName()
                && "jeb_"
                        .equals(
                                ((net.minecraft.entity.living.mob.passive.animal.SheepEntity) e)
                                        .getCustomName())) {
            forget(r);
            return NONE;
        }
        final long look = mobLook(e, r);
        final Legion.Pose pose = livingPose(e, r, pt, 0, swingOf(e, pt), e.isBaby() ? 3.0F : 1.0F);
        if (e instanceof net.minecraft.entity.living.mob.hostile.SkeletonEntity) {
            pose.aim = ((net.minecraft.entity.living.mob.hostile.SkeletonEntity) e).getType() == 1;
        }
        pose.overlay = hurt ? 0.3F : 0.0F;
        if (r.lg != null
                && r.posedReady
                && r.lgLook == look
                && EntityEngine.pureKind(model)
                && ReplayGame.skip(e, x, y, z)) {
            r.liveLu = LegionState.lu;
            r.liveLv = LegionState.lv;
            return REPLAYED;
        }
        final int inst = instanced(e, r, look, x, y, z, pose, hurt, Float.NaN);
        if (inst == REPLAYED) {
            r.liveLu = LegionState.lu;
            r.liveLv = LegionState.lv;
        }
        if (inst < 0 || inst == NONE) {
            return shadowOrSkip(
                    e, r, x, y, z, pt, e.isBaby() ? 3.0F : 1.0F, EntityEngine.pureKind(model));
        }
        return inst;
    }

    public static int beginCart(net.minecraft.entity.Entity e, double x, double y, double z) {
        if (inside || capturing || !(e instanceof net.minecraft.entity.vehicle.MinecartEntity)) {
            return NONE;
        }
        final Rec r = otherRec(e);
        if (e.x != e.prevTickX
                || e.y != e.prevTickY
                || e.z != e.prevTickZ
                || e.yaw != e.prevYaw
                || e.pitch != e.prevPitch
                || e.isOnFire()
                || e.isInvisible()
                || e.hasVehicle()
                || e.rider != null) {
            forget(r);
            return NONE;
        }
        long h = 0xCA27L;
        h = mix(h, Float.floatToRawIntBits(e.yaw));
        h = mix(h, Float.floatToRawIntBits(e.pitch));
        h = mix(h, e.time >> 3);
        final int inst = instanced(e, r, h == 0L ? 1L : h, x, y, z, null, false, Float.NaN);
        return inst >= 0 ? inst : NONE;
    }

    private static Rec held(Object e) {
        final Holder holder = (Holder) e;
        Rec r = (Rec) holder.apex$tableau();
        if (r == null) {
            r = new Rec();
            holder.apex$setTableau(r);
        }
        return r;
    }

    private static String hologramWhy(ArmorStandEntity a) {
        return (a.getStackInHand() != null ? " hand" : "")
                + (a.getArmor(0) != null
                                || a.getArmor(1) != null
                                || a.getArmor(2) != null
                                || a.getArmor(3) != null
                        ? " armor"
                        : "")
                + (a.isCustomNameVisible() ? " named" : "");
    }

    private static boolean equipped(ArmorStandEntity a) {
        return a.getStackInHand() != null
                || a.getArmor(0) != null
                || a.getArmor(1) != null
                || a.getArmor(2) != null
                || a.getArmor(3) != null;
    }

    public static boolean hologram(net.minecraft.entity.Entity e) {
        if ((!(e instanceof ArmorStandEntity)) || !e.isInvisible()) {
            return false;
        }
        final ArmorStandEntity a = (ArmorStandEntity) e;
        if (equipped(a)) {
            return false;
        }
        final Minecraft mc = Minecraft.getInstance();
        return mc.player != null && e.isInvisibleTo(mc.player);
    }

    public static final int NONE = 0, REPLAYED = 1, RECORDING = 2;
    private static final long M = 0x9E3779B97F4A7C15L;

    public static boolean inside;
    private static Rec current;

    private static long mix(long h, long v) {
        h ^= v;
        h *= M;
        return h ^ (h >>> 29);
    }

    private static long rot(long h, Rotation r) {
        if (r == null) {
            return mix(h, 7L);
        }
        h = mix(h, Float.floatToRawIntBits(r.getPitch()));
        h = mix(h, Float.floatToRawIntBits(r.getYaw()));
        return mix(h, Float.floatToRawIntBits(r.getRoll()));
    }

    private static long look(ArmorStandEntity e, Rec r) {
        r.lookBase = 0L;
        if (e.hurtTime != 0 || e.deathTime != 0) {
            return 0L;
        }
        final boolean settled =
                e.bodyYaw == e.prevBodyYaw && e.headYaw == e.prevHeadYaw && e.pitch == e.prevPitch;
        final boolean invisible = e.isInvisible();
        if (invisible) {
            final Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || !e.isInvisibleTo(mc.player)) {
                return 0L;
            }
        }
        r.ench = false;
        long h = 0x7AB1EA5L;
        h =
                mix(
                        h,
                        (invisible ? 1 : 0)
                                | (e.isSmall() ? 2 : 0)
                                | (e.isShowArms() ? 4 : 0)
                                | (e.isBasePlateVisible() ? 8 : 0)
                                | (e.isMarker() ? 16 : 0)
                                | (e.hasVehicle() ? 32 : 0)
                                | (e.isBaby() ? 64 : 0)
                                | (e.isOnFire() ? 128 : 0));
        h = rot(h, e.getHeadRotation());
        h = rot(h, e.getBodyRotation());
        h = rot(h, e.getLeftArmRotation());
        h = rot(h, e.getRightArmRotation());
        h = rot(h, e.getLeftLegRotation());
        h = rot(h, e.getRightLegRotation());
        h = equipment(e, r, h);
        r.lookBase = h == 0L ? 1L : h;
        if (!settled) {
            return 0L;
        }
        h = mix(h, Float.floatToRawIntBits(e.bodyYaw));
        h = mix(h, Float.floatToRawIntBits(e.headYaw));
        h = mix(h, Float.floatToRawIntBits(e.pitch));
        return h == 0L ? 1L : h;
    }

    public static int begin(ArmorStandEntity e, double x, double y, double z) {
        return begin(e, x, y, z, 1.0F);
    }

    public static int begin(ArmorStandEntity e, double x, double y, double z, float pt) {
        if (inside || capturing) {
            return NONE;
        }
        stats();
        try {
            final Rec r = held(e);
            final int tk = dev.apex.Apex.tick;
            if (r.lookTick != tk || r.lookTick == Integer.MIN_VALUE) {
                r.lookTick = tk;
                r.lookVal = look(e, r);
                r.lookBaseVal = r.lookBase;
                r.lookEnch = r.ench;
            }
            r.ench = r.lookEnch;
            final long look = r.lookVal;
            final long key = r.lookBaseVal;
            if (key == 0L || look == 0L && r.ench) {
                return NONE;
            }
            final int inst =
                    instanced(
                            e,
                            r,
                            key,
                            x,
                            y,
                            z,
                            null,
                            false,
                            lerpAngle(e.prevBodyYaw, e.bodyYaw, pt));
            if (inst >= 0) {
                return inst;
            }
            if (r.ench) {
                return NONE;
            }
            GlStateManager.bindTexture(0);
            GlStateManager.color4f(1.0F, 1.0F, 1.0F, 1.0F);
            GlStateManager.blendFuncSeparate(770, 771, 1, 0);
            final int plan = StillCache.wholePlan(r.entry, key, PlayerLod.frame());
            if (plan == StillCache.NONE) {
                return NONE;
            }
            final float yawNow = lerpAngle(e.prevBodyYaw, e.bodyYaw, pt);
            if ((plan == StillCache.REPLAY) && Float.isNaN(r.listYaw)) {
                return NONE;
            }
            GlStateManager.pushMatrix();
            GlStateManager.translatef((float) x, (float) y, (float) z);
            if (plan == StillCache.REPLAY) {
                if (yawNow != r.listYaw) {
                    GlStateManager.rotatef(r.listYaw - yawNow, 0.0F, 1.0F, 0.0F);
                }
                StillCache.wholeReplay(r.entry);
                GlStateManager.popMatrix();
                return REPLAYED;
            }
            if (!StillCache.wholeRecord(r.entry)) {
                GlStateManager.popMatrix();
                return NONE;
            }
            r.listYaw = yawNow;
            current = r;
            inside = true;
            return RECORDING;
        } catch (ClassCastException notHeld) {
            return NONE;
        }
    }

    public static void finish() {
        final Rec r = current;
        current = null;
        inside = false;
        if (r != null) {
            StillCache.wholeFinish(r.entry);
        }
        GlStateManager.popMatrix();
    }
}
