package com.approachingdarkness.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LabelNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.util.ArrayList;
import java.util.List;

/**
 * Tiny ASM coremod transformer for Approaching Darkness (1.12.2 Forge).
 *
 * <p>The core plugin uses {@code @SortingIndex(1001)} so it is injected after
 * Forge's {@code FMLDeobfTweaker} (order 1000), which registers the
 * deobfuscation transformer. In production this transformer therefore sees
 * deobfuscated class names and SRG member names ({@code func_...}); in a
 * development environment it sees MCP names. Every target accepts both
 * spellings.</p>
 *
 * <p>Injected hooks:</p>
 * <ul>
 *   <li>{@code World.calculateSkylightSubtracted(F)I} (func_72967_a): post-process
 *       the returned int through {@link DarknessHooks}. {@code WorldServer.tick}
 *       compares this with the real {@code getSkylightSubtracted()} field and
 *       stores the result, so the skylight subtraction field itself becomes 15
 *       (do NOT hook the getter: that would hide the change from the tick sync
 *       and the field would never update).</li>
 *   <li>{@code World.getSunBrightnessBody(F)F} (Forge-added, same name in both):
 *       post-process the returned float through {@link DarknessHooks}.</li>
 *   <li>{@code RenderGlobal.renderSky(FI)V} (func_174976_a) and
 *       {@code RenderGlobal.renderClouds(FIDDD)V} (func_180447_b): the original
 *       method is renamed and a small wrapper skips it while
 *       {@code ClientHooks.shouldSkipSky()} is true.</li>
 *   <li>{@code EntityRenderer.updateLightmap(F)V} (func_78472_g): inserts
 *       {@code ClientHooks.lightScale(F)F} after the float constants
 *       0.95F/0.96F and {@code ClientHooks.lightOffset(F)F} after 0.05F/0.03F.</li>
 * </ul>
 */
public final class ApproachingDarknessTransformer implements IClassTransformer {
    private static final String WORLD = "net/minecraft/world/World";
    private static final String RENDER_GLOBAL = "net/minecraft/client/renderer/RenderGlobal";
    private static final String ENTITY_RENDERER = "net/minecraft/client/renderer/EntityRenderer";

    private static final String HOOKS = "com/approachingdarkness/core/DarknessHooks";
    private static final String CLIENT_HOOKS = "com/approachingdarkness/client/ClientHooks";

    private static final String TAG = "[ApproachingDarkness/ASM] ";

    // World targets: MCP name, SRG name, descriptor
    private static final String[] CALC_SKYLIGHT = {"calculateSkylightSubtracted", "func_72967_a", "(F)I"};
    private static final String[] SUN_BRIGHTNESS = {"getSunBrightnessBody", "getSunBrightnessBody", "(F)F"};

    // RenderGlobal targets
    private static final String[] RENDER_SKY = {"renderSky", "func_174976_a", "(FI)V"};
    private static final String[] RENDER_CLOUDS = {"renderClouds", "func_180447_b", "(FIDDD)V"};

    // EntityRenderer target
    private static final String[] UPDATE_LIGHTMAP = {"updateLightmap", "func_78472_g", "(F)V"};

    public ApproachingDarknessTransformer() {
        System.out.println(TAG + "transformer created");
    }

    @Override
    public byte[] transform(String name, String transformedName, byte[] basicClass) {
        if (basicClass == null) {
            return null;
        }
        String className = transformedName != null ? transformedName : name;
        if (className == null) {
            return basicClass;
        }
        String slash = className.replace('.', '/');
        try {
            if (WORLD.equals(slash)) {
                return patchWorld(className, basicClass);
            }
            if (RENDER_GLOBAL.equals(slash)) {
                return patchRenderGlobal(className, basicClass);
            }
            if (ENTITY_RENDERER.equals(slash)) {
                return patchEntityRenderer(className, basicClass);
            }
        } catch (Throwable t) {
            System.err.println(TAG + "FAILED patching " + className + ": " + t);
            t.printStackTrace();
        }
        return basicClass;
    }

    // ------------------------------------------------------------------ World

    private byte[] patchWorld(String className, byte[] basicClass) {
        ClassNode cn = read(basicClass);
        boolean calc = hookIntReturn(cn, CALC_SKYLIGHT, "adjustSkylightSubtracted", "skylight subtraction") > 0;
        boolean sun = hookFloatReturn(cn, SUN_BRIGHTNESS, "adjustSunBrightness", "sun brightness") > 0;

        System.out.println(TAG + "patched World (" + ((calc ? 1 : 0) + (sun ? 1 : 0))
                + "/2 targets): " + className + " skylightSubtraction=" + calc
                + " sunBrightness=" + sun);
        return write(cn);
    }

    /**
     * Finds an int-returning method and inserts a post-hook before every IRETURN.
     * Stack at IRETURN: [int]. We transform it to [this, int] with ALOAD 0 + SWAP
     * and call a (Object, int) -> int hook.
     */
    private static int hookIntReturn(ClassNode cn, String[] target, String hookMethod, String what) {
        MethodNode mn = findMethod(cn, target);
        if (mn == null) {
            System.out.println(TAG + "WARNING: World." + target[0] + " " + target[2] + " (" + what + ") not found");
            return 0;
        }
        int count = 0;
        List<AbstractInsnNode> returns = new ArrayList<AbstractInsnNode>();
        for (AbstractInsnNode node = mn.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node.getOpcode() == Opcodes.IRETURN) {
                returns.add(node);
            }
        }
        for (AbstractInsnNode ret : returns) {
            InsnList ins = new InsnList();
            ins.add(new VarInsnNode(Opcodes.ALOAD, 0));
            ins.add(new InsnNode(Opcodes.SWAP));
            ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, hookMethod,
                    "(Ljava/lang/Object;I)I", false));
            mn.instructions.insertBefore(ret, ins);
            count++;
        }
        System.out.println(TAG + "patched World." + mn.name + " (" + what + "): " + count + " return(s)");
        return count > 0 ? 1 : 0;
    }

    /**
     * Finds a float-returning method and inserts a (float) -> float post-hook
     * before every FRETURN. Stack stays [float].
     */
    /**
     * Finds a float-returning instance method and inserts a post-hook before
     * every FRETURN. Stack at FRETURN: [float]. We transform it to [this, float]
     * with ALOAD 0 + SWAP and call a (Object, float) -> float hook.
     */
    private static int hookFloatReturn(ClassNode cn, String[] target, String hookMethod, String what) {
        MethodNode mn = findMethod(cn, target);
        if (mn == null) {
            System.out.println(TAG + "WARNING: World." + target[0] + " " + target[2] + " (" + what
                    + ") not found");
            return 0;
        }
        int count = 0;
        List<AbstractInsnNode> returns = new ArrayList<AbstractInsnNode>();
        for (AbstractInsnNode node = mn.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node.getOpcode() == Opcodes.FRETURN) {
                returns.add(node);
            }
        }
        for (AbstractInsnNode ret : returns) {
            InsnList ins = new InsnList();
            ins.add(new VarInsnNode(Opcodes.ALOAD, 0));
            ins.add(new InsnNode(Opcodes.SWAP));
            ins.add(new MethodInsnNode(Opcodes.INVOKESTATIC, HOOKS, hookMethod,
                    "(Ljava/lang/Object;F)F", false));
            mn.instructions.insertBefore(ret, ins);
            count++;
        }
        System.out.println(TAG + "patched World." + mn.name + " (" + what + "): " + count + " return(s)");
        return count > 0 ? 1 : 0;
    }

    // ----------------------------------------------------------- RenderGlobal

    private byte[] patchRenderGlobal(String className, byte[] basicClass) {
        ClassNode cn = read(basicClass);
        boolean sky = wrapSkipMethod(cn, RENDER_SKY, "renderSky");
        boolean clouds = wrapSkipMethod(cn, RENDER_CLOUDS, "renderClouds");
        System.out.println(TAG + "patched RenderGlobal (" + (sky && clouds ? "2/2" : (sky || clouds ? "1/2" : "0/2"))
                + " targets): " + className + " renderSky=" + sky + " renderClouds=" + clouds);
        return write(cn);
    }

    /**
     * Renames the original method to {@code <name>$ad_vanilla} and installs a
     * wrapper under the original name:
     *
     * <pre>
     *   if (ClientHooks.shouldSkipSky()) return;
     *   original(args...);
     * </pre>
     *
     * The wrapper has a single explicit StackMapTable F_SAME frame for its
     * branch target, so the class verifies without needing COMPUTE_FRAMES.
     */
    private static boolean wrapSkipMethod(ClassNode cn, String[] target, String label) {
        MethodNode mn = findMethod(cn, target);
        if (mn == null) {
            System.out.println(TAG + "WARNING: RenderGlobal." + target[0] + " " + target[2]
                    + " not found (client-only class may be stripped on a dedicated server)");
            return false;
        }
        if (mn.name.endsWith("$ad_vanilla")) {
            return true; // already patched
        }
        String originalName = mn.name;
        String desc = mn.desc;
        int access = mn.access & ~(Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE);
        String renamed = originalName + "$ad_vanilla";
        mn.name = renamed;

        MethodNode wrapper = new MethodNode(access, originalName, desc, null, null);
        LabelNode real = new LabelNode();
        InsnList il = wrapper.instructions;
        il.add(new MethodInsnNode(Opcodes.INVOKESTATIC, CLIENT_HOOKS, "shouldSkipSky", "()Z", false));
        il.add(new JumpInsnNode(Opcodes.IFEQ, real));
        il.add(new InsnNode(Opcodes.RETURN));
        il.add(real);
        il.add(new FrameNode(Opcodes.F_SAME, 0, null, 0, null));
        il.add(new VarInsnNode(Opcodes.ALOAD, 0));
        int slot = 1;
        for (Type arg : Type.getArgumentTypes(desc)) {
            switch (arg.getSort()) {
                case Type.BOOLEAN:
                case Type.BYTE:
                case Type.CHAR:
                case Type.SHORT:
                case Type.INT:
                    il.add(new VarInsnNode(Opcodes.ILOAD, slot));
                    break;
                case Type.FLOAT:
                    il.add(new VarInsnNode(Opcodes.FLOAD, slot));
                    break;
                case Type.LONG:
                    il.add(new VarInsnNode(Opcodes.LLOAD, slot));
                    break;
                case Type.DOUBLE:
                    il.add(new VarInsnNode(Opcodes.DLOAD, slot));
                    break;
                default:
                    il.add(new VarInsnNode(Opcodes.ALOAD, slot));
                    break;
            }
            slot += arg.getSize();
        }
        il.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, cn.name, renamed, desc, false));
        il.add(new InsnNode(Opcodes.RETURN));
        cn.methods.add(wrapper);
        System.out.println(TAG + "wrapped RenderGlobal." + originalName + desc + " -> " + renamed
                + " (skip while new-moon blackout) [" + label + "]");
        return true;
    }

    // --------------------------------------------------------- EntityRenderer

    private byte[] patchEntityRenderer(String className, byte[] basicClass) {
        ClassNode cn = read(basicClass);
        MethodNode mn = findMethod(cn, UPDATE_LIGHTMAP);
        if (mn == null) {
            System.out.println(TAG + "WARNING: EntityRenderer." + UPDATE_LIGHTMAP[0] + " "
                    + UPDATE_LIGHTMAP[2] + " not found (client-only class may be stripped on a dedicated server)");
            return write(cn);
        }
        List<LdcInsnNode> scaleConstants = new ArrayList<LdcInsnNode>();
        List<LdcInsnNode> offsetConstants = new ArrayList<LdcInsnNode>();
        for (AbstractInsnNode node = mn.instructions.getFirst(); node != null; node = node.getNext()) {
            if (node instanceof LdcInsnNode) {
                Object cst = ((LdcInsnNode) node).cst;
                if (cst instanceof Float) {
                    float value = ((Float) cst).floatValue();
                    if (value == 0.95F || value == 0.96F) {
                        scaleConstants.add((LdcInsnNode) node);
                    } else if (value == 0.05F || value == 0.03F) {
                        offsetConstants.add((LdcInsnNode) node);
                    }
                }
            }
        }
        for (LdcInsnNode node : scaleConstants) {
            mn.instructions.insert(node, new MethodInsnNode(Opcodes.INVOKESTATIC, CLIENT_HOOKS,
                    "lightScale", "(F)F", false));
        }
        for (LdcInsnNode node : offsetConstants) {
            mn.instructions.insert(node, new MethodInsnNode(Opcodes.INVOKESTATIC, CLIENT_HOOKS,
                    "lightOffset", "(F)F", false));
        }
        int total = scaleConstants.size() + offsetConstants.size();
        System.out.println(TAG + "patched EntityRenderer." + mn.name + " (" + className + "): "
                + scaleConstants.size() + " scale + " + offsetConstants.size() + " offset constants = "
                + total + " (expected 14 in 1.12.2)");
        if (total == 0) {
            System.out.println(TAG + "WARNING: no lightmap constants found in EntityRenderer." + mn.name);
        }
        return write(cn);
    }

    // ---------------------------------------------------------------- helpers

    private static ClassNode read(byte[] bytes) {
        ClassNode cn = new ClassNode(Opcodes.ASM5);
        new ClassReader(bytes).accept(cn, 0);
        return cn;
    }

    private static byte[] write(ClassNode cn) {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_MAXS);
        cn.accept(cw);
        return cw.toByteArray();
    }

    private static MethodNode findMethod(ClassNode cn, String[] target) {
        String mcp = target[0];
        String srg = target[1];
        String desc = target[2];
        for (MethodNode mn : cn.methods) {
            if (desc.equals(mn.desc) && (mcp.equals(mn.name) || srg.equals(mn.name))) {
                return mn;
            }
        }
        return null;
    }
}
