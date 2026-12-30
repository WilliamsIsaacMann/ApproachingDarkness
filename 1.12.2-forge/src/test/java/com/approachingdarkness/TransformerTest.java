package com.approachingdarkness;

import com.approachingdarkness.core.ApproachingDarknessTransformer;
import org.junit.jupiter.api.Test;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.BasicValue;
import org.objectweb.asm.tree.analysis.BasicVerifier;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Drives the ASM transformer against synthetic class files shaped like the
 * 1.12.2 targets (both MCP and SRG method names), so the bytecode injection is
 * verified without launching the game.
 */
class TransformerTest {
    private static final int V1_8 = Opcodes.V1_8;

    private final ApproachingDarknessTransformer transformer = new ApproachingDarknessTransformer();

    @Test
    void worldHooksAreInjectedWithMcpNames() throws Exception {
        byte[] out = transformer.transform("net.minecraft.world.World", "net.minecraft.world.World",
                fakeWorld("calculateSkylightSubtracted", "getSkylightSubtracted"));
        assertWorldHooks(out);
    }

    @Test
    void worldHooksAreInjectedWithSrgNames() throws Exception {
        byte[] out = transformer.transform("net.minecraft.world.World", "net.minecraft.world.World",
                fakeWorld("func_72967_a", "func_175657_ab"));
        assertWorldHooks(out);
    }

    private void assertWorldHooks(byte[] out) throws Exception {
        ClassNode cn = parse(out);
        MethodNode calc = find(cn, "(F)I");
        assertNotNull(calc, "calculateSkylightSubtracted");
        assertTrue(countCalls(calc, "com/approachingdarkness/core/DarknessHooks",
                "adjustSkylightSubtracted", "(Ljava/lang/Object;I)I") == 1);
        // The getter MUST stay vanilla: WorldServer.tick compares calculateSkylightSubtracted()
        // with the real field value and writes the field only when they differ.
        MethodNode getter = find(cn, "()I");
        assertNotNull(getter, "getSkylightSubtracted");
        assertFalse(countCalls(getter, "com/approachingdarkness/core/DarknessHooks",
                "adjustSkylightSubtracted", "(Ljava/lang/Object;I)I") > 0);
        assertFalse(hasCall(getter, "com/approachingdarkness/core/DarknessHooks", "adjustSkylightGetter"));
        MethodNode sun = find(cn, "getSunBrightnessBody", "(F)F");
        assertNotNull(sun, "getSunBrightnessBody");
        assertTrue(countCalls(sun, "com/approachingdarkness/core/DarknessHooks",
                "adjustSunBrightness", "(Ljava/lang/Object;F)F") == 1);
        verifyWithAnalyzer(cn);
    }

    @Test
    void renderGlobalGetsSkipWrappersWithMcpNames() throws Exception {
        byte[] out = transformer.transform("net.minecraft.client.renderer.RenderGlobal",
                "net.minecraft.client.renderer.RenderGlobal",
                fakeRenderGlobal("renderSky", "renderClouds"));
        assertRenderGlobalWrapped(out, "renderSky", "renderClouds");
    }

    @Test
    void renderGlobalGetsSkipWrappersWithSrgNames() throws Exception {
        byte[] out = transformer.transform("net.minecraft.client.renderer.RenderGlobal",
                "net.minecraft.client.renderer.RenderGlobal",
                fakeRenderGlobal("func_174976_a", "func_180447_b"));
        assertRenderGlobalWrapped(out, "func_174976_a", "func_180447_b");
    }

    private void assertRenderGlobalWrapped(byte[] out, String skyName, String cloudsName) throws Exception {
        ClassNode cn = parse(out);
        // wrapper keeps the original (MCP or SRG) name, original body moved to <name>$ad_vanilla
        assertNotNull(find(cn, skyName, "(FI)V"), skyName + " wrapper");
        assertNotNull(find(cn, skyName + "$ad_vanilla", "(FI)V"), skyName + " original");
        assertNotNull(find(cn, cloudsName, "(FIDDD)V"), cloudsName + " wrapper");
        assertNotNull(find(cn, cloudsName + "$ad_vanilla", "(FIDDD)V"), cloudsName + " original");

        assertWrapper(cn, skyName, "(FI)V");
        assertWrapper(cn, cloudsName, "(FIDDD)V");
        verifyWithAnalyzer(cn);
    }

    private void assertWrapper(ClassNode cn, String name, String desc) {
        MethodNode wrapper = find(cn, name, desc);
        assertNotNull(wrapper);
        boolean sawHook = false;
        boolean sawFrame = false;
        boolean sawCallToOriginal = false;
        for (AbstractInsnNode node = wrapper.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) node;
                if (call.owner.equals("com/approachingdarkness/client/ClientHooks")
                        && call.name.equals("shouldSkipSky") && call.desc.equals("()Z")) {
                    sawHook = true;
                }
                if (call.owner.equals("net/minecraft/client/renderer/RenderGlobal")
                        && call.name.equals(name + "$ad_vanilla") && call.desc.equals(desc)) {
                    sawCallToOriginal = true;
                }
            }
            if (node instanceof FrameNode) {
                assertTrue(((FrameNode) node).type == Opcodes.F_SAME, "wrapper frame must be F_SAME");
                sawFrame = true;
            }
        }
        assertTrue(sawHook, name + " must check ClientHooks.shouldSkipSky()");
        assertTrue(sawFrame, name + " wrapper must carry an F_SAME stack map frame");
        assertTrue(sawCallToOriginal, name + " wrapper must call its renamed body");
    }

    @Test
    void entityRendererLightmapConstantsAreWrappedWithMcpNames() throws Exception {
        byte[] out = transformer.transform("net.minecraft.client.renderer.EntityRenderer",
                "net.minecraft.client.renderer.EntityRenderer",
                fakeEntityRenderer("updateLightmap"));
        assertEntityRendererPatched(out);
    }

    @Test
    void entityRendererLightmapConstantsAreWrappedWithSrgNames() throws Exception {
        byte[] out = transformer.transform("net.minecraft.client.renderer.EntityRenderer",
                "net.minecraft.client.renderer.EntityRenderer",
                fakeEntityRenderer("func_78472_g"));
        assertEntityRendererPatched(out);
    }

    private void assertEntityRendererPatched(byte[] out) throws Exception {
        ClassNode cn = parse(out);
        MethodNode mn = find(cn, "(F)V");
        assertNotNull(mn);
        assertEquals(3, countCalls(mn, "com/approachingdarkness/client/ClientHooks",
                "lightScale", "(F)F"));
        assertEquals(3, countCalls(mn, "com/approachingdarkness/client/ClientHooks",
                "lightOffset", "(F)F"));
        // unchanged constants must not get hooks after them
        int untouched = 0;
        for (AbstractInsnNode node = mn.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node instanceof LdcInsnNode && ((LdcInsnNode) node).cst instanceof Float) {
                float f = ((Float) ((LdcInsnNode) node).cst).floatValue();
                if (f == 0.65F || f == 0.35F) {
                    AbstractInsnNode next = node.getNext();
                    assertFalse(next instanceof MethodInsnNode, "0.65/0.35 must stay untouched");
                    untouched++;
                }
            }
        }
        assertEquals(2, untouched);
        verifyWithAnalyzer(cn);
    }

    @Test
    void unrelatedClassIsReturnedUntouched() {
        byte[] bytes = emptyClass("net/minecraft/world/SomeOtherClass", "foo", "()V");
        byte[] out = transformer.transform("net.minecraft.world.SomeOtherClass",
                "net.minecraft.world.SomeOtherClass", bytes);
        assertSame(bytes, out);
    }

    // ------------------------------------------------------------- fake classes

    private static byte[] fakeWorld(String calcSkyName, String getSkyName) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(V1_8, Opcodes.ACC_PUBLIC, "net/minecraft/world/World", null, "java/lang/Object", null);
        ctor(cw);
        MethodVisitor calc = cw.visitMethod(Opcodes.ACC_PUBLIC, calcSkyName, "(F)I", null, null);
        calc.visitCode();
        calc.visitInsn(Opcodes.ICONST_0);
        calc.visitInsn(Opcodes.IRETURN);
        calc.visitMaxs(0, 0);
        calc.visitEnd();

        MethodVisitor get = cw.visitMethod(Opcodes.ACC_PUBLIC, getSkyName, "()I", null, null);
        get.visitCode();
        get.visitInsn(Opcodes.ICONST_0);
        get.visitInsn(Opcodes.IRETURN);
        get.visitMaxs(0, 0);
        get.visitEnd();

        MethodVisitor sun = cw.visitMethod(Opcodes.ACC_PUBLIC, "getSunBrightnessBody", "(F)F", null, null);
        sun.visitCode();
        sun.visitLdcInsn(0.2F);
        sun.visitInsn(Opcodes.FRETURN);
        sun.visitMaxs(0, 0);
        sun.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] fakeRenderGlobal(String renderSkyName, String renderCloudsName) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(V1_8, Opcodes.ACC_PUBLIC, "net/minecraft/client/renderer/RenderGlobal", null,
                "java/lang/Object", null);
        ctor(cw);
        MethodVisitor sky = cw.visitMethod(Opcodes.ACC_PUBLIC, renderSkyName, "(FI)V", null, null);
        sky.visitCode();
        sky.visitInsn(Opcodes.RETURN);
        sky.visitMaxs(0, 0);
        sky.visitEnd();

        MethodVisitor clouds = cw.visitMethod(Opcodes.ACC_PUBLIC, renderCloudsName, "(FIDDD)V", null, null);
        clouds.visitCode();
        clouds.visitInsn(Opcodes.RETURN);
        clouds.visitMaxs(0, 0);
        clouds.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] fakeEntityRenderer(String updateLightmapName) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(V1_8, Opcodes.ACC_PUBLIC, "net/minecraft/client/renderer/EntityRenderer", null,
                "java/lang/Object", null);
        ctor(cw);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PRIVATE, updateLightmapName, "(F)V", null, null);
        mv.visitCode();
        // Mirrors the 1.12.2 lightmap constants: two 0.96/0.03 pairs (one block + one
        // final gamma pair) plus one 0.95/0.05 pair; 0.65/0.35 must stay untouched.
        mv.visitLdcInsn(0.95F);
        mv.visitInsn(Opcodes.POP);
        mv.visitLdcInsn(0.05F);
        mv.visitInsn(Opcodes.POP);
        mv.visitLdcInsn(0.65F);
        mv.visitInsn(Opcodes.POP);
        mv.visitLdcInsn(0.35F);
        mv.visitInsn(Opcodes.POP);
        for (int i = 0; i < 2; i++) {
            mv.visitLdcInsn(0.96F);
            mv.visitInsn(Opcodes.POP);
            mv.visitLdcInsn(0.03F);
            mv.visitInsn(Opcodes.POP);
        }
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();

        cw.visitEnd();
        return cw.toByteArray();
    }

    private static byte[] emptyClass(String internalName, String methodName, String desc) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cw.visit(V1_8, Opcodes.ACC_PUBLIC, internalName, null, "java/lang/Object", null);
        ctor(cw);
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, methodName, desc, null, null);
        mv.visitCode();
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
        cw.visitEnd();
        return cw.toByteArray();
    }

    private static void ctor(ClassWriter cw) {
        MethodVisitor mv = cw.visitMethod(Opcodes.ACC_PUBLIC, "<init>", "()V", null, null);
        mv.visitCode();
        mv.visitVarInsn(Opcodes.ALOAD, 0);
        mv.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        mv.visitInsn(Opcodes.RETURN);
        mv.visitMaxs(0, 0);
        mv.visitEnd();
    }

    // ---------------------------------------------------------------- utilities

    private static ClassNode parse(byte[] bytes) {
        ClassNode cn = new ClassNode();
        new ClassReader(bytes).accept(cn, 0);
        return cn;
    }

    private static MethodNode find(ClassNode cn, String desc) {
        for (MethodNode mn : cn.methods) {
            if (mn.desc.equals(desc) && !mn.name.contains("$ad_vanilla")) {
                return mn;
            }
        }
        return null;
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

    private static boolean hasCall(MethodNode mn, String owner, String name) {
        for (AbstractInsnNode node = mn.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node instanceof MethodInsnNode) {
                MethodInsnNode call = (MethodInsnNode) node;
                if (call.owner.equals(owner) && call.name.equals(name)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void verifyWithAnalyzer(ClassNode cn) throws Exception {
        for (MethodNode mn : cn.methods) {
            Analyzer<BasicValue> analyzer = new Analyzer<BasicValue>(new BasicVerifier());
            analyzer.analyze(cn.name, mn);
        }
    }
}
