package com.approachingdarkness;

import com.approachingdarkness.core.ApproachingDarknessTransformer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicValue;
import org.objectweb.asm.tree.analysis.BasicVerifier;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Runs the ASM transformer against the REAL Minecraft 1.12.2 classes from the
 * Gradle compile classpath (dev-mapped names) and checks the injected sites plus
 * stack verification of every patched method. This is the closest thing to a
 * client startup check that can run without launching the game.
 */
class RealClassTransformerTest {
    private final ApproachingDarknessTransformer transformer = new ApproachingDarknessTransformer();

    @Test
    void patchesTheRealMinecraftWorld() throws Exception {
        byte[] out = transformer.transform("net.minecraft.world.World", "net.minecraft.world.World",
                read("net.minecraft.world.World"));
        ClassNode cn = parse(out);

        MethodNode calc = find(cn, "calculateSkylightSubtracted", "(F)I");
        assertNotNull(calc, "real World.calculateSkylightSubtracted");
        assertEquals(1, countCalls(calc, "com/approachingdarkness/core/DarknessHooks",
                "adjustSkylightSubtracted", "(Ljava/lang/Object;I)I"));
        verify(cn, calc);

        MethodNode sun = find(cn, "getSunBrightnessBody", "(F)F");
        assertNotNull(sun, "real World.getSunBrightnessBody");
        assertEquals(1, countCalls(sun, "com/approachingdarkness/core/DarknessHooks",
                "adjustSunBrightness", "(Ljava/lang/Object;F)F"));
        verify(cn, sun);

        MethodNode getter = find(cn, "getSkylightSubtracted", "()I");
        assertNotNull(getter, "real World.getSkylightSubtracted");
        // Never hook the getter: WorldServer.tick compares it against
        // calculateSkylightSubtracted() to decide whether to update the field.
        for (AbstractInsnNode node = getter.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) node;
                assertTrue(call.owner.startsWith("com/approachingdarkness/") == false,
                        "getSkylightSubtracted must stay vanilla");
            }
        }
    }

    @Test
    void wrapsTheRealRenderGlobalSkyAndClouds() throws Exception {
        String cls = "net.minecraft.client.renderer.RenderGlobal";
        ClassNode cn = parse(transformer.transform(cls, cls, read(cls)));

        MethodNode sky = find(cn, "renderSky", "(FI)V");
        assertNotNull(sky, "real RenderGlobal.renderSky wrapper");
        assertNotNull(find(cn, "renderSky$ad_vanilla", "(FI)V"), "real RenderGlobal.renderSky body");
        assertWrapper(cn, sky, "renderSky", "(FI)V");

        MethodNode clouds = find(cn, "renderClouds", "(FIDDD)V");
        assertNotNull(clouds, "real RenderGlobal.renderClouds wrapper");
        assertNotNull(find(cn, "renderClouds$ad_vanilla", "(FIDDD)V"), "real RenderGlobal.renderClouds body");
        assertWrapper(cn, clouds, "renderClouds", "(FIDDD)V");
    }

    private void assertWrapper(ClassNode cn, MethodNode wrapper, String name, String desc) throws Exception {
        assertEquals(1, countCalls(wrapper, "com/approachingdarkness/client/ClientHooks",
                "shouldSkipSky", "()Z"), name + " calls shouldSkipSky");
        assertEquals(1, countCalls(wrapper, "net/minecraft/client/renderer/RenderGlobal",
                name + "$ad_vanilla", desc), name + " calls its renamed body");
        boolean sawSameFrame = false;
        for (AbstractInsnNode node = wrapper.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node instanceof FrameNode) {
                assertEquals(Opcodes.F_SAME, ((FrameNode) node).type, name + " wrapper frame type");
                sawSameFrame = true;
            }
        }
        assertTrue(sawSameFrame, name + " wrapper has an explicit F_SAME frame");
        verify(cn, wrapper);
    }

    @Test
    void patchesTheRealEntityRendererLightmap() throws Exception {
        String cls = "net.minecraft.client.renderer.EntityRenderer";
        ClassNode cn = parse(transformer.transform(cls, cls, read(cls)));
        MethodNode mn = find(cn, "updateLightmap", "(F)V");
        assertNotNull(mn, "real EntityRenderer.updateLightmap");
        int scale = countCalls(mn, "com/approachingdarkness/client/ClientHooks", "lightScale", "(F)F");
        int offset = countCalls(mn, "com/approachingdarkness/client/ClientHooks", "lightOffset", "(F)F");
        System.out.println("[RealClassTransformerTest] real updateLightmap constants: scale=" + scale
                + " offset=" + offset);
        assertTrue(scale >= 7, "expected at least 7 scale constants (0.95 + 6x 0.96), got " + scale);
        assertTrue(offset >= 7, "expected at least 7 offset constants (0.05 + 6x 0.03), got " + offset);
        assertEquals(scale, offset, "every scale constant has a matching offset constant");
        verify(cn, mn);
    }

    // ---------------------------------------------------------------- helpers

    private static byte[] read(String className) throws Exception {
        String resource = "/" + className.replace('.', '/') + ".class";
        InputStream in = ApproachingDarknessTransformer.class.getResourceAsStream(resource);
        assertNotNull(in, "classpath resource " + resource + " (is the Minecraft dependency on the test classpath?)");
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) >= 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        } finally {
            in.close();
        }
    }

    private static ClassNode parse(byte[] bytes) {
        ClassNode cn = new ClassNode();
        new ClassReader(bytes).accept(cn, 0);
        return cn;
    }

    private static MethodNode find(ClassNode cn, String name, String desc) {
        for (MethodNode mn : cn.methods) {
            if (mn.name.equals(name) && mn.desc.equals(desc)) {
                return mn;
            }
        }
        return null;
    }

    private static int countCalls(MethodNode mn, String owner, String name, String desc) {
        int count = 0;
        for (AbstractInsnNode node = mn.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) node;
                if (call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(desc)) {
                    count++;
                }
            }
        }
        return count;
    }

    private static void verify(ClassNode cn, MethodNode mn) throws Exception {
        Analyzer<BasicValue> analyzer = new Analyzer<BasicValue>(new BasicVerifier());
        analyzer.analyze(cn.name, mn);
    }
}
