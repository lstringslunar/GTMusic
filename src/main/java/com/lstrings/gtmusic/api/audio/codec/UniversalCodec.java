package com.lstrings.gtmusic.api.audio.codec;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.URL;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.sound.sampled.AudioFormat;

import paulscode.sound.ICodec;
import paulscode.sound.SoundBuffer;
import paulscode.sound.SoundSystemConfig;

/**
 * Universal audio codec dispatcher for GTMusic.
 */
public final class UniversalCodec implements ICodec {

    private static final String SEEK_PARAMETER = "gtmusic_seek_ms";
    private static final String MONO_PARAMETER = "gtmusic_mono";

    private interface CodecFactory {

        ICodec create();
    }

    // Actual extension and codec.
    private static final Map<String, CodecFactory> CODECS = new HashMap<>();

    // GTMusic private extension. Exposed to SoundSystem, does not override existing ones
    private static final String[] GTMUSIC_EXTENSIONS = { "gtmflac", "gtmmp3", "gtmogg" };

    static {
        registerFormat("flac", FlacCodec::new);
        registerFormat("mp3", Mp3Codec::new);
        registerFormat("ogg", OggVorbisCodec::new);
    }

    private ICodec delegate;
    private boolean reverseByteOrder;

    private SoundBuffer pendingBuffer;

    private static final String TOKEN_PREFIX = "gtmusic_token=";
    private static final Map<String, UniversalCodec> PREPARED = new ConcurrentHashMap<>();
    private static final ExecutorService PREPARER = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "GTMusic-Codec-Preparation");
        thread.setDaemon(true);
        return thread;
    });
    private String adoptedToken;
    private boolean downmix; // stereo to mono; OpenAL only positions mono sources

    /** Opens and seeks a decoder off the game and SoundSystem threads. */
    public static CompletableFuture<UniversalCodec> prepare(URL url) {
        return CompletableFuture.supplyAsync(() -> {
            UniversalCodec codec = new UniversalCodec();
            codec.reverseByteOrder(true); // LWJGL asks for this; must be set before decoding
            if (!codec.initialize(url)) {
                throw new IllegalStateException("Could not prepare decoder for " + url);
            }
            return codec;
        }, PREPARER);
    }

    /** Parks a prepared decoder until SoundSystem asks for it by token. */
    public static String stage(UniversalCodec prepared) {
        String token = UUID.randomUUID()
            .toString();
        PREPARED.put(token, prepared);
        return token;
    }

    private static synchronized void registerFormat(String extension, CodecFactory factory) {
        if (extension == null || extension.trim()
            .isEmpty()) {
            throw new IllegalArgumentException("Extension cannot be empty");
        }

        if (factory == null) {
            throw new IllegalArgumentException("Codec factory cannot be null");
        }

        CODECS.put(
            extension.trim()
                .toLowerCase(Locale.ROOT),
            factory);
    }

    /*
     * Old method, could be overridden by other mods.
     * public static synchronized void register() throws Exception {
     * for (String extension : CODECS.keySet()) {
     * SoundSystemConfig.setCodec(extension, UniversalCodec.class);
     * }
     */

    public static synchronized void register() throws Exception {
        for (String extension : GTMUSIC_EXTENSIONS) {
            SoundSystemConfig.setCodec(extension, UniversalCodec.class);
        }
    }

    // public static synchronized Set<String> getSupportedExtensions() {
    // return Collections.unmodifiableSet(new HashSet<>(CODECS.keySet()));
    // }

    public static synchronized boolean supportsExtension(String extension) {
        if (extension == null) {
            return false;
        }

        String normalized = extension.trim()
            .toLowerCase(Locale.ROOT);

        if (normalized.startsWith(".")) {
            normalized = normalized.substring(1);
        }

        return !normalized.isEmpty() && CODECS.containsKey(normalized);
    }

    @Override
    public synchronized boolean initialize(URL url) {
        String query = url == null ? null : url.getQuery();

        if (query == null || !query.startsWith(TOKEN_PREFIX)) {
            return initializeDirect(url);
        }

        String token = query.substring(TOKEN_PREFIX.length());

        // SoundSystem initializes a streaming codec twice (play, then preLoad).
        if (token.equals(adoptedToken) && delegate != null) {
            return true;
        }

        UniversalCodec prepared = PREPARED.remove(token);

        if (prepared == null) {
            return false;
        }

        cleanup();
        delegate = prepared.delegate;
        pendingBuffer = prepared.pendingBuffer;
        downmix = prepared.downmix;
        adoptedToken = token;
        return true;
    }

    private boolean initializeDirect(URL url) {
        cleanup();

        if (url == null) {
            return false;
        }

        String path = url.getPath();
        int dot = path.lastIndexOf('.');

        if (dot < 0) {
            return false;
        }

        String extension = path.substring(dot + 1)
            .toLowerCase(Locale.ROOT);

        CodecFactory factory;

        synchronized (UniversalCodec.class) {
            factory = CODECS.get(extension);
        }

        if (factory == null) {
            return false;
        }

        try {
            long seekMillis = getSeekOffset(url);
            downmix = hasParameter(url, MONO_PARAMETER);
            URL audioUrl = stripQuery(url);

            delegate = factory.create();
            delegate.reverseByteOrder(reverseByteOrder);

            if (!delegate.initialize(audioUrl)) {
                cleanup();
                return false;
            }

            if (seekMillis > 0 && !seekTo(seekMillis)) {
                cleanup();
                return false;
            }

            return true;
        } catch (Exception e) {
            cleanup();
            return false;
        }
    }

    private static boolean hasParameter(URL url, String name) {
        String query = url.getQuery();
        return query != null && ("&" + query + "&").contains("&" + name + "=1&");
    }

    private static boolean canDownmix(AudioFormat format) {
        return format != null && format.getChannels() == 2 && format.getSampleSizeInBits() == 16;
    }

    private AudioFormat outputFormat(AudioFormat format) {
        if (!downmix || !canDownmix(format)) {
            return format;
        }

        return new AudioFormat(
            format.getEncoding(),
            format.getSampleRate(),
            16,
            1,
            2,
            format.getFrameRate(),
            format.isBigEndian());
    }

    /** Averages left and right of 16-bit stereo PCM. Other formats pass through unchanged. */
    private SoundBuffer toOutput(SoundBuffer buffer) {
        if (!downmix || buffer == null || buffer.audioData == null || !canDownmix(buffer.audioFormat)) {
            return buffer;
        }

        boolean big = buffer.audioFormat.isBigEndian();
        byte[] in = buffer.audioData;
        int frames = in.length / 4;
        byte[] out = new byte[frames * 2];

        for (int i = 0; i < frames; i++) {
            int left = big ? (in[i * 4] << 8) | (in[i * 4 + 1] & 0xFF) : (in[i * 4 + 1] << 8) | (in[i * 4] & 0xFF);
            int right = big ? (in[i * 4 + 2] << 8) | (in[i * 4 + 3] & 0xFF)
                : (in[i * 4 + 3] << 8) | (in[i * 4 + 2] & 0xFF);
            int mono = (left + right) / 2;

            out[i * 2] = (byte) (big ? mono >> 8 : mono);
            out[i * 2 + 1] = (byte) (big ? mono : mono >> 8);
        }

        return new SoundBuffer(out, outputFormat(buffer.audioFormat));
    }

    private long getSeekOffset(URL url) {
        String query = url.getQuery();

        if (query == null || query.isEmpty()) {
            return 0;
        }

        for (String parameter : query.split("&")) {
            String[] pair = parameter.split("=", 2);

            if (pair.length != 2 || !SEEK_PARAMETER.equals(pair[0])) {
                continue;
            }

            try {
                return Math.max(0L, Long.parseLong(pair[1]));
            } catch (NumberFormatException ignored) {
                return 0;
            }
        }

        return 0;
    }

    /**
     * Removes the seek query parameter before passing the URL to the
     * underlying codec. In particular, file URLs cannot be opened with
     * an appended query string.
     */
    private URL stripQuery(URL url) throws Exception {
        URI uri = url.toURI();

        if (uri.getQuery() == null) {
            return url;
        }

        return new URI(uri.getScheme(), uri.getAuthority(), uri.getPath(), null, uri.getFragment()).toURL();
    }

    /**
     * Decodes and discards PCM until the requested position is reached.
     * The buffer containing the target position is retained, with its
     * leading bytes removed.
     */
    private boolean seekTo(long positionMillis) {
        long remainingBytes = -1L;

        while (true) {
            SoundBuffer buffer = delegate.read();

            if (buffer == null || buffer.audioData == null) {
                return delegate.endOfStream();
            }

            AudioFormat format = delegate.getAudioFormat();

            if (format == null) {
                return false;
            }

            int frameSize = format.getFrameSize();
            float frameRate = format.getFrameRate();

            if (frameSize <= 0 || frameRate <= 0 || Float.isNaN(frameRate)) {
                return false;
            }

            if (remainingBytes < 0) {
                double frames = positionMillis * (double) frameRate / 1000.0;
                remainingBytes = (long) frames * frameSize;
            }

            byte[] data = buffer.audioData;

            if (data.length % frameSize != 0) {
                return false;
            }

            if (remainingBytes >= data.length) {
                remainingBytes -= data.length;

                if (remainingBytes == 0) {
                    return true;
                }

                continue;
            }

            int skip = (int) remainingBytes;
            skip -= skip % frameSize;

            if (skip < data.length) {
                byte[] remainder = new byte[data.length - skip];
                System.arraycopy(data, skip, remainder, 0, remainder.length);

                pendingBuffer = new SoundBuffer(remainder, format);
            }

            return true;
        }
    }

    @Override
    public synchronized boolean initialized() {
        return delegate != null && delegate.initialized();
    }

    @Override
    public synchronized SoundBuffer read() {
        if (pendingBuffer != null) {
            SoundBuffer result = pendingBuffer;
            pendingBuffer = null;
            return toOutput(result);
        }

        return delegate == null ? null : toOutput(delegate.read());
    }

    @Override
    public synchronized SoundBuffer readAll() {
        if (delegate == null) {
            return null;
        }

        if (pendingBuffer == null) {
            return toOutput(delegate.readAll());
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        AudioFormat format = pendingBuffer.audioFormat;

        output.write(pendingBuffer.audioData, 0, pendingBuffer.audioData.length);
        pendingBuffer = null;

        SoundBuffer remainder;

        while ((remainder = delegate.read()) != null) {
            if (remainder.audioData != null) {
                output.write(remainder.audioData, 0, remainder.audioData.length);
            }
        }

        return toOutput(new SoundBuffer(output.toByteArray(), format));
    }

    @Override
    public synchronized boolean endOfStream() {
        return pendingBuffer == null && (delegate == null || delegate.endOfStream());
    }

    @Override
    public synchronized void cleanup() {
        if (delegate != null) {
            delegate.cleanup();
            delegate = null;
        }

        pendingBuffer = null;
        adoptedToken = null;
        downmix = false;
    }

    @Override
    public synchronized AudioFormat getAudioFormat() {
        return delegate == null ? null : outputFormat(delegate.getAudioFormat());
    }

    @Override
    public synchronized void reverseByteOrder(boolean reverse) {
        reverseByteOrder = reverse;

        if (delegate != null) {
            delegate.reverseByteOrder(reverse);
        }
    }
}
