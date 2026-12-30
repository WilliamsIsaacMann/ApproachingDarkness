package com.approachingdarkness.client;

import net.minecraftforge.client.event.EntityViewRenderEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.relauncher.Side;
import net.minecraftforge.fml.relauncher.SideOnly;

/**
 * Forge client event handler: forces the fog (and therefore the clear color)
 * to pure black during a new-moon night blackout.
 */
@SideOnly(Side.CLIENT)
public final class ClientEvents {

    @SubscribeEvent
    public void onFogColors(EntityViewRenderEvent.FogColors event) {
        if (ClientHooks.isBlackoutClient()) {
            event.setRed(0.0F);
            event.setGreen(0.0F);
            event.setBlue(0.0F);
        }
    }
}
