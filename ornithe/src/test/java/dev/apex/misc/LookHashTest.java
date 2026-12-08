package dev.apex.misc;

import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.util.function.Consumer;
import java.util.function.Function;
import net.jqwik.api.Example;
import net.minecraft.Bootstrap;
import net.minecraft.entity.living.LivingEntity;
import net.minecraft.entity.living.mob.hostile.SkeletonEntity;
import net.minecraft.entity.living.mob.hostile.ZombieEntity;
import net.minecraft.entity.living.mob.passive.VillagerEntity;
import net.minecraft.entity.living.mob.passive.animal.PigEntity;
import net.minecraft.entity.living.mob.passive.animal.SheepEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;

/**
 * FIX P1.24: every input vanilla's render reads must change the look hash, or a replayed record
 * shows a stale look.
 */
class LookHashTest {
    static {
        Bootstrap.init();
    }

    /** A world nobody initialised: entities only read its client flag and random here. */
    private static final net.minecraft.world.World WORLD = world();

    private static net.minecraft.world.World world() {
        try {
            final java.lang.reflect.Field u = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            u.setAccessible(true);
            final sun.misc.Unsafe un = (sun.misc.Unsafe) u.get(null);
            final net.minecraft.world.World w =
                    (net.minecraft.world.World)
                            un.allocateInstance(net.minecraft.client.world.ClientWorld.class);
            un.putObject(
                    w,
                    un.objectFieldOffset(net.minecraft.world.World.class.getField("dimension")),
                    un.allocateInstance(net.minecraft.world.dimension.OverworldDimension.class));
            un.putObject(
                    w,
                    un.objectFieldOffset(net.minecraft.world.World.class.getField("random")),
                    new java.util.Random(1L));
            return w;
        } catch (ReflectiveOperationException x) {
            throw new IllegalStateException(x);
        }
    }

    private static <T extends LivingEntity> void differs(
            String what, Function<net.minecraft.world.World, T> make, Consumer<T> change) {
        final T a = make.apply(WORLD);
        final T b = make.apply(WORLD);
        change.accept(b);
        assertNotEquals(
                Tableau.mobLook(a, new Tableau.Rec()), Tableau.mobLook(b, new Tableau.Rec()), what);
    }

    @Example
    void everyRenderInputChangesTheHash() {
        differs("saddle", PigEntity::new, p -> p.setSaddled(true));
        differs("villager profession", VillagerEntity::new, v -> v.setProfession(3));
        differs("zombie villager", ZombieEntity::new, z -> z.setType(true));
        differs(
                "zombie converting",
                ZombieEntity::new,
                z -> z.getDataTracker().update(14, (byte) 1));
        differs("stuck arrows", PigEntity::new, p -> p.setStuckArrows(2));
        differs("Dinnerbone", PigEntity::new, p -> p.setCustomName("Dinnerbone"));
        differs("Grumm", PigEntity::new, p -> p.setCustomName("Grumm"));
        differs(
                "held item",
                ZombieEntity::new,
                z -> z.setEquipmentStack(0, new ItemStack(Item.byId(276))));
        differs(
                "armour",
                ZombieEntity::new,
                z -> z.setEquipmentStack(4, new ItemStack(Item.byId(298))));
        differs("baby", ZombieEntity::new, z -> z.setBaby(true));
        differs("sheep colour", SheepEntity::new, s -> s.setColor(net.minecraft.item.DyeColor.RED));
        differs("sheep sheared", SheepEntity::new, s -> s.setSheared(true));
        differs("skeleton type", SkeletonEntity::new, s -> s.setType(1));
    }
}
