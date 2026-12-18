package com.lstrings.gtmusic.api.audio.codec;

import java.io.ByteArrayOutputStream;
import java.net.URL;
import javazoom.jl.decoder.Bitstream;
import javazoom.jl.decoder.Decoder;
import javazoom.jl.decoder.Header;
import javazoom.jl.decoder.JavaLayerException;
import javazoom.jl.decoder.SampleBuffer;

import javax.sound.sampled.AudioFormat;

import paulscode.sound.ICodec;
import paulscode.sound.SoundBuffer;
import paulscode.sound.SoundSystemConfig;

/**
 * MP3 (MPEG-2 Audio Layer III) implementation for GTMusic.
 */
public final class Mp3Codec implements ICodec {

    private Bitstream bitstream;
    private Decoder decoder;

    private AudioFormat audioFormat;

    private boolean initialized;
    private boolean endOfStream;

    private byte[] pendingPcm;

    @Override
    public synchronized boolean initialize(URL url) {
        cleanup();

        if (url == null) {
            return false;
        }

        try {
            bitstream = new Bitstream(url.openStream());
            decoder = new Decoder();

            initialized = true;
            endOfStream = false;

            // Decode the first frame to establish the audio format.
            pendingPcm = readFrame();

            if (pendingPcm == null || audioFormat == null) {
                cleanup();
                return false;
            }

            return true;

        } catch (Exception e) {
            cleanup();
            return false;
        }
    }

    @Override
    public synchronized boolean initialized() {
        return initialized;
    }

    @Override
    public synchronized SoundBuffer read() {
        if (!initialized || endOfStream && pendingPcm == null) {
            return null;
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();

        int targetSize = SoundSystemConfig.getStreamingBufferSize();

        try {
            while (output.size() < targetSize && !endOfStream) {
                byte[] pcm = nextFrame();

                if (pcm == null) {
                    break;
                }

                output.write(pcm, 0, pcm.length);
            }

        } catch (Exception e) {
            endOfStream = true;
        }

        if (output.size() == 0) {
            return null;
        }

        return new SoundBuffer(output.toByteArray(), audioFormat);
    }

    @Override
    public synchronized SoundBuffer readAll() {
        if (!initialized || endOfStream && pendingPcm == null) {
            return null;
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();

        try {
            while (!endOfStream || pendingPcm != null) {
                byte[] pcm = nextFrame();

                if (pcm == null) {
                    break;
                }

                output.write(pcm, 0, pcm.length);
            }

        } catch (Exception e) {
            endOfStream = true;
        }

        if (output.size() == 0) {
            return null;
        }

        return new SoundBuffer(output.toByteArray(), audioFormat);
    }

    /**
     * Returns the pending first frame if available.
     * Otherwise, decodes the next frame from the stream.
     */
    private byte[] nextFrame() throws JavaLayerException {
        if (pendingPcm != null) {
            byte[] pcm = pendingPcm;
            pendingPcm = null;
            return pcm;
        }

        return readFrame();
    }

    private byte[] readFrame() throws JavaLayerException {
        if (bitstream == null || decoder == null || endOfStream) {
            return null;
        }

        Header header = bitstream.readFrame();

        if (header == null) {
            endOfStream = true;
            return null;
        }

        try {
            SampleBuffer decoded = (SampleBuffer) decoder.decodeFrame(header, bitstream);

            if (decoded == null) {
                endOfStream = true;
                return null;
            }

            int channels = decoded.getChannelCount();
            int sampleRate = decoded.getSampleFrequency();

            if (channels != 1 && channels != 2) {
                throw new IllegalStateException("Unsupported MP3 channel count: " + channels);
            }

            if (audioFormat == null) {
                audioFormat = new AudioFormat(sampleRate, 16, channels, true, false);

            } else if ((int) audioFormat.getSampleRate() != sampleRate || audioFormat.getChannels() != channels) {

                throw new IllegalStateException("MP3 format changed during playback");
            }

            short[] samples = decoded.getBuffer();
            int sampleCount = decoded.getBufferLength();

            byte[] pcm = new byte[sampleCount * 2];

            for (int i = 0; i < sampleCount; i++) {
                short sample = samples[i];

                // Signed 16-bit little-endian PCM.
                pcm[i * 2] = (byte) sample;
                pcm[i * 2 + 1] = (byte) (sample >> 8);
            }

            return pcm;

        } finally {
            bitstream.closeFrame();
        }
    }

    @Override
    public synchronized boolean endOfStream() {
        return endOfStream && pendingPcm == null;
    }

    @Override
    public synchronized void cleanup() {
        initialized = false;
        endOfStream = false;

        audioFormat = null;
        pendingPcm = null;
        decoder = null;

        if (bitstream != null) {
            try {
                bitstream.close();
            } catch (Exception ignored) {}

            bitstream = null;
        }
    }

    @Override
    public synchronized AudioFormat getAudioFormat() {
        return audioFormat;
    }

    @Override
    public void reverseByteOrder(boolean reverse) {
        // Output is always signed 16-bit little-endian PCM.
    }
}
