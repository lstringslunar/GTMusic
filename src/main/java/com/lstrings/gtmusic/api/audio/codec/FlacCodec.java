package com.lstrings.gtmusic.api.audio.codec;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;

import javax.sound.sampled.AudioFormat;

import org.jflac.FLACDecoder;
import org.jflac.frame.Frame;
import org.jflac.metadata.StreamInfo;
import org.jflac.util.ByteData;

import paulscode.sound.ICodec;
import paulscode.sound.SoundBuffer;
import paulscode.sound.SoundSystemConfig;

/**
 * FLAC (Free Lossless Audio Codec) implementation for GTMusic.
 */
public final class FlacCodec implements ICodec {

    private InputStream inputStream;
    private FLACDecoder decoder;

    private AudioFormat audioFormat;

    private boolean initialized;
    private boolean endOfStream;

    private int bitsPerSample;

    @Override
    public synchronized boolean initialize(URL url) {
        cleanup();

        if (url == null) {
            return false;
        }

        try {
            inputStream = url.openStream();
            decoder = new FLACDecoder(inputStream);

            decoder.readMetadata();

            StreamInfo info = decoder.getStreamInfo();

            if (info == null) {
                cleanup();
                return false;
            }

            int channels = info.getChannels();
            bitsPerSample = info.getBitsPerSample();

            if (channels != 1 && channels != 2) {
                cleanup();
                return false;
            }

            if (bitsPerSample != 8 && bitsPerSample != 16 && bitsPerSample != 24) {
                cleanup();
                return false;
            }

            audioFormat = new AudioFormat(info.getSampleRate(), 16, channels, true, false);

            initialized = true;
            endOfStream = false;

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
        if (!initialized || endOfStream) {
            return null;
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();

        int targetSize = SoundSystemConfig.getStreamingBufferSize();

        try {
            while (output.size() < targetSize && !endOfStream) {
                byte[] pcm = readFrame();

                if (pcm == null) {
                    break;
                }

                output.write(pcm, 0, pcm.length);
            }
        } catch (IOException e) {
            cleanup();
            return null;
        }

        if (output.size() == 0) {
            return null;
        }

        return new SoundBuffer(output.toByteArray(), audioFormat);
    }

    @Override
    public synchronized SoundBuffer readAll() {
        if (!initialized || endOfStream) {
            return null;
        }

        ByteArrayOutputStream output = new ByteArrayOutputStream();

        try {
            while (!endOfStream) {
                byte[] pcm = readFrame();

                if (pcm == null) {
                    break;
                }

                output.write(pcm, 0, pcm.length);
            }
        } catch (IOException e) {
            cleanup();
            return null;
        }

        if (output.size() == 0) {
            return null;
        }

        return new SoundBuffer(output.toByteArray(), audioFormat);
    }

    private byte[] readFrame() throws IOException {
        while (true) {
            Frame frame = decoder.readNextFrame();

            if (frame == null) {
                endOfStream = true;
                return null;
            }

            ByteData decoded = decoder.decodeFrame(frame, null);

            if (decoded == null) {
                throw new IOException("FLAC decoder returned null for a valid frame");
            }

            if (decoded.getLen() == 0) {
                continue;
            }

            byte[] source = decoded.getData();
            int length = decoded.getLen();

            if (bitsPerSample == 16) {
                byte[] result = new byte[length];
                System.arraycopy(source, 0, result, 0, length);
                return result;
            }

            int bytesPerSample = bitsPerSample / 8;
            int sampleCount = length / bytesPerSample;

            byte[] result = new byte[sampleCount * 2];

            if (bitsPerSample == 8) {
                for (int i = 0; i < sampleCount; i++) {
                    int unsignedSample = source[i] & 0xFF;
                    short sample = (short) ((unsignedSample - 128) << 8);

                    result[i * 2] = (byte) sample;
                    result[i * 2 + 1] = (byte) (sample >> 8);
                }
            } else if (bitsPerSample == 24) {
                for (int i = 0; i < sampleCount; i++) {
                    int sourceIndex = i * 3;
                    int resultIndex = i * 2;

                    // Discard the least significant 8 bits.
                    result[resultIndex] = source[sourceIndex + 1];
                    result[resultIndex + 1] = source[sourceIndex + 2];
                }
            }

            return result;
        }
    }

    @Override
    public synchronized boolean endOfStream() {
        return endOfStream;
    }

    @Override
    public synchronized void cleanup() {
        initialized = false;
        endOfStream = false;

        audioFormat = null;
        decoder = null;

        if (inputStream != null) {
            try {
                inputStream.close();
            } catch (IOException ignored) {}

            inputStream = null;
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
