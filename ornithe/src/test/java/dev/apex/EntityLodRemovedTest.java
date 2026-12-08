package dev.apex;

import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class EntityLodRemovedTest {
    /**
     * Vanilla draws every entity part and layer at any distance: no distance or crowd setting may
     * exist.
     */
    @Test
    void noEntityLodSettings() {
        for (String n :
                new String[] {
                    "legionLodBlocks",
                    "playerLayerLodDistance",
                    "playerOverlayLodDistance",
                    "npcFull",
                    "npcMid",
                    "crowdFull",
                    "crowdNear"
                }) {
            assertThrows(NoSuchFieldException.class, () -> ApexConfig.class.getDeclaredField(n), n);
        }
    }

    @Test
    void noTierDecision() {
        assertThrows(
                ClassNotFoundException.class,
                () -> Class.forName("dev.apex.model.RestPose", false, getClass().getClassLoader()));
        assertThrows(
                NoSuchMethodException.class,
                () ->
                        Class.forName("dev.apex.misc.PlayerLod")
                                .getDeclaredMethod("tier", net.minecraft.entity.Entity.class));
    }
}
