package dev.apex.model;

import com.mojang.blaze3d.platform.GlStateManager;
import dev.apex.Apex;
import dev.apex.misc.StreamVbo;
import net.minecraft.client.render.model.ModelPart;
import net.minecraft.client.render.model.entity.PlayerModel;
import net.minecraft.entity.Entity;
import org.lwjgl.opengl.GL11;

import java.util.Map;
import java.util.WeakHashMap;

public final class RestPose {
    private RestPose() {}

    private static final Map<PlayerModel, Integer> LISTS = new WeakHashMap<>();
    private static boolean failed;

    public static boolean draw(PlayerModel m, Entity e) {
        if (failed || dev.apex.misc.Tableau.capturing) {
            return false;
        }
        Integer id = LISTS.get(m);
        if (id == null) {
            id = compile(m, e);
            if (id == null) {
                return false;
            }
            LISTS.put(m, id);
        }
        GlStateManager.callList(id);
        return true;
    }

    private static boolean ready(ModelPart p) {
        if (p == null) {
            return false;
        }
        ((PartState) (Object) p).apex$ensure(0.0625F);
        return ((PartState) (Object) p).apex$compiled();
    }

    private static Integer compile(PlayerModel m, Entity e) {
        if (!ready(m.head) || !ready(m.hat) || !ready(m.body) || !ready(m.rightArm) || !ready(m.leftArm)
                || !ready(m.rightLeg) || !ready(m.leftLeg) | !ready(m.leftSleeve) | !ready(m.rightSleeve)
                | !ready(m.leftPants) | !ready(m.rightPants) | !ready(m.jacket)) {
            return null;
        }
        final boolean sBaby = m.isBaby, sVeh = m.hasVehicle, sSneak = m.sneaking, sBow = m.aimingBow;
        final int sL = m.leftHandItemId, sR = m.rightHandItemId;
        m.isBaby = false;
        m.hasVehicle = false;
        m.sneaking = false;
        m.aimingBow = false;
        m.leftHandItemId = 0;
        m.rightHandItemId = 0;
        final boolean[] vis = {m.leftSleeve.visible, m.rightSleeve.visible, m.leftPants.visible, m.rightPants.visible,
                m.jacket.visible};
        m.leftSleeve.visible = false;
        m.rightSleeve.visible = false;
        m.leftPants.visible = false;
        m.rightPants.visible = false;
        m.jacket.visible = false;
        int list = 0;
        ModelBatch.hold++;
        StreamVbo.compileDepth++;
        try {
            list = GL11.glGenLists(1);
            GL11.glNewList(list, 4864);
            try {
                m.render(e, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0625F);
            } finally {
                GL11.glEndList();
            }
            return list;
        } catch (Throwable t) {
            failed = true;
            Apex.LOG.warn("Rest-pose recording failed, crowd players use the normal path", t);
            return null;
        } finally {
            StreamVbo.compileDepth--;
            ModelBatch.hold--;
            m.isBaby = sBaby;
            m.hasVehicle = sVeh;
            m.sneaking = sSneak;
            m.aimingBow = sBow;
            m.leftHandItemId = sL;
            m.rightHandItemId = sR;
            m.leftSleeve.visible = vis[0];
            m.rightSleeve.visible = vis[1];
            m.leftPants.visible = vis[2];
            m.rightPants.visible = vis[3];
            m.jacket.visible = vis[4];
        }
    }
}
