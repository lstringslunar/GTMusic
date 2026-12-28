package com.lstrings.gtmusic.client.audio;

import static com.lstrings.gtmusic.GTMusicMod.GTMUSIC_LOG;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.world.World;

import com.lstrings.gtmusic.GTMusicConfig;
import com.lstrings.gtmusic.api.audio.Utils;
import com.lstrings.gtmusic.common.tileentities.machines.basic.MTEMusicPlayer;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import paulscode.sound.SoundSystem;
import paulscode.sound.SoundSystemConfig;

@SideOnly(Side.CLIENT)
public final class MusicPlayerAudioController {

    // private static final long FADE_DURATION_MS = 3000L;
    private static final long STALE_SOURCE_TICKS = 40L;
    private static final long POSITION_CORRECTION_THRESHOLD_MS = 1500L;
    // private static final float MINIMUM_GAIN = 0.25F;

    private static final Map<String, BlockSource> SOURCES = new HashMap<>();

    private static World registeredWorld;
    private static SoundSystem registeredSoundSystem;

    private static String selectedSourceKey;

    private static boolean gamePaused;

    private MusicPlayerAudioController() {}

    public static synchronized void tick(MTEMusicPlayer machine, IGregTechTileEntity baseTile) {
        if (gamePaused) {
            return;
        }

        Minecraft minecraft = Minecraft.getMinecraft();
        World world = baseTile.getWorld();
        EntityPlayer player = minecraft.thePlayer;

        if (world == null || player == null || minecraft.theWorld != world) {
            return;
        }

        if (registeredWorld != world) {
            resetWorld(world);
        }

        int dimension = world.provider.dimensionId;
        int x = baseTile.getXCoord();
        int y = baseTile.getYCoord();
        int z = baseTile.getZCoord();

        String key = createSourceKey(dimension, x, y, z, machine.getMusicPlayerUUID());

        BlockSource source = SOURCES.computeIfAbsent(key, k -> new BlockSource(k, dimension, x, y, z));

        source.update(machine, world.getTotalWorldTime());
    }

    public static synchronized void clientTick() {
        if (gamePaused) {
            return;
        }

        Minecraft minecraft = Minecraft.getMinecraft();
        World world = minecraft.theWorld;
        EntityPlayer player = minecraft.thePlayer;

        if (world == null || player == null) {
            if (registeredWorld != null || registeredSoundSystem != null
                || selectedSourceKey != null
                || !SOURCES.isEmpty()) {
                stopAllSources();
                SOURCES.clear();
                registeredWorld = null;
                registeredSoundSystem = null;
                selectedSourceKey = null;
            }
            return;
        }

        if (registeredWorld != world) {
            resetWorld(world);
        }

        SoundSystem soundSystem = Utils.getSoundSystem();

        if (soundSystem == null) {
            if (registeredSoundSystem != null) {
                stopAllSources();
            }

            registeredSoundSystem = null;
            return;
        }

        if (registeredSoundSystem != soundSystem) {
            stopAllSources();
            registeredSoundSystem = soundSystem;
        }

        reconcile(world, player, soundSystem);
    }

    // -------------------------------------------------------- Source Selection

    private static void reconcile(World world, EntityPlayer player, SoundSystem soundSystem) {

        long worldTick = world.getTotalWorldTime();
        long now = System.currentTimeMillis();

        BlockSource closest = null;
        double closestDistanceSquared = Double.MAX_VALUE;

        Iterator<Map.Entry<String, BlockSource>> iterator = SOURCES.entrySet()
            .iterator();

        while (iterator.hasNext()) {
            BlockSource source = iterator.next()
                .getValue();

            if (worldTick - source.lastSeenTick > STALE_SOURCE_TICKS) {
                source.fadeTarget = 0.0F;

                if (source.fadeGain <= 0.0F) {
                    unloadPlayer(source);

                    if (source.key.equals(selectedSourceKey)) {
                        selectedSourceKey = null;
                    }

                    iterator.remove();
                }

                continue;
            }

            if (source.dimension != world.provider.dimensionId || !source.playing
                || source.trackHash == null
                || source.trackHash.isEmpty()) {
                continue;
            }

            if (!isInsideRange(source, player)) {
                continue;
            }

            double dx = player.posX - (source.x + 0.5D);
            double dy = player.posY - (source.y + 0.5D);
            double dz = player.posZ - (source.z + 0.5D);

            double distanceSquared = dx * dx + dy * dy + dz * dz;

            if (closest == null || distanceSquared < closestDistanceSquared) {
                closest = source;
                closestDistanceSquared = distanceSquared;
            }
        }

        String newSelectedKey = closest == null ? null : closest.key;

        if (selectedSourceKey != null && !selectedSourceKey.equals(newSelectedKey)) {
            BlockSource oldSource = SOURCES.get(selectedSourceKey);

            if (oldSource != null) {
                oldSource.fadeTarget = 0.0F;
            }
        }

        selectedSourceKey = newSelectedKey;

        if (closest != null) {
            closest.fadeTarget = 1.0F;
            ensurePlayback(closest, soundSystem);
        }

        updateAllSources(now, world, player);
    }

    private static boolean isInsideRange(BlockSource source, EntityPlayer player) {

        double relativeX = player.posX - (source.x + 0.5D);
        double relativeY = player.posY - (source.y + 0.5D);
        double relativeZ = player.posZ - (source.z + 0.5D);

        return relativeX >= -source.rangeXNegative && relativeX <= source.rangeXPositive
            && relativeY >= -source.rangeYNegative
            && relativeY <= source.rangeYPositive
            && relativeZ >= -source.rangeZNegative
            && relativeZ <= source.rangeZPositive;
    }

    // -------------------------------------------------------- Playback

    private static void ensurePlayback(BlockSource source, SoundSystem soundSystem) {

        if (source.player != null && source.loadedGeneration == source.playbackGeneration
            && source.loadedHash.equals(source.trackHash)
            && source.loadedSpatial == source.spatial) {

            AudioPlayer.State state = source.player.getState();

            if (state == AudioPlayer.State.PLAYING || state == AudioPlayer.State.PAUSED
                || state == AudioPlayer.State.READY
                || state == AudioPlayer.State.SEEKING) {

                correctPlaybackPosition(source);
                updateSpatialSettings(source);
                return;
            }

            unloadPlayer(source);

            if (state == AudioPlayer.State.ERROR) {
                source.failedGeneration = source.playbackGeneration;
                source.failedHash = source.trackHash;
                return;
            }
        }

        if (source.failedGeneration == source.playbackGeneration && source.failedHash.equals(source.trackHash)) {
            return;
        }

        unloadPlayer(source);

        Path path = MusicLibrary.getInstance()
            .resolveTrackFile(source.trackHash);

        if (path == null) {
            source.failedGeneration = source.playbackGeneration;
            source.failedHash = source.trackHash;
            return;
        }

        File file = path.toFile();

        if (!file.isFile()) {
            source.failedGeneration = source.playbackGeneration;
            source.failedHash = source.trackHash;
            return;
        }

        try {
            String playerName = "gtmusic_emitter_" + source.key.replaceAll("[^a-zA-Z0-9_]", "_");

            source.player = new AudioPlayer(soundSystem, playerName);

            source.player.setPriority(true);
            source.player.setMono(source.spatial);
            source.loadedSpatial = source.spatial;

            source.player.load(file, source.trackDurationMillis);

            updateSpatialSettings(source);

            long position = Math.max(0L, source.playbackPositionMillis);

            if (source.trackDurationMillis > 0L) {
                position = Math.min(position, source.trackDurationMillis);
            }

            if (position > 0L) {
                source.player.seek(position);
            }

            source.player.setVolume(0.0F);
            source.player.play();

            if (source.player.getState() == AudioPlayer.State.ERROR) {
                throw new IOException(
                    "AudioPlayer failed to initialize the streaming source",
                    source.player.getLastError());
            }

            source.loadedGeneration = source.playbackGeneration;
            source.loadedHash = source.trackHash;

        } catch (Exception exception) {
            unloadPlayer(source);

            source.failedGeneration = source.playbackGeneration;
            source.failedHash = source.trackHash;

            GTMUSIC_LOG.error("Could not load track: {}", source.trackHash, exception);
        }
    }

    private static void correctPlaybackPosition(BlockSource source) {
        if (source.player == null || !source.player.isPlaying()) {
            return;
        }

        long serverPosition = source.playbackPositionMillis;
        long clientPosition = source.player.getPositionMillis();

        long difference = serverPosition - clientPosition;

        if (Math.abs(difference) <= POSITION_CORRECTION_THRESHOLD_MS) {
            return;
        }

        try {
            source.player.seek(serverPosition);
        } catch (IOException exception) {
            GTMUSIC_LOG.error("Failed to seek audio position for: {}", source.trackHash, exception);
        }
    }

    private static void updateSpatialSettings(BlockSource source) {
        if (source.player == null) {
            return;
        }

        if (source.spatial) {
            // Calculates "rolloff" value to expect volume "gain" at maximum "distance" blocks away
            // R = (1 / G - 1) / (D - 1)

            float maxDistance = (float) (source.rangeMax * Math.sqrt(3.0D));
            float rolloff = (1.0F / GTMusicConfig.gain - 1.0F) / (maxDistance - 1.0F);

            source.player.setAttenuation(SoundSystemConfig.ATTENUATION_ROLLOFF, rolloff);
        } else {
            source.player.setAttenuation(SoundSystemConfig.ATTENUATION_NONE, 0F);
        }

        source.player.setPosition(source.x + 0.5F, source.y + 0.5F, source.z + 0.5F);
    }

    // -------------------------------------------------------- Fade-in/out Transition

    private static void updateAllSources(long now, World world, EntityPlayer player) {
        boolean hasActiveLocalPlayback = false;

        for (Map.Entry<String, BlockSource> stringBlockSourceEntry : SOURCES.entrySet()) {
            BlockSource source = stringBlockSourceEntry.getValue();

            updateFade(source, now, world, player);

            if (source.player != null) {
                float effectiveVolume = (float) source.volume * source.fadeGain;

                source.player.setVolume(effectiveVolume);

                if (source.playing && source.player.isPlaying() && source.volume > 0.0D && source.fadeGain > 0.0F) {
                    hasActiveLocalPlayback = true;
                }

                if (source.fadeGain <= 0.0F && source.fadeTarget <= 0.0F) {
                    unloadPlayer(source);
                }
            }

            if (!source.playing && source.fadeTarget <= 0.0F) { // Not playing
                unloadPlayer(source);
            }
        }

        VanillaMusicController.setSuppressed(hasActiveLocalPlayback);
    }

    private static void updateFade(BlockSource source, long now, World world, EntityPlayer player) {
        if (source.lastFadeUpdateMillis == 0L) {
            source.lastFadeUpdateMillis = now;
            return;
        }

        long elapsed = Math.max(0L, now - source.lastFadeUpdateMillis);
        source.lastFadeUpdateMillis = now;

        if (source.fadeGain == source.fadeTarget) {
            source.fadeOutDurationMillis = -1L;
            return;
        }

        long durationMillis;

        if (source.fadeGain < source.fadeTarget) {
            // Fade-in always uses the normal fade duration.
            source.fadeOutDurationMillis = -1L;
            durationMillis = Math.max(0L, GTMusicConfig.fade_duration_ms);
        } else {
            // Fade-out becomes faster as the player moves farther away.
            long requestedDuration = getFadeOutDurationMillis(source, world, player);

            // Once accelerated, do not slow the same fade-out down again.
            if (source.fadeOutDurationMillis < 0L || requestedDuration < source.fadeOutDurationMillis) {
                source.fadeOutDurationMillis = requestedDuration;
            }

            durationMillis = source.fadeOutDurationMillis;
        }

        if (durationMillis <= 0L) {
            source.fadeGain = source.fadeTarget;
            return;
        }

        float step = Math.min(1.0F, elapsed / (float) durationMillis);

        if (source.fadeGain < source.fadeTarget) {
            source.fadeGain = Math.min(source.fadeTarget, source.fadeGain + step);
        } else {
            source.fadeGain = Math.max(source.fadeTarget, source.fadeGain - step);
        }
    }

    private static long getFadeOutDurationMillis(BlockSource source, World world, EntityPlayer player) {
        long normalDuration = Math.max(0L, GTMusicConfig.fade_duration_ms);
        long fastDuration = Math.min(normalDuration, Math.max(0L, GTMusicConfig.fast_fade_duration_ms));

        // Distance cannot be meaningfully compared across dimensions.
        if (source.dimension != world.provider.dimensionId) {
            return fastDuration;
        }

        double distance = getDistanceOutsideRange(source, player);
        int extraDistance = Math.max(0, GTMusicConfig.fast_fade_range);

        double interpolation;

        if (distance <= 0.0D) {
            interpolation = 0.0D;
        } else if (extraDistance == 0) {
            interpolation = 1.0D;
        } else {
            interpolation = Math.min(1.0D, distance / extraDistance);
        }

        return Math.round(normalDuration + (fastDuration - normalDuration) * interpolation);
    }

    private static double getDistanceOutsideRange(BlockSource source, EntityPlayer player) {
        double relativeX = player.posX - (source.x + 0.5D);
        double relativeY = player.posY - (source.y + 0.5D);
        double relativeZ = player.posZ - (source.z + 0.5D);

        double distanceX = Math
            .max(0.0D, Math.max(-source.rangeXNegative - relativeX, relativeX - source.rangeXPositive));

        double distanceY = Math
            .max(0.0D, Math.max(-source.rangeYNegative - relativeY, relativeY - source.rangeYPositive));

        double distanceZ = Math
            .max(0.0D, Math.max(-source.rangeZNegative - relativeZ, relativeZ - source.rangeZPositive));

        return Math.sqrt(distanceX * distanceX + distanceY * distanceY + distanceZ * distanceZ);
    }

    // -------------------------------------------------------- Cleanup

    private static void unloadPlayer(BlockSource source) {
        if (source.player != null) {
            source.player.unload();
            source.player = null;
        }

        source.loadedHash = "";
        source.loadedGeneration = -1L;
    }

    public static synchronized void onBlockRemoved(int dimension, int x, int y, int z, UUID uuid) {

        if (uuid == null) {
            return;
        }

        String key = createSourceKey(dimension, x, y, z, uuid);
        BlockSource source = SOURCES.remove(key);

        if (source == null) {
            return;
        }

        unloadPlayer(source);

        if (key.equals(selectedSourceKey)) {
            selectedSourceKey = null;
            VanillaMusicController.setSuppressed(false);
        }
    }

    public static synchronized void setGamePaused(boolean paused) {
        gamePaused = paused;

        if (paused) {
            stopAllSources();
        }
    }

    public static synchronized void onWorldUnload(World world) {
        if (world == registeredWorld) {
            stopAllSources();

            SOURCES.clear();
            registeredWorld = null;
            registeredSoundSystem = null;
            selectedSourceKey = null;
            gamePaused = false;
        }
    }

    public static synchronized void stopAllSources() {
        for (BlockSource source : SOURCES.values()) {
            unloadPlayer(source);
        }

        selectedSourceKey = null;
        VanillaMusicController.restore();
    }

    private static void resetWorld(World newWorld) {
        stopAllSources();

        SOURCES.clear();

        registeredSoundSystem = null;
        registeredWorld = newWorld;
    }

    private static String createSourceKey(int dimension, int x, int y, int z, UUID uuid) {

        return dimension + "_" + x + "_" + y + "_" + z + "_" + uuid;
    }

    // -------------------------------------------------------- Client Machine Snapshot

    private static final class BlockSource {

        final String key;

        final int dimension;
        final int x;
        final int y;
        final int z;

        long lastSeenTick;

        boolean playing;
        double volume = 1.0D;
        boolean spatial;

        int rangeXNegative;
        int rangeXPositive;
        int rangeYNegative;
        int rangeYPositive;
        int rangeZNegative;
        int rangeZPositive;
        int rangeMax;

        String trackHash = "";
        long trackDurationMillis = -1L;
        long playbackGeneration = -1L;
        long playbackPositionMillis;

        AudioPlayer player;

        String loadedHash = "";
        long loadedGeneration = -1L;
        boolean loadedSpatial;

        String failedHash = "";
        long failedGeneration = -1L;

        float fadeGain;
        float fadeTarget;

        long lastFadeUpdateMillis;
        long fadeOutDurationMillis = -1L;

        BlockSource(String key, int dimension, int x, int y, int z) {

            this.key = key;
            this.dimension = dimension;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        void update(MTEMusicPlayer machine, long worldTick) {
            lastSeenTick = worldTick;

            playing = machine.isPlaying();

            volume = machine.getVolume();
            spatial = machine.isSpatial();

            rangeXNegative = machine.getRangeXNegative();
            rangeXPositive = machine.getRangeXPositive();
            rangeYNegative = machine.getRangeYNegative();
            rangeYPositive = machine.getRangeYPositive();
            rangeZNegative = machine.getRangeZNegative();
            rangeZPositive = machine.getRangeZPositive();
            rangeMax = machine.getMaxRangeOffset();

            trackHash = machine.getCurrentTrackHash();
            trackDurationMillis = machine.getCurrentTrackDurationMillis();
            playbackPositionMillis = machine.getPlaybackPositionMillis();
            playbackGeneration = machine.getPlaybackGeneration();

            if (!playing) {
                fadeTarget = 0.0F;
            }
        }
    }
}
