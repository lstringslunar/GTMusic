package com.lstrings.gtmusic.common.tileentities.machines.basic;

import static com.lstrings.gtmusic.api.enums.Textures.*;
import static gregtech.api.enums.Textures.BlockIcons.MACHINE_CASINGS;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.UUID;

import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.StatCollector;
import net.minecraft.world.World;
import net.minecraftforge.common.util.Constants.NBT;
import net.minecraftforge.common.util.ForgeDirection;

import com.cleanroommc.modularui.factory.PosGuiData;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.UISettings;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.lstrings.gtmusic.client.audio.MusicPlayerAudioController;
import com.lstrings.gtmusic.common.gui.MTEMusicPlayerGui;

import cpw.mods.fml.common.network.ByteBufUtils;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import gregtech.api.interfaces.ITexture;
import gregtech.api.interfaces.metatileentity.IMetaTileEntity;
import gregtech.api.interfaces.tileentity.IGregTechTileEntity;
import gregtech.api.metatileentity.implementations.MTEBasicMachine;
import gregtech.api.recipe.RecipeMap;
import gregtech.api.render.TextureFactory;
import io.netty.buffer.ByteBuf;

public class MTEMusicPlayer extends MTEBasicMachine {

    private UUID musicPlayerUUID = UUID.randomUUID();

    private boolean playRequested;
    private boolean loop = true;
    private boolean shuffle;
    private double volume = 1.0D;
    private boolean spatial;

    private int rangeXNegative = 4;
    private int rangeXPositive = 4;
    private int rangeYNegative = 4;
    private int rangeYPositive = 4;
    private int rangeZNegative = 4;
    private int rangeZPositive = 4;

    private boolean playing;
    private int currentTrackIndex = -1;
    private String currentTrackHash = "";
    private long currentTrackDurationMillis = -1L;
    // currentTrackPositionMillis = playbackPositionMillis + (now - playbackStartedAtMillis)
    private long playbackStartedAtMillis; // System time when playback started
    private long playbackPositionMillis; // Track position when playback started
    private long playbackGeneration;

    public static final int INPUT_SLOTS = 0;
    public static final int OUTPUT_SLOTS = 1;

    public static final int MAX_PLAYLIST_TRACKS = 256;
    public static final long MAX_TRACK_DURATION_MS = 24L * 60L * 60L * 1000L;

    private static final Random PLAYBACK_RANDOM = new Random();

    private static final int PLAYBACK_SYNC_INTERVAL_TICKS = 20;
    private static final int PLAYBACK_SAVE_INTERVAL_TICKS = 100;

    private final List<PlaylistTrack> playlist = new ArrayList<>();

    public MTEMusicPlayer(int aID, String aName, String aNameRegional, int aTier) {
        super(aID, aName, aNameRegional, aTier, 1, buildDescription(aTier), INPUT_SLOTS, OUTPUT_SLOTS);
    }

    public MTEMusicPlayer(String aName, int aTier, String[] aDescription, ITexture[][][] aTextures) {
        super(aName, aTier, 1, aDescription, aTextures, INPUT_SLOTS, OUTPUT_SLOTS);
    }

    @Override
    public IMetaTileEntity newMetaEntity(IGregTechTileEntity aTileEntity) {
        return new MTEMusicPlayer(this.mName, this.mTier, this.mDescriptionArray, this.mTextures);
    }

    private static String[] buildDescription(int aTier) {
        ArrayList<String> strings = new ArrayList<>(4);
        strings
            .add(StatCollector.translateToLocal("gtmusic.blockmachines.basicmachine.musicplayer.tooltip.description"));
        strings.add(
            String.format(
                StatCollector.translateToLocal("gtmusic.blockmachines.basicmachine.musicplayer.tooltip.range"),
                EnumChatFormatting.WHITE,
                calculateMaxRangeOffset(aTier)));
        strings.add(
            String.format(
                StatCollector.translateToLocal("gtmusic.blockmachines.basicmachine.musicplayer.tooltip.cost"),
                EnumChatFormatting.WHITE,
                1));
        return strings.toArray(new String[0]);
    }

    @Override
    public ITexture[] getTexture(IGregTechTileEntity baseMetaTileEntity, ForgeDirection sideDirection,
        ForgeDirection facingDirection, int colorIndex, boolean active, boolean redstoneLevel) {

        ITexture casing = MACHINE_CASINGS[mTier][colorIndex + 1];

        if (sideDirection == mMainFacing) { // Front
            ITexture frontOverlay = active ? TextureFactory.of(OVERLAY_FRONT_MUSICPLAYER_ACTIVE)
                : TextureFactory.of(OVERLAY_FRONT_MUSICPLAYER);

            return new ITexture[] { casing, frontOverlay };
        }

        // if (sideDirection == facingDirection) // Output

        if (sideDirection == ForgeDirection.UP) { // Top
            return new ITexture[] { casing, TextureFactory.of(OVERLAY_TOP_MUSICPLAYER) };
        }

        return new ITexture[] { casing, TextureFactory.of(OVERLAY_SIDE_MUSICPLAYER) };
    }

    @Override
    public RecipeMap<?> getRecipeMap() {
        return null;
    }

    @Override
    public int checkRecipe() {
        return DID_NOT_FIND_RECIPE;
    }

    @Override
    protected boolean useMui2() {
        return true;
    }

    @Override
    public ModularPanel buildUI(PosGuiData guiData, PanelSyncManager syncManager, UISettings uiSettings) {
        return new MTEMusicPlayerGui(this, getUIProperties()).build(guiData, syncManager, uiSettings);
    }

    @Override
    public boolean needsClientTick() {
        return true;
    }

    // -------------------------------------------------------- Property Accessors & Mutators

    public UUID getMusicPlayerUUID() {
        return musicPlayerUUID;
    }

    public boolean isPlayRequested() {
        return playRequested;
    }

    public void setPlayRequested(boolean requested) {
        if (this.playRequested == requested) {
            return;
        }

        if (requested) {
            if (playlist.isEmpty()) {
                return;
            }

            playRequested = true;
            startTrackAt(0, System.currentTimeMillis()); // Full reset on play
        } else {
            if (playing) {
                playbackPositionMillis = getPlaybackPositionMillis();
            }

            playRequested = false;
            playing = false;
            playbackStartedAtMillis = 0L;

            IGregTechTileEntity baseTile = getBaseMetaTileEntity();
            if (baseTile != null) {
                baseTile.setActive(false);
                baseTile.issueTextureUpdate();
            }

            issuePlaybackUpdate();
            markDirty();
        }
    }

    public boolean isLoop() {
        return loop;
    }

    public void setLoop(boolean loop) {
        if (this.loop != loop) {
            this.loop = loop;
            markSettingsDirty();
        }
    }

    public boolean isShuffle() {
        return shuffle;
    }

    public void setShuffle(boolean shuffle) {
        if (this.shuffle != shuffle) {
            this.shuffle = shuffle;
            markSettingsDirty();
        }
    }

    public double getVolume() {
        return volume;
    }

    public void setVolume(double volume) {
        double newVolume = clampVolume(volume);

        if (Double.compare(this.volume, newVolume) != 0) {
            this.volume = newVolume;
            markSettingsDirty();
        }
    }

    public boolean isSpatial() {
        return spatial;
    }

    public void setSpatial(boolean spatial) {
        if (this.spatial != spatial) {
            this.spatial = spatial;
            markSettingsDirty();
        }
    }

    public int getRangeXNegative() {
        return rangeXNegative;
    }

    public void setRangeXNegative(int value) {
        value = clampRangeOffset(value);
        if (rangeXNegative != value) {
            rangeXNegative = value;
            markSettingsDirty();
        }
    }

    public int getRangeXPositive() {
        return rangeXPositive;
    }

    public void setRangeXPositive(int value) {
        value = clampRangeOffset(value);
        if (rangeXPositive != value) {
            rangeXPositive = value;
            markSettingsDirty();
        }
    }

    public int getRangeYNegative() {
        return rangeYNegative;
    }

    public void setRangeYNegative(int value) {
        value = clampRangeOffset(value);
        if (rangeYNegative != value) {
            rangeYNegative = value;
            markSettingsDirty();
        }
    }

    public int getRangeYPositive() {
        return rangeYPositive;
    }

    public void setRangeYPositive(int value) {
        value = clampRangeOffset(value);
        if (rangeYPositive != value) {
            rangeYPositive = value;
            markSettingsDirty();
        }
    }

    public int getRangeZNegative() {
        return rangeZNegative;
    }

    public void setRangeZNegative(int value) {
        value = clampRangeOffset(value);
        if (rangeZNegative != value) {
            rangeZNegative = value;
            markSettingsDirty();
        }
    }

    public int getRangeZPositive() {
        return rangeZPositive;
    }

    public void setRangeZPositive(int value) {
        value = clampRangeOffset(value);
        if (rangeZPositive != value) {
            rangeZPositive = value;
            markSettingsDirty();
        }
    }

    public int getMaxRangeOffset() {
        //
        return calculateMaxRangeOffset(mTier);
    }

    public String getCurrentTrackHash() {
        return currentTrackHash;
    }

    public long getCurrentTrackDurationMillis() {
        return currentTrackDurationMillis;
    }

    public long getPlaybackPositionMillis() {
        if (!playing || playbackStartedAtMillis <= 0L) {
            return playbackPositionMillis;
        }

        return Math.min(
            currentTrackDurationMillis,
            Math.max(0L, playbackPositionMillis + System.currentTimeMillis() - playbackStartedAtMillis));
    }

    public long getPlaybackGeneration() {
        return playbackGeneration;
    }

    public boolean isPlaying() {
        return playing;
    }

    private void markSettingsDirty() {
        IGregTechTileEntity baseTile = getBaseMetaTileEntity();

        if (baseTile != null && !baseTile.isClientSide()) {
            markDirty();
            baseTile.issueTileUpdate();
        }
    }

    // -------------------------------------------------------- Helper Functions

    private static double clampVolume(double volume) {
        if (Double.isNaN(volume) || Double.isInfinite(volume)) {
            return 1.0D;
        }

        return Math.max(0.0D, Math.min(1.0D, volume));
    }

    private int clampRangeOffset(int value) {
        return Math.max(0, Math.min(getMaxRangeOffset(), value));
    }

    private static String normalizeTrackHash(String hash) {
        if (hash == null) {
            return null;
        }

        String normalized = hash.trim()
            .toLowerCase(java.util.Locale.ROOT);

        // SHA-256 hashes contain exactly 64 hexadecimal characters.
        if (!normalized.matches("[0-9a-f]{64}")) {
            return null;
        }

        return normalized;
    }

    private static int calculateMaxRangeOffset(int mTier) {
        return 16 * mTier;
    }

    // -------------------------------------------------------- Playlist

    public static final class PlaylistTrack {

        private final String hash;
        private final long durationMillis;

        public PlaylistTrack(String hash, long durationMillis) {
            this.hash = hash;
            this.durationMillis = durationMillis;
        }

        public String getHash() {
            return hash;
        }

        public long getDurationMillis() {
            return durationMillis;
        }
    }

    /**
     * @return true if the playlist changed
     */
    public boolean addTrack(String hash, long durationMillis) {
        String normalizedHash = normalizeTrackHash(hash);

        if (normalizedHash == null || durationMillis <= 0L || durationMillis > MAX_TRACK_DURATION_MS) {
            return false;
        }

        int existingIndex = -1;

        for (int i = 0; i < playlist.size(); i++) {
            if (playlist.get(i)
                .getHash()
                .equals(normalizedHash)) {
                existingIndex = i;
                break;
            }
        }

        // Already the last entry with the same duration: nothing changes.
        if (existingIndex == playlist.size() - 1 && existingIndex >= 0
            && playlist.get(existingIndex)
                .getDurationMillis() == durationMillis) {
            return false;
        }

        if (existingIndex >= 0) {
            // Moving an existing entry is allowed even when the playlist is full.
            playlist.remove(existingIndex);
        } else if (playlist.size() >= MAX_PLAYLIST_TRACKS) {
            return false;
        }

        playlist.add(new PlaylistTrack(normalizedHash, durationMillis));

        markDirty();
        return true;
    }

    /**
     * @return true if the track was removed
     */
    public boolean removeTrack(String hash) {
        String normalizedHash = normalizeTrackHash(hash);

        if (normalizedHash == null) {
            return false;
        }

        for (int i = 0; i < playlist.size(); i++) {
            PlaylistTrack track = playlist.get(i);

            if (!track.getHash()
                .equals(normalizedHash)) {
                continue;
            }

            playlist.remove(i);

            if (normalizedHash.equals(currentTrackHash)) {
                stopPlayback();
            } else if (i < currentTrackIndex) {
                currentTrackIndex--;
                issuePlaybackUpdate();
                markDirty();
            }

            return true;
        }

        return false;
    }

    public boolean containsTrack(String hash) {
        String normalizedHash = normalizeTrackHash(hash);

        if (normalizedHash == null) {
            return false;
        }

        for (PlaylistTrack track : playlist) {
            if (track.getHash()
                .equals(normalizedHash)) {
                return true;
            }
        }

        return false;
    }

    public List<PlaylistTrack> getPlaylist() {
        return Collections.unmodifiableList(playlist);
    }

    public void setPlaylist(List<PlaylistTrack> tracks) {
        playlist.clear();
        playlist.addAll(tracks);
    }

    // -------------------------------------------------------- Playback

    @Override
    public void onPostTick(IGregTechTileEntity baseTile, long tick) {
        super.onPostTick(baseTile, tick);

        if (baseTile.isClientSide()) {
            clientAudioTick(baseTile);
            return;
        }

        serverPlaybackTick(baseTile, tick);

        // MTEBasicMachine sets active to false every tick when no recipe runs.
        baseTile.setActive(playing);
    }

    @SideOnly(Side.CLIENT)
    private void clientAudioTick(IGregTechTileEntity baseTile) {
        MusicPlayerAudioController.tick(this, baseTile);
    }

    private void serverPlaybackTick(IGregTechTileEntity baseTile, long tick) {
        if (!playRequested || currentTrackIndex < 0 || !isCurrentTrackValid()) {
            if (playing) {
                playing = false;
                baseTile.setActive(false);
                baseTile.issueTextureUpdate();
                issuePlaybackUpdate();
            }
            return;
        }

        long now = System.currentTimeMillis();
        boolean hasMinimumEU = baseTile.isUniversalEnergyStored(getMinimumStoredEU());
        boolean consumedEU = hasMinimumEU && baseTile.decreaseStoredEnergyUnits(getEUt(), false);

        if (!consumedEU) {
            if (playing) {
                // V2 behaviour: retain the track, but restart it from the beginning
                // when power returns.
                playing = false;
                playbackPositionMillis = 0L;
                playbackStartedAtMillis = 0L;
                baseTile.setActive(false);
                baseTile.issueTextureUpdate();
                issuePlaybackUpdate();
                markDirty();
            }
            return;
        }

        if (!playing) {
            playing = true;
            playbackPositionMillis = 0L;
            playbackStartedAtMillis = now;
            playbackGeneration++;

            baseTile.setActive(true);
            baseTile.issueTextureUpdate();
            issuePlaybackUpdate();
            markDirty();
            return;
        }

        if (getPlaybackPositionMillis() >= currentTrackDurationMillis) {
            advanceAutomatically(now);
            return;
        }

        // Periodic snapshots
        if (tick % PLAYBACK_SYNC_INTERVAL_TICKS == 0) {
            issuePlaybackUpdate();
        }

        if (tick % PLAYBACK_SAVE_INTERVAL_TICKS == 0) {
            playbackPositionMillis = getPlaybackPositionMillis();
            playbackStartedAtMillis = now;
            markDirty();
        }
    }

    private boolean isCurrentTrackValid() {
        return currentTrackIndex >= 0 && currentTrackIndex < playlist.size()
            && currentTrackHash.equals(
                playlist.get(currentTrackIndex)
                    .getHash())
            && currentTrackDurationMillis > 0L
            && currentTrackDurationMillis <= MAX_TRACK_DURATION_MS;
    }

    private void issuePlaybackUpdate() {
        IGregTechTileEntity baseTile = getBaseMetaTileEntity();

        if (baseTile != null && baseTile.isServerSide()) {
            baseTile.issueTileUpdate();
        }
    }

    private void startTrackAt(int index, long now) {
        if (index < 0 || index >= playlist.size()) {
            stopPlayback();
            return;
        }

        PlaylistTrack track = playlist.get(index);

        playRequested = true;
        currentTrackIndex = index;
        currentTrackHash = track.getHash();
        currentTrackDurationMillis = track.getDurationMillis();
        playbackPositionMillis = 0L;
        playbackStartedAtMillis = now;
        playbackGeneration++;

        issuePlaybackUpdate();
        markDirty();
    }

    private void stopPlayback() {
        playRequested = false;
        playing = false;
        currentTrackIndex = -1;
        currentTrackHash = "";
        currentTrackDurationMillis = -1L;
        playbackPositionMillis = 0L;
        playbackStartedAtMillis = 0L;

        IGregTechTileEntity baseTile = getBaseMetaTileEntity();
        if (baseTile != null) {
            baseTile.setActive(false);
            baseTile.issueTextureUpdate();
        }

        issuePlaybackUpdate();
        markDirty();
    }

    private void advanceAutomatically(long now) {
        if (playlist.isEmpty()) {
            stopPlayback();
            return;
        }

        if (!shuffle) {
            int next = currentTrackIndex + 1;

            if (next >= playlist.size()) {
                if (!loop) {
                    stopPlayback();
                    return;
                }
                next = 0;
            }

            startTrackAt(next, now);
            return;
        }

        if (!loop && currentTrackIndex == playlist.size() - 1) {
            stopPlayback();
            return;
        }

        int next = currentTrackIndex;

        if (playlist.size() > 1) {
            while (next == currentTrackIndex) {
                next = PLAYBACK_RANDOM.nextInt(playlist.size());
            }
        }

        startTrackAt(next, now);
    }

    public void nextTrack() {
        if (playlist.isEmpty()) {
            return;
        }

        int next = currentTrackIndex < 0 ? 0 : (currentTrackIndex + 1) % playlist.size();
        startTrackAt(next, System.currentTimeMillis());
    }

    public void previousTrack() {
        if (playlist.isEmpty()) {
            return;
        }

        int previous = currentTrackIndex < 0 ? playlist.size() - 1
            : (currentTrackIndex - 1 + playlist.size()) % playlist.size();

        startTrackAt(previous, System.currentTimeMillis());
    }

    // -------------------------------------------------------- Power

    private int calculateEUt() {
        // Each 16x16x16 (rounding up) area costs 1 EU/t
        // Balance: LV 0.25A | MV 0.5A | HV 0.42A | EV 0.25A | IV 0.12A
        int x = Math.max(1, (rangeXNegative + rangeXPositive + 15) / 16);
        int y = Math.max(1, (rangeYNegative + rangeYPositive + 15) / 16);
        int z = Math.max(1, (rangeZNegative + rangeZPositive + 15) / 16);

        return x * y * z;
    }

    public int getEUt() {
        return calculateEUt();
    }

    @Override
    public long getMinimumStoredEU() {
        return (long) getEUt() * 20L;
    }

    @Override
    public long maxAmperesIn() {
        return 1L;
    }

    // -------------------------------------------------------- NBT Data

    private static final int NBT_VERSION = 1;
    private static final String NBT_PREFIX = "gtmusic";
    private static final String NBTKEY_VERSION = NBT_PREFIX + "Version";
    private static final String NBTKEY_UUID_MOST = NBT_PREFIX + "UUIDMost";
    private static final String NBTKEY_UUID_LEAST = NBT_PREFIX + "UUIDLeast";
    private static final String NBTKEY_PLAY = NBT_PREFIX + "Play";
    private static final String NBTKEY_LOOP = NBT_PREFIX + "Loop";
    private static final String NBTKEY_SHUFFLE = NBT_PREFIX + "Shuffle";
    private static final String NBTKEY_VOLUME = NBT_PREFIX + "Volume";
    private static final String NBTKEY_SPATIAL = NBT_PREFIX + "Spatial";
    private static final String NBTKEY_RANGE_X_NEGATIVE = NBT_PREFIX + "RangeXNegative";
    private static final String NBTKEY_RANGE_X_POSITIVE = NBT_PREFIX + "RangeXPositive";
    private static final String NBTKEY_RANGE_Y_NEGATIVE = NBT_PREFIX + "RangeYNegative";
    private static final String NBTKEY_RANGE_Y_POSITIVE = NBT_PREFIX + "RangeYPositive";
    private static final String NBTKEY_RANGE_Z_NEGATIVE = NBT_PREFIX + "RangeZNegative";
    private static final String NBTKEY_RANGE_Z_POSITIVE = NBT_PREFIX + "RangeZPositive";
    private static final String NBTKEY_HASH = "hash";
    private static final String NBTKEY_DURATION_MS = "durationMillis";
    private static final String NBTKEY_PLAYLIST = NBT_PREFIX + "Playlist";
    private static final String NBTKEY_TRACK_INDEX = NBT_PREFIX + "TrackIndex";
    private static final String NBTKEY_TRACK_HASH = NBT_PREFIX + "TrackHash";
    private static final String NBTKEY_TRACK_POSITION_MS = NBT_PREFIX + "TrackPositionMillis";
    private static final String NBTKEY_TRACK_DURATION_MS = NBT_PREFIX + "TrackDurationMillis";
    private static final String NBTKEY_GENERATION = NBT_PREFIX + "Generation";

    @Override
    public void saveNBTData(NBTTagCompound nbt) {
        super.saveNBTData(nbt);

        // Version
        nbt.setInteger(NBTKEY_VERSION, NBT_VERSION);

        // Machine identity
        nbt.setLong(NBTKEY_UUID_MOST, musicPlayerUUID.getMostSignificantBits());
        nbt.setLong(NBTKEY_UUID_LEAST, musicPlayerUUID.getLeastSignificantBits());

        // Playback settings
        nbt.setBoolean(NBTKEY_PLAY, playRequested);
        nbt.setBoolean(NBTKEY_LOOP, loop);
        nbt.setBoolean(NBTKEY_SHUFFLE, shuffle);
        nbt.setDouble(NBTKEY_VOLUME, volume);
        nbt.setBoolean(NBTKEY_SPATIAL, spatial);

        nbt.setInteger(NBTKEY_RANGE_X_NEGATIVE, rangeXNegative);
        nbt.setInteger(NBTKEY_RANGE_X_POSITIVE, rangeXPositive);
        nbt.setInteger(NBTKEY_RANGE_Y_NEGATIVE, rangeYNegative);
        nbt.setInteger(NBTKEY_RANGE_Y_POSITIVE, rangeYPositive);
        nbt.setInteger(NBTKEY_RANGE_Z_NEGATIVE, rangeZNegative);
        nbt.setInteger(NBTKEY_RANGE_Z_POSITIVE, rangeZPositive);

        // Playlist
        NBTTagList playlistTag = new NBTTagList();

        for (PlaylistTrack track : playlist) {
            NBTTagCompound trackTag = new NBTTagCompound();

            trackTag.setString(NBTKEY_HASH, track.getHash());
            trackTag.setLong(NBTKEY_DURATION_MS, track.getDurationMillis());

            playlistTag.appendTag(trackTag);
        }

        nbt.setTag(NBTKEY_PLAYLIST, playlistTag);

        // Current track
        nbt.setInteger(NBTKEY_TRACK_INDEX, currentTrackIndex);
        nbt.setString(NBTKEY_TRACK_HASH, currentTrackHash);

        // Playback timeline
        nbt.setLong(NBTKEY_TRACK_POSITION_MS, playbackPositionMillis);
        nbt.setLong(NBTKEY_TRACK_DURATION_MS, currentTrackDurationMillis);

        // Playback generation
        nbt.setLong(NBTKEY_GENERATION, playbackGeneration);
    }

    @Override
    public void loadNBTData(NBTTagCompound nbt) {
        super.loadNBTData(nbt);

        // Version
        // int nbtVersion = nbt.hasKey(NBTKEY_VERSION, NBT.TAG_INT)
        // ? nbt.getInteger(NBTKEY_VERSION)
        // : 0;

        // Machine identity
        if (nbt.hasKey(NBTKEY_UUID_MOST, NBT.TAG_LONG) && nbt.hasKey(NBTKEY_UUID_LEAST, NBT.TAG_LONG)) {
            musicPlayerUUID = new UUID(nbt.getLong(NBTKEY_UUID_MOST), nbt.getLong(NBTKEY_UUID_LEAST));
        } else {
            musicPlayerUUID = UUID.randomUUID();
        }

        // Playback settings
        playRequested = nbt.hasKey(NBTKEY_PLAY, NBT.TAG_BYTE) && nbt.getBoolean(NBTKEY_PLAY);
        loop = !nbt.hasKey(NBTKEY_LOOP, NBT.TAG_BYTE) || nbt.getBoolean(NBTKEY_LOOP);
        shuffle = nbt.hasKey(NBTKEY_SHUFFLE, NBT.TAG_BYTE) && nbt.getBoolean(NBTKEY_SHUFFLE);
        volume = nbt.hasKey(NBTKEY_VOLUME, NBT.TAG_DOUBLE) ? clampVolume(nbt.getDouble(NBTKEY_VOLUME)) : 1.0D;
        spatial = nbt.hasKey(NBTKEY_SPATIAL, NBT.TAG_BYTE) && nbt.getBoolean(NBTKEY_SPATIAL);

        rangeXNegative = clampRangeOffset(
            nbt.hasKey(NBTKEY_RANGE_X_NEGATIVE, NBT.TAG_INT) ? nbt.getInteger(NBTKEY_RANGE_X_NEGATIVE) : 4);
        rangeXPositive = clampRangeOffset(
            nbt.hasKey(NBTKEY_RANGE_X_POSITIVE, NBT.TAG_INT) ? nbt.getInteger(NBTKEY_RANGE_X_POSITIVE) : 4);
        rangeYNegative = clampRangeOffset(
            nbt.hasKey(NBTKEY_RANGE_Y_NEGATIVE, NBT.TAG_INT) ? nbt.getInteger(NBTKEY_RANGE_Y_NEGATIVE) : 4);
        rangeYPositive = clampRangeOffset(
            nbt.hasKey(NBTKEY_RANGE_Y_POSITIVE, NBT.TAG_INT) ? nbt.getInteger(NBTKEY_RANGE_Y_POSITIVE) : 4);
        rangeZNegative = clampRangeOffset(
            nbt.hasKey(NBTKEY_RANGE_Z_NEGATIVE, NBT.TAG_INT) ? nbt.getInteger(NBTKEY_RANGE_Z_NEGATIVE) : 4);
        rangeZPositive = clampRangeOffset(
            nbt.hasKey(NBTKEY_RANGE_Z_POSITIVE, NBT.TAG_INT) ? nbt.getInteger(NBTKEY_RANGE_Z_POSITIVE) : 4);

        // Playlist
        playlist.clear();

        if (nbt.hasKey(NBTKEY_PLAYLIST, NBT.TAG_LIST)) {
            NBTTagList playlistTag = nbt.getTagList(NBTKEY_PLAYLIST, NBT.TAG_COMPOUND);

            for (int i = 0; i < playlistTag.tagCount(); i++) {
                if (playlist.size() >= MAX_PLAYLIST_TRACKS) {
                    break;
                }

                NBTTagCompound trackTag = playlistTag.getCompoundTagAt(i);

                if (!trackTag.hasKey(NBTKEY_HASH, NBT.TAG_STRING)
                    || !trackTag.hasKey(NBTKEY_DURATION_MS, NBT.TAG_LONG)) {
                    continue;
                }

                String normalizedHash = normalizeTrackHash(trackTag.getString(NBTKEY_HASH));
                long durationMillis = trackTag.getLong(NBTKEY_DURATION_MS);

                if (normalizedHash == null || durationMillis <= 0L
                    || durationMillis > MAX_TRACK_DURATION_MS
                    || containsTrack(normalizedHash)) {
                    continue;
                }

                playlist.add(new PlaylistTrack(normalizedHash, durationMillis));
            }
        }

        // Current track
        currentTrackIndex = nbt.hasKey(NBTKEY_TRACK_INDEX, NBT.TAG_INT) ? nbt.getInteger(NBTKEY_TRACK_INDEX) : -1;
        currentTrackHash = nbt.hasKey(NBTKEY_TRACK_HASH, NBT.TAG_STRING) ? nbt.getString(NBTKEY_TRACK_HASH) : "";

        // Playback timeline
        playbackPositionMillis = nbt.hasKey(NBTKEY_TRACK_POSITION_MS, NBT.TAG_LONG)
            ? Math.max(0L, nbt.getLong(NBTKEY_TRACK_POSITION_MS))
            : 0L;
        currentTrackDurationMillis = nbt.hasKey(NBTKEY_TRACK_DURATION_MS, NBT.TAG_LONG)
            ? nbt.getLong(NBTKEY_TRACK_DURATION_MS)
            : -1L;

        if (currentTrackDurationMillis <= 0L) {
            currentTrackDurationMillis = -1L;
        }

        if (currentTrackDurationMillis > 0L) {
            playbackPositionMillis = Math.min(playbackPositionMillis, currentTrackDurationMillis);
        }

        // Playback generation
        playbackGeneration = nbt.hasKey(NBTKEY_GENERATION, NBT.TAG_LONG) ? nbt.getLong(NBTKEY_GENERATION) : 0L;

        playing = false;
        playbackStartedAtMillis = 0L;
    }

    @Override
    public void getWailaNBTData(EntityPlayerMP player, TileEntity tile, NBTTagCompound tag, World world, int x, int y,
        int z) {
        super.getWailaNBTData(player, tile, tag, world, x, y, z);

        tag.setInteger("progressSingleBlock", (int) (getPlaybackPositionMillis() / 50L));
        tag.setInteger("maxProgressSingleBlock", (int) (Math.max(0L, currentTrackDurationMillis) / 50L));
    }

    // -------------------------------------------------------- Sync Stream

    @Override
    public void writeToStream(ByteBuf buffer) {
        super.writeToStream(buffer);

        buffer.writeLong(musicPlayerUUID.getMostSignificantBits());
        buffer.writeLong(musicPlayerUUID.getLeastSignificantBits());

        buffer.writeBoolean(playRequested);
        buffer.writeBoolean(playing);

        ByteBufUtils.writeUTF8String(buffer, currentTrackHash);

        buffer.writeInt(currentTrackIndex);
        buffer.writeLong(currentTrackDurationMillis);

        long position = playing ? getPlaybackPositionMillis() : playbackPositionMillis;

        buffer.writeLong(position);
        buffer.writeLong(playbackGeneration);

        buffer.writeDouble(volume);
        buffer.writeBoolean(spatial);

        buffer.writeInt(rangeXNegative);
        buffer.writeInt(rangeXPositive);
        buffer.writeInt(rangeYNegative);
        buffer.writeInt(rangeYPositive);
        buffer.writeInt(rangeZNegative);
        buffer.writeInt(rangeZPositive);
    }

    @Override
    public void readFromStream(ByteBuf buffer) {
        super.readFromStream(buffer);

        musicPlayerUUID = new UUID(buffer.readLong(), buffer.readLong());

        playRequested = buffer.readBoolean();
        playing = buffer.readBoolean();

        currentTrackHash = ByteBufUtils.readUTF8String(buffer);

        currentTrackIndex = buffer.readInt();
        currentTrackDurationMillis = buffer.readLong();

        playbackPositionMillis = buffer.readLong();
        playbackGeneration = buffer.readLong();
        playbackStartedAtMillis = System.currentTimeMillis();

        volume = clampVolume(buffer.readDouble());
        spatial = buffer.readBoolean();

        rangeXNegative = clampRangeOffset(buffer.readInt());
        rangeXPositive = clampRangeOffset(buffer.readInt());
        rangeYNegative = clampRangeOffset(buffer.readInt());
        rangeYPositive = clampRangeOffset(buffer.readInt());
        rangeZNegative = clampRangeOffset(buffer.readInt());
        rangeZPositive = clampRangeOffset(buffer.readInt());
    }

    // ----------

    @Override
    public void onBlockDestroyed() {
        super.onBlockDestroyed();

    }

    @Override
    public void onRemoval() {
        super.onRemoval();

        IGregTechTileEntity baseTile = getBaseMetaTileEntity();

        if (baseTile != null && baseTile.isClientSide()) {
            MusicPlayerAudioController.onBlockRemoved(
                baseTile.getWorld().provider.dimensionId,
                baseTile.getXCoord(),
                baseTile.getYCoord(),
                baseTile.getZCoord(),
                musicPlayerUUID);
        }
    }
}
