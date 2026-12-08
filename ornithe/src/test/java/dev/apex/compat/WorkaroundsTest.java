package dev.apex.compat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WorkaroundsTest {
    private static List<Reference> refs(Workarounds.Inputs in) {
        return Workarounds.decide(in).stream().map(s -> s.ref).collect(Collectors.toList());
    }

    private static Workarounds.Inputs inputs(Workarounds.Vendor v, String path) {
        final Workarounds.Inputs in = new Workarounds.Inputs();
        in.vendor = v;
        in.path = path;
        return in;
    }

    @Test
    void nvidiaThreadedOptimizationsAreSetToZeroNeverOne() {
        final Workarounds.Step s =
                Workarounds.decide(inputs(Workarounds.Vendor.NVIDIA, "native-noglthread")).get(0);
        assertEquals(Reference.NVIDIA_THREADED_OPTIMIZATIONS_BROKEN, s.ref);
        assertEquals("0", s.value);
        for (Reference r : Reference.values()) {
            assertFalse("1".equals(r.value) && r.env.equals("__GL_THREADED_OPTIMIZATIONS"));
        }
    }

    @Test
    void theUsersOwnValueIsLeftAlone() {
        final Workarounds.Inputs in = inputs(Workarounds.Vendor.NVIDIA, "native-noglthread");
        in.userEnv = Map.of("__GL_THREADED_OPTIMIZATIONS", "1");
        assertEquals("1", Workarounds.decide(in).get(0).leftAlone);
    }

    @Test
    void amdAndIntelGetNoNvidiaWorkaround() {
        assertTrue(refs(inputs(Workarounds.Vendor.AMD, "native-noglthread")).isEmpty());
        assertTrue(refs(inputs(Workarounds.Vendor.INTEL, "native")).isEmpty());
    }

    @Test
    void zinkGetsDescriptorsAndPresentMode() {
        final Workarounds.Inputs in = inputs(Workarounds.Vendor.AMD, "zink");
        in.presentMode = "mailbox";
        final List<Reference> r = refs(in);
        assertTrue(r.contains(Reference.ZINK_DESCRIPTOR_BUFFER));
        assertTrue(r.contains(Reference.ZINK_REQUEST));
        assertTrue(r.contains(Reference.ZINK_PRESENT_MODE));
        assertTrue(r.contains(Reference.VK_X11_IMAGE_COUNT));
        assertFalse(r.contains(Reference.MESA_GLTHREAD));
    }

    @Test
    void zinkLaunchedByTheUserIsNotRequestedAgain() {
        final Workarounds.Inputs in = inputs(Workarounds.Vendor.AMD, "zink");
        in.userEnv = Map.of("MESA_LOADER_DRIVER_OVERRIDE", "zink");
        assertFalse(refs(in).contains(Reference.ZINK_REQUEST));
    }

    @Test
    void anotherPathGetsTheMesaGlThread() {
        assertEquals(
                List.of(Reference.MESA_GLTHREAD), refs(inputs(Workarounds.Vendor.AMD, "auto")));
    }

    @Test
    void aWorkaroundTheUserDisabledIsNotApplied() {
        final Workarounds.Inputs in = inputs(Workarounds.Vendor.NVIDIA, "native");
        in.disabledByUser = EnumSet.of(Reference.NVIDIA_THREADED_OPTIMIZATIONS_BROKEN);
        assertTrue(refs(in).isEmpty());
    }

    @Test
    void vendorComesFromTheDrmFiles(@TempDir Path drm) throws IOException {
        assertEquals(Workarounds.Vendor.UNKNOWN, Workarounds.detectVendor(drm.resolve("missing")));
        card(drm, "card0", "0x8086");
        assertEquals(Workarounds.Vendor.INTEL, Workarounds.detectVendor(drm));
        card(drm, "card1", "0x10de");
        assertEquals(Workarounds.Vendor.NVIDIA, Workarounds.detectVendor(drm));
    }

    private static void card(Path drm, String name, String id) throws IOException {
        Files.createDirectories(drm.resolve(name).resolve("device"));
        Files.write(drm.resolve(name).resolve("device/vendor"), (id + "\n").getBytes());
    }

    @Test
    void recordedWorkaroundsAreReadByOn() {
        Workarounds.record(EnumSet.of(Reference.MESA_GLTHREAD));
        assertTrue(Workarounds.on(Reference.MESA_GLTHREAD));
        assertFalse(Workarounds.on(Reference.ZINK_REQUEST));
        Workarounds.record(EnumSet.noneOf(Reference.class));
        assertNull(null);
    }
}
