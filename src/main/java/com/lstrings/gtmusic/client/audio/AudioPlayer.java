package com.lstrings.gtmusic.client.audio;

import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.util.concurrent.CompletableFuture;

import com.lstrings.gtmusic.api.audio.codec.UniversalCodec;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import paulscode.sound.SoundSystem;
import paulscode.sound.SoundSystemConfig;

@SideOnly(Side.CLIENT)
public final class AudioPlayer {

    public enum State {
        EMPTY,
        READY,
        SEEKING,
        PLAYING,
        PAUSED,
        STOPPED,
        ERROR
    }

    private final SoundSystem soundSystem;
    private final String sourceName;

    private volatile State state = State.EMPTY;
    private volatile Throwable lastError;

    private File loadedFile;

    private boolean sourceCreated;
    private boolean priority = true;

    private boolean mono;

    private float volume = 1.0f;

    private int attenuationModel = SoundSystemConfig.ATTENUATION_NONE;
    private float distanceOrRolloff = 0.0f;

    private float x;
    private float y;
    private float z;

    private long positionMillis;
    private long lastPositionUpdateNanos;
    private long sourceStartNanos;

    private long durationMillis = -1L;

    private CompletableFuture<UniversalCodec> pendingCodec;
    private long prepareStartNanos;
    private long lastPrepareMillis;

    /**
     * Logical position at which the current SoundSystem source began.
     * SoundSystem's millisecondsPlayed() is relative to the recreated source.
     */
    private long sourcePositionOffsetMillis;

    public AudioPlayer(SoundSystem soundSystem, String sourceName) {
        if (soundSystem == null) {
            throw new IllegalArgumentException("SoundSystem cannot be null");
        }

        if (sourceName == null || sourceName.trim()
            .isEmpty()) {
            throw new IllegalArgumentException("Source name cannot be empty");
        }

        this.soundSystem = soundSystem;
        this.sourceName = sourceName;
    }

    // ---------------------------------------------------------------------
    // Loading
    // ---------------------------------------------------------------------

    public synchronized void load(File file) throws IOException {
        load(file, -1L);
    }

    public synchronized void load(File file, long durationMillis) throws IOException {
        if (file == null || !file.isFile()) {
            throw new IOException("Audio file does not exist: " + file);
        }

        unload();

        loadedFile = file.getAbsoluteFile();
        this.durationMillis = durationMillis > 0 ? durationMillis : -1L;

        positionMillis = 0;
        sourcePositionOffsetMillis = 0;
        lastPositionUpdateNanos = 0;
        sourceStartNanos = 0;

        lastError = null;
        state = State.READY;
    }

    public synchronized void unload() {
        stopSource();

        loadedFile = null;
        positionMillis = 0;

        durationMillis = -1L;
        sourcePositionOffsetMillis = 0;

        lastError = null;
        state = State.EMPTY;
    }

    public synchronized boolean isLoaded() {
        return loadedFile != null;
    }

    // -------------------------------------------------------- Playback controls

    public synchronized void play() {
        if (loadedFile == null) {
            throw new IllegalStateException("No audio file loaded");
        }

        if (state == State.PLAYING) {
            return;
        }

        // Resume an existing paused source.
        if (state == State.PAUSED && sourceCreated) {
            soundSystem.play(sourceName);

            state = State.PLAYING;
            lastPositionUpdateNanos = System.nanoTime();
            return;
        }

        // A new streaming source always starts at the beginning.
        if (state == State.STOPPED || state == State.ERROR) {
            positionMillis = 0;
        }

        if (state == State.SEEKING) {
            return;
        }

        startSource();
    }

    public synchronized void pause() {
        if (state != State.PLAYING || !sourceCreated) {
            return;
        }

        updatePosition();

        soundSystem.pause(sourceName);

        state = State.PAUSED;
        lastPositionUpdateNanos = 0;
    }

    public synchronized void stop() {
        stopSource();

        positionMillis = 0;
        lastPositionUpdateNanos = 0;

        lastError = null;

        state = loadedFile != null ? State.READY : State.EMPTY;
    }

    public synchronized boolean isPlaying() {
        refreshState();
        return state == State.PLAYING;
    }

    // public synchronized boolean isPaused() {
    // return state == State.PAUSED;
    // }

    public synchronized State getState() {
        refreshState();
        return state;
    }

    public Throwable getLastError() {
        return lastError;
    }

    // -------------------------------------------------------- Position / Seeking

    public synchronized void seek(long requestedPositionMillis) throws IOException {
        if (loadedFile == null) {
            throw new IOException("No audio file loaded");
        }

        if (requestedPositionMillis < 0) {
            throw new IOException("Position cannot be negative");
        }

        long target = requestedPositionMillis;

        if (durationMillis >= 0) {
            target = Math.min(target, durationMillis);
        }

        boolean wasPlaying = state == State.PLAYING || state == State.SEEKING;
        boolean wasStopped = state == State.STOPPED;

        stopSource();

        positionMillis = target;
        sourcePositionOffsetMillis = target;

        lastPositionUpdateNanos = 0;
        sourceStartNanos = 0;

        if (wasPlaying) {
            startSource();
        } else {
            // A paused player becomes READY; play() then starts from the new position.
            state = wasStopped ? State.STOPPED : State.READY;
        }
    }

    public synchronized long getPositionMillis() {
        updatePosition();
        return positionMillis;
    }

    public synchronized long getDurationMillis() {
        return durationMillis;
    }

    // -------------------------------------------------------- Volume

    public synchronized void setVolume(float volume) {
        this.volume = clamp(volume, 0.0f, 1.0f);

        if (sourceCreated) {
            soundSystem.setVolume(sourceName, this.volume);
        }
    }

    public float getVolume() {
        return volume;
    }

    // -------------------------------------------------------- Source configuration

    public synchronized void setPriority(boolean priority) {
        this.priority = priority;

        if (sourceCreated) {
            soundSystem.setPriority(sourceName, priority);
        }
    }

    public synchronized void setAttenuation(int model, float distanceOrRolloff) {
        this.attenuationModel = model;
        this.distanceOrRolloff = distanceOrRolloff;

        if (sourceCreated) {
            soundSystem.setAttenuation(sourceName, model);
            soundSystem.setDistOrRoll(sourceName, distanceOrRolloff);
        }
    }

    public synchronized void setPosition(float x, float y, float z) {
        this.x = x;
        this.y = y;
        this.z = z;

        if (sourceCreated) {
            soundSystem.setPosition(sourceName, x, y, z);
        }
    }

    // -------------------------------------------------------- Internal source lifecycle

    private void startSource() {
        if (loadedFile == null) {
            fail(new IllegalStateException("No audio file loaded"));
            return;
        }

        try {
            // Aim ahead by the last preparation time, so the audio does not start late.
            if (positionMillis > 0) {
                positionMillis += lastPrepareMillis;

                if (durationMillis > 0) {
                    positionMillis = Math.min(positionMillis, durationMillis);
                }
            }

            String url = loadedFile.toURI()
                .toURL()
                .toExternalForm();

            String separator = "?";

            if (positionMillis > 0) {
                url += separator + "gtmusic_seek_ms=" + positionMillis;
                separator = "&";
            }

            if (mono) {
                url += separator + "gtmusic_mono=1";
            }

            prepareStartNanos = System.nanoTime();
            pendingCodec = UniversalCodec.prepare(new URL(url));
            state = State.SEEKING;

        } catch (Exception e) {
            fail(e);
        }
    }

    /** Polled from getState(); creates the source once the decoder is ready. */
    private void finishStart() {
        if (state != State.SEEKING || pendingCodec == null || !pendingCodec.isDone()) {
            return;
        }

        CompletableFuture<UniversalCodec> done = pendingCodec;
        pendingCodec = null;

        try {
            UniversalCodec codec = done.join();
            lastPrepareMillis = (System.nanoTime() - prepareStartNanos) / 1_000_000L;

            URL audioUrl = new URL(
                loadedFile.toURI()
                    .toURL()
                    .toExternalForm() + "?gtmusic_token="
                    + UniversalCodec.stage(codec));

            sourcePositionOffsetMillis = positionMillis;

            // The URL identifies the actual file.
            // The extension swap tells the SoundSystemConfig to use UniversalCodec.
            soundSystem.newStreamingSource(
                priority,
                sourceName,
                audioUrl,
                getCodecFilename(loadedFile),
                false,
                x,
                y,
                z,
                attenuationModel,
                distanceOrRolloff);

            sourceCreated = true;

            soundSystem.setVolume(sourceName, volume);

            soundSystem.play(sourceName);

            sourceStartNanos = System.nanoTime();
            lastPositionUpdateNanos = sourceStartNanos;

            state = State.PLAYING;

        } catch (Exception e) {
            fail(e);
        }
    }

    private synchronized void stopSource() {
        if (pendingCodec != null) {
            // Close the decoder whenever it finishes; nobody will use it.
            pendingCodec.thenAccept(UniversalCodec::cleanup);
            pendingCodec = null;
        }

        if (!sourceCreated) {
            return;
        }

        // Invalidate locally before queuing SoundSystem cleanup.
        sourceCreated = false;
        sourceStartNanos = 0;
        lastPositionUpdateNanos = 0;

        try {
            soundSystem.stop(sourceName);
        } catch (RuntimeException ignored) {}

        try {
            soundSystem.removeSource(sourceName);
        } catch (RuntimeException ignored) {}
    }

    // -------------------------------------------------------- Playback Position / State Tracking

    private synchronized void updatePosition() {
        if (state != State.PLAYING || !sourceCreated) {
            return;
        }

        float nativePosition;

        try {
            // Returns false, without logging, if the source doesn't exist yet.
            if (!soundSystem.playing(sourceName)) {
                return;
            }

            nativePosition = soundSystem.millisecondsPlayed(sourceName);
        } catch (RuntimeException exception) {
            sourceCreated = false;
            sourceStartNanos = 0;
            lastPositionUpdateNanos = 0;
            state = State.STOPPED;
            return;
        }

        if (nativePosition >= 0) {
            positionMillis = sourcePositionOffsetMillis + (long) nativePosition;
            lastPositionUpdateNanos = System.nanoTime();
            return;
        }

        long now = System.nanoTime();

        if (lastPositionUpdateNanos == 0) {
            lastPositionUpdateNanos = now;
            return;
        }

        long elapsedNanos = now - lastPositionUpdateNanos;
        lastPositionUpdateNanos = now;

        positionMillis += (long) (elapsedNanos / 1_000_000.0);
    }

    private synchronized void refreshState() {
        finishStart();

        if (state != State.PLAYING || !sourceCreated) {
            return;
        }

        if (System.nanoTime() - sourceStartNanos < 500_000_000L) {
            return;
        }

        boolean playing;

        try {
            playing = soundSystem.playing(sourceName);
        } catch (RuntimeException exception) {
            sourceCreated = false;
            sourceStartNanos = 0;
            lastPositionUpdateNanos = 0;
            state = State.STOPPED;
            return;
        }

        if (!playing) {
            updatePosition();

            if (sourceCreated) {
                stopSource();
            }

            state = State.STOPPED;
            lastPositionUpdateNanos = 0;
        }
    }

    private void fail(Throwable error) {
        lastError = error;
        state = State.ERROR;
        stopSource();
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    public String getSourceName() {
        return sourceName;
    }

    private static String getCodecFilename(File file) {
        String name = file.getName();
        String lowerName = name.toLowerCase(java.util.Locale.ROOT);

        if (lowerName.endsWith(".flac")) {
            return name.substring(0, name.length() - 5) + ".gtmflac";
        }

        if (lowerName.endsWith(".mp3")) {
            return name.substring(0, name.length() - 4) + ".gtmmp3";
        }

        if (lowerName.endsWith(".ogg")) {
            return name.substring(0, name.length() - 4) + ".gtmogg";
        }

        return name;
    }

    public synchronized void setMono(boolean mono) {
        this.mono = mono;
    }
}
