package com.lstrings.gtmusic;

import static com.lstrings.gtmusic.GTMusicMod.GTMUSIC_LOG;

import java.io.IOException;

import net.minecraftforge.common.MinecraftForge;

import com.lstrings.gtmusic.api.audio.codec.UniversalCodec;
import com.lstrings.gtmusic.api.enums.Textures;
import com.lstrings.gtmusic.client.audio.MusicLibrary;
import com.lstrings.gtmusic.client.audio.MusicPlayerAudioLifecycleHandler;

import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.event.FMLPreInitializationEvent;

public class ClientProxy extends CommonProxy {

    // Override CommonProxy methods here, if you want a different behaviour on the client (e.g. registering renders).
    // Don't forget to call the super methods as well.

    @Override
    public void preInit(FMLPreInitializationEvent event) {
        Textures.init();

        try {
            MusicLibrary.getInstance()
                .initialize();
        } catch (IOException e) {
            GTMUSIC_LOG.error("Failed to initialize music library.", e);
        }

        try {
            UniversalCodec.register();
        } catch (Exception e) {
            GTMUSIC_LOG.error("Failed to register universal audio codec.", e);
        }

        MusicPlayerAudioLifecycleHandler audioLifecycleHandler = new MusicPlayerAudioLifecycleHandler();
        FMLCommonHandler.instance()
            .bus()
            .register(audioLifecycleHandler);
        MinecraftForge.EVENT_BUS.register(audioLifecycleHandler);

        super.preInit(event);
    }
}
