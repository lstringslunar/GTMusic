package com.lstrings.gtmusic.client.audio;

import java.util.Collection;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.SoundCategory;
import net.minecraft.client.audio.SoundManager;
import net.minecraft.client.audio.SoundPoolEntry;
import net.minecraft.util.ResourceLocation;

import com.lstrings.gtmusic.GTMusicConfig;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import paulscode.sound.SoundSystem;

@SideOnly(Side.CLIENT)
public class VanillaMusicController {

    // private static final long FADE_DURATION_MS = 5000L;
    private static final float SUPPRESSED_GAIN = 0.0F;

    private static boolean suppressed;
    private static float currentGain = 1.0F;
    private static long lastUpdateMillis;

    private VanillaMusicController() {}

    public static synchronized void setSuppressed(boolean value) {
        if (suppressed != value) {
            suppressed = value;
            lastUpdateMillis = System.currentTimeMillis();
        }
    }

    public static synchronized void clientTick() {
        Minecraft minecraft = Minecraft.getMinecraft();

        if (minecraft == null || minecraft.gameSettings == null) {
            return;
        }

        if (!suppressed && currentGain >= 1.0F) {
            lastUpdateMillis = System.currentTimeMillis();
            return;
        }

        long now = System.currentTimeMillis();

        if (lastUpdateMillis == 0L) {
            lastUpdateMillis = now;
        }

        long elapsed = Math.max(0L, now - lastUpdateMillis);
        lastUpdateMillis = now;

        float targetGain = suppressed ? SUPPRESSED_GAIN : 1.0F;
        float step = Math.min(1.0F, elapsed / (float) GTMusicConfig.fade_duration_ms);

        if (currentGain < targetGain) {
            currentGain = Math.min(targetGain, currentGain + step);
        } else if (currentGain > targetGain) {
            currentGain = Math.max(targetGain, currentGain - step);
        }

        apply(minecraft);
    }

    public static synchronized void restore() {
        suppressed = false;
        currentGain = 1.0F;
        lastUpdateMillis = System.currentTimeMillis();

        Minecraft minecraft = Minecraft.getMinecraft();

        if (minecraft != null && minecraft.gameSettings != null) {
            apply(minecraft);
        }
    }

    private static void apply(Minecraft minecraft) {
        if (minecraft.getSoundHandler() == null) {
            return;
        }

        SoundManager soundManager = minecraft.getSoundHandler().sndManager;

        if (soundManager == null || soundManager.sndSystem == null) {
            return;
        }

        SoundSystem soundSystem = soundManager.sndSystem;

        float configuredMusicVolume = minecraft.gameSettings.getSoundLevel(SoundCategory.MUSIC);

        Collection<String> musicSources = getMusicSources(soundManager);

        if (musicSources == null || musicSources.isEmpty()) {
            return;
        }

        for (String sourceName : musicSources) {
            ISound sound = getPlayingSound(soundManager, sourceName);

            if (sound == null || !isVanillaBackgroundMusic(sound)) {
                continue;
            }

            SoundPoolEntry poolEntry = getPlayingSoundPoolEntry(soundManager, sound);

            if (poolEntry == null) {
                continue;
            }

            float volume = (float) (sound.getVolume() * poolEntry.getVolume() * configuredMusicVolume);

            volume = Math.max(0.0F, Math.min(1.0F, volume));

            soundSystem.setVolume(sourceName, volume * currentGain);
        }
    }

    private static boolean isVanillaBackgroundMusic(ISound sound) {
        ResourceLocation location = sound.getPositionedSoundLocation();

        return location != null && "minecraft".equals(location.getResourceDomain())
            && location.getResourcePath()
                .startsWith("music.");
    }

    @SuppressWarnings("unchecked")
    private static Collection<String> getMusicSources(SoundManager soundManager) {
        return soundManager.categorySounds.get(SoundCategory.MUSIC);
    }

    private static ISound getPlayingSound(SoundManager soundManager, String sourceName) {
        Object sound = soundManager.playingSounds.get(sourceName);
        return sound instanceof ISound ? (ISound) sound : null;
    }

    private static SoundPoolEntry getPlayingSoundPoolEntry(SoundManager soundManager, ISound sound) {
        Object entry = soundManager.playingSoundPoolEntries.get(sound);
        return entry instanceof SoundPoolEntry ? (SoundPoolEntry) entry : null;
    }
}
