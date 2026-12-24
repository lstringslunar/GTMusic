package com.lstrings.gtmusic.client.audio;

import net.minecraft.client.Minecraft;
import net.minecraftforge.event.world.WorldEvent;

import cpw.mods.fml.common.eventhandler.SubscribeEvent;
import cpw.mods.fml.common.gameevent.TickEvent;
import cpw.mods.fml.common.network.FMLNetworkEvent;

public final class MusicPlayerAudioLifecycleHandler {

    private boolean paused;

    @SubscribeEvent
    public void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.END) {
            VanillaMusicController.clientTick();
            MusicPlayerAudioController.clientTick();
            return;
        }

        if (event.phase != TickEvent.Phase.START) {
            return;
        }

        boolean nowPaused = Minecraft.getMinecraft()
            .isGamePaused();

        if (nowPaused && !paused) {
            MusicPlayerAudioController.setGamePaused(true);
        } else if (!nowPaused && paused) {
            MusicPlayerAudioController.setGamePaused(false);
        }

        paused = nowPaused;
    }

    @SubscribeEvent
    public void onWorldUnload(WorldEvent.Unload event) {
        if (event.world.isRemote) {
            MusicPlayerAudioController.onWorldUnload(event.world);
        }
    }

    @SubscribeEvent
    public void onDisconnect(FMLNetworkEvent.ClientDisconnectionFromServerEvent event) {
        MusicPlayerAudioController.stopAllSources();
    }
}
