package com.stillhere;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** The view trembles as the hunter closes in. */
@Mod.EventBusSubscriber(modid = StillHere.MODID, value = Dist.CLIENT)
public class CameraShake {
    /** The server plays the glitch sound; hearing it starts the on-screen glitch. */
    @SubscribeEvent
    public static void sound(net.minecraftforge.client.event.sound.PlaySoundEvent event) {
        if (event.getOriginalSound().getLocation().toString().equals(StillHere.MODID + ":glitch")) {
            ClientSetup.glitchUntil = System.currentTimeMillis() + 900;
        }
    }

    /** The world closes in: a thick, dark red fog. */
    @SubscribeEvent
    public static void fog(ViewportEvent.RenderFog event) {
        float f = ClientSetup.fog;
        if (f < 0.02F) return;
        float far = event.getFarPlaneDistance();
        event.setFarPlaneDistance(far + (Math.min(far, 30F) - far) * f);
        event.setNearPlaneDistance(event.getNearPlaneDistance() * (1 - f));
        event.setCanceled(true);
    }

    @SubscribeEvent
    public static void fogColor(ViewportEvent.ComputeFogColor event) {
        float f = ClientSetup.fog * 0.85F;
        event.setRed(event.getRed() * (1 - f) + 0.09F * f);
        event.setGreen(event.getGreen() * (1 - f) + 0.02F * f);
        event.setBlue(event.getBlue() * (1 - f) + 0.03F * f);
    }

    @SubscribeEvent
    public static void angles(ViewportEvent.ComputeCameraAngles event) {
        if (ClientSetup.threat <= 0.01F) return;
        double time = System.currentTimeMillis() / 45.0;
        event.setRoll(event.getRoll() + (float) Math.sin(time) * ClientSetup.threat * 1.6F);
        event.setPitch(event.getPitch() + (float) Math.sin(time * 1.7) * ClientSetup.threat * 0.5F);
    }
}
