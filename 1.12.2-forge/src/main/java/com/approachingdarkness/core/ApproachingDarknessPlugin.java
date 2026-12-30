package com.approachingdarkness.core;

import net.minecraftforge.fml.relauncher.IFMLLoadingPlugin;

import java.util.Map;

/**
 * FML coremod entry point for Approaching Darkness.
 *
 * <p>SortingIndex 1001 places this plugin after FML's own deobfuscation tweak
 * (order 1000), so the registered transformer sees deobfuscated classes and
 * SRG member names in production (MCP names in a dev environment).</p>
 */
@IFMLLoadingPlugin.Name("approachingdarkness")
@IFMLLoadingPlugin.MCVersion("1.12.2")
@IFMLLoadingPlugin.SortingIndex(1001)
public final class ApproachingDarknessPlugin implements IFMLLoadingPlugin {

    public ApproachingDarknessPlugin() {
        System.out.println("[ApproachingDarkness/ASM] core plugin loaded (SortingIndex=1001)");
    }

    @Override
    public String[] getASMTransformerClass() {
        return new String[]{ApproachingDarknessTransformer.class.getName()};
    }

    @Override
    public String getModContainerClass() {
        return null;
    }

    @Override
    public String getSetupClass() {
        return null;
    }

    @Override
    public void injectData(Map<String, Object> data) {
        System.out.println("[ApproachingDarkness/ASM] injectData: runtimeDeobfuscationEnabled="
                + (data == null ? "?" : data.get("runtimeDeobfuscationEnabled")));
    }

    @Override
    public String getAccessTransformerClass() {
        return null;
    }
}
