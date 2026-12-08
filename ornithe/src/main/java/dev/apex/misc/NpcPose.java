package dev.apex.misc;

import dev.apex.Apex;
import dev.apex.model.ModelBatch;
import dev.apex.model.PartState;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;

public final class NpcPose {
    private NpcPose() {}

    private static final class S {
        int list;
        long key;
        int lastUse;
        int churn;
        int churnStart;
        int blockedUntil;
    }

    private static final Map<Integer, S> STATES = new HashMap<>();
    private static boolean failed;

    private static boolean ready(ModelPart p) {
        if (p == null) {
            return false;
        }
        ((PartState) (Object) p).apex$ensure(0.0625F);
        return ((PartState) (Object) p).apex$compiled();
    }

    private static long key(PlayerModel m, float f, float g, float i, float j) {
        long k = System.identityHashCode(m);
        k = k * 1000003L + Float.floatToIntBits(i);
        k = k * 1000003L + Float.floatToIntBits(j);
        k = k * 1000003L + Float.floatToIntBits(f);
        k = k * 1000003L + Float.floatToIntBits(g);
        k =
                k * 1000003L
                        + (m.sneaking ? 1 : 0)
                        + (m.hasVehicle ? 2 : 0)
                        + (m.isBaby ? 4 : 0)
                        + (m.aimingBow ? 8 : 0)
                        + (m.leftSleeve.visible ? 16 : 0)
                        + (m.rightSleeve.visible ? 32 : 0)
                        + (m.leftPants.visible ? 64 : 0)
                        + (m.rightPants.visible ? 128 : 0)
                        + (m.jacket.visible ? 256 : 0)
                        + (m.head.visible ? 512 : 0);
        return k * 1000003L + m.leftHandItemId * 131L + m.rightHandItemId;
    }

    public static boolean draw(
            PlayerModel m, Entity e, float f, float g, float i, float j, float k) {
        if (failed || Tableau.capturing) {
            return false;
        }
        final int frame = PlayerLod.frame();
        final Integer id = e.getNetworkId();
        S s = STATES.get(id);
        if (s == null) {
            s = new S();
            STATES.put(id, s);
        }
        s.lastUse = frame;
        final long key = key(m, f, g, i, j);
        if (s.list != 0 && s.key == key) {
            com.mojang.blaze3d.platform.GlStateManager.callList(s.list);
            return true;
        }
        if (frame < s.blockedUntil
                || !ready(m.head)
                || !ready(m.hat)
                || !ready(m.body)
                || !ready(m.rightArm)
                || !ready(m.leftArm)
                || !ready(m.rightLeg)
                || !ready(m.leftLeg)) {
            return false;
        }
        if (s.list != 0) {
            if (frame - s.churnStart > 120) {
                s.churnStart = frame;
                s.churn = 0;
            }
            if (++s.churn > 6) {
                GL11.glDeleteLists(s.list, 1);
                s.list = 0;
                s.blockedUntil = frame + 120;
                return false;
            }
        }
        ModelBatch.hold++;
        StreamVbo.compileDepth++;
        boolean open = false;
        try {
            if (s.list == 0) {
                s.list = GL11.glGenLists(1);
            }
            GL11.glNewList(s.list, 4865);
            open = true;
            m.render(e, f, g, 0.0F, i, j, k);
            GL11.glEndList();
            open = false;
            s.key = key;
            return true;
        } catch (Throwable t) {
            failed = true;
            if (open) {
                try {
                    GL11.glEndList();
                } catch (Throwable ignored) {
                }
            }
            Apex.LOG.warn("NPC pose recording failed, NPCs use the normal path", t);
            return true;
        } finally {
            StreamVbo.compileDepth--;
            ModelBatch.hold--;
        }
    }

    public static void purge(int frame) {
        if ((frame & 255) != 0 || STATES.isEmpty()) {
            return;
        }
        for (Iterator<S> it = STATES.values().iterator(); it.hasNext(); ) {
            final S s = it.next();
            if (frame - s.lastUse > 600) {
                if (s.list != 0) {
                    GL11.glDeleteLists(s.list, 1);
                }
                it.remove();
            }
        }
    }
}
