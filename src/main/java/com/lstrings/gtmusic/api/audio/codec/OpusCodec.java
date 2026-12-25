package com.lstrings.gtmusic.api.audio.codec;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.DataInputStream;
import java.io.IOException;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

import javax.sound.sampled.AudioFormat;

import io.github.jaredmdobson.concentus.OpusDecoder;
import io.github.jaredmdobson.concentus.OpusException;
import paulscode.sound.ICodec;
import paulscode.sound.SoundBuffer;
import paulscode.sound.SoundSystemConfig;

/**
 * Opus implementation for GTMusic.
 */
public final class OpusCodec implements ICodec {

    private static final int SAMPLE_RATE = 48000;
    private static final int MAX_PACKET_SAMPLES = 5760;
    private static final int MAX_PACKET_SIZE = 16 * 1024 * 1024;

    private OggPageReader oggReader;
    private OpusDecoder decoder;

    private AudioFormat audioFormat;
    private short[] decodeBuffer;

    private int channels;
    private int preSkipSamples;
    private int preSkipRemaining;

    private long previousAudioGranulePosition;
    private boolean hasPreviousAudioGranule;

    private boolean initialized;
    private boolean endOfStream;

    @Override
    public synchronized boolean initialize(URL url) {
        cleanup();

        if (url == null) {
            return false;
        }

        try {
            oggReader = new OggPageReader(url);

            readHeaders();

            decoder = new OpusDecoder(SAMPLE_RATE, channels);
            decodeBuffer = new short[MAX_PACKET_SAMPLES * channels];

            audioFormat = new AudioFormat(SAMPLE_RATE, 16, channels, true, false);

            initialized = true;
            endOfStream = false;

            return true;

        } catch (Exception e) {
            cleanup();
            return false;
        }
    }

    private void readHeaders() throws IOException {
        int headerCount = 0;

        while (headerCount < 2) {
            OggPage page = oggReader.readPage();

            if (page == null) {
                throw new IOException("Ogg stream ended before its Opus headers");
            }

            for (int i = 0; i < page.packets.size(); i++) {
                byte[] packet = page.packets.get(i);

                if (headerCount == 0) {
                    parseOpusHead(packet);
                } else {
                    if (!hasSignature(packet, "OpusTags")) {
                        throw new IOException("Missing OpusTags packet");
                    }

                    oggReader.defer(page, i + 1);
                }

                headerCount++;

                if (headerCount == 2) {
                    break;
                }
            }

            if (page.eos && headerCount < 2) {
                throw new IOException("Ogg stream ended before its Opus headers");
            }
        }
    }

    private void parseOpusHead(byte[] packet) throws IOException {
        if (packet == null || packet.length != 19 || !hasSignature(packet, "OpusHead")) {
            throw new IOException("Invalid OpusHead packet");
        }

        int version = packet[8] & 0xFF;
        channels = packet[9] & 0xFF;

        if (version > 15) {
            throw new IOException("Unsupported OpusHead version: " + version);
        }

        if (channels != 1 && channels != 2) {
            throw new IOException("Only mono and stereo Opus streams are supported");
        }

        preSkipSamples = readUnsignedShortLE(packet);
        preSkipRemaining = preSkipSamples;

        int mappingFamily = packet[18] & 0xFF;

        if (mappingFamily != 0) {
            throw new IOException("Unsupported Opus channel mapping family: " + mappingFamily);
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
                byte[] pcm = readDecodedPage();

                if (pcm == null) {
                    break;
                }

                output.write(pcm, 0, pcm.length);
            }

        } catch (IOException | OpusException e) {
            endOfStream = true;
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
                byte[] pcm = readDecodedPage();

                if (pcm == null) {
                    break;
                }

                output.write(pcm, 0, pcm.length);
            }

        } catch (IOException | OpusException e) {
            endOfStream = true;
        }

        if (output.size() == 0) {
            return null;
        }

        return new SoundBuffer(output.toByteArray(), audioFormat);
    }

    private byte[] readDecodedPage() throws IOException, OpusException {
        while (!endOfStream) {
            OggPage page = oggReader.readPage();

            if (page == null) {
                endOfStream = true;
                return null;
            }

            ByteArrayOutputStream pagePcm = new ByteArrayOutputStream();
            boolean hasAudioPackets = false;

            for (byte[] packet : page.packets) {
                if (packet.length == 0) {
                    continue;
                }

                hasAudioPackets = true;

                int decodedSamples = decoder
                    .decode(packet, 0, packet.length, decodeBuffer, 0, MAX_PACKET_SAMPLES, false);

                if (decodedSamples < 0 || decodedSamples > MAX_PACKET_SAMPLES) {
                    throw new IOException("Concentus returned an invalid Opus frame size");
                }

                int samplesToSkip = Math.min(preSkipRemaining, decodedSamples);
                preSkipRemaining -= samplesToSkip;

                int outputSamples = decodedSamples - samplesToSkip;

                if (outputSamples == 0) {
                    continue;
                }

                int outputSampleCount = outputSamples * channels;
                int sourceIndex = samplesToSkip * channels;

                byte[] pcm = new byte[outputSampleCount * 2];

                for (int i = 0; i < outputSampleCount; i++) {
                    short sample = decodeBuffer[sourceIndex + i];

                    pcm[i * 2] = (byte) sample;
                    pcm[i * 2 + 1] = (byte) (sample >> 8);
                }

                pagePcm.write(pcm, 0, pcm.length);
            }

            if (hasAudioPackets && page.granulePosition >= 0L) {
                if (page.eos) {
                    trimFinalPage(pagePcm, page.granulePosition);
                }

                previousAudioGranulePosition = page.granulePosition;
                hasPreviousAudioGranule = true;
            }

            if (page.eos) {
                endOfStream = true;
            }

            if (pagePcm.size() > 0) {
                return pagePcm.toByteArray();
            }
        }

        return null;
    }

    private void trimFinalPage(ByteArrayOutputStream pagePcm, long granulePosition) {
        long firstGranule = hasPreviousAudioGranule ? previousAudioGranulePosition : preSkipSamples;

        long samplesToKeep = Math.max(0L, granulePosition - firstGranule);
        int frameSize = channels * 2;

        byte[] decoded = pagePcm.toByteArray();
        long availableSamples = decoded.length / frameSize;

        if (samplesToKeep >= availableSamples) {
            return;
        }

        int bytesToKeep = (int) (samplesToKeep * frameSize);

        pagePcm.reset();
        pagePcm.write(decoded, 0, bytesToKeep);
    }

    @Override
    public synchronized boolean endOfStream() {
        return endOfStream;
    }

    @Override
    public synchronized void cleanup() {
        initialized = false;
        endOfStream = false;

        decoder = null;
        decodeBuffer = null;
        audioFormat = null;

        channels = 0;
        preSkipSamples = 0;
        preSkipRemaining = 0;

        previousAudioGranulePosition = 0L;
        hasPreviousAudioGranule = false;

        if (oggReader != null) {
            oggReader.close();
            oggReader = null;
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

    private static boolean hasSignature(byte[] data, String signature) {
        if (data == null || data.length < signature.length()) {
            return false;
        }

        for (int i = 0; i < signature.length(); i++) {
            if (data[i] != (byte) signature.charAt(i)) {
                return false;
            }
        }

        return true;
    }

    private static int readUnsignedShortLE(byte[] data) {
        return (data[10] & 0xFF) | ((data[10 + 1] & 0xFF) << 8);
    }

    private static int readIntLE(byte[] data) {
        return (data[14] & 0xFF) | ((data[14 + 1] & 0xFF) << 8)
            | ((data[14 + 2] & 0xFF) << 16)
            | ((data[14 + 3] & 0xFF) << 24);
    }

    private static long readLongLE(byte[] data) {
        long value = 0L;

        for (int i = 0; i < 8; i++) {
            value |= (data[6 + i] & 0xFFL) << (i * 8);
        }

        return value;
    }

    private static final class OggPage {

        final List<byte[]> packets;
        final long granulePosition;
        final boolean eos;

        OggPage(List<byte[]> packets, long granulePosition, boolean eos) {
            this.packets = packets;
            this.granulePosition = granulePosition;
            this.eos = eos;
        }
    }

    private static final class OggPageReader implements Closeable {

        private final DataInputStream input;
        private final ByteArrayOutputStream packetBuffer = new ByteArrayOutputStream();

        private Integer streamSerial;
        private boolean discardContinuedPacket;

        private OggPage deferredPage;

        OggPageReader(URL url) throws IOException {
            input = new DataInputStream(new BufferedInputStream(url.openStream()));
        }

        void defer(OggPage page, int firstPacketIndex) {
            if (page == null || firstPacketIndex >= page.packets.size()) {
                return;
            }

            List<byte[]> remainingPackets = new ArrayList<>(
                page.packets.subList(firstPacketIndex, page.packets.size()));

            deferredPage = new OggPage(remainingPackets, page.granulePosition, page.eos);
        }

        OggPage readPage() throws IOException {
            if (deferredPage != null) {
                OggPage page = deferredPage;
                deferredPage = null;
                return page;
            }

            int firstByte = input.read();

            if (firstByte < 0) {
                return null;
            }

            byte[] header = new byte[27];
            header[0] = (byte) firstByte;
            input.readFully(header, 1, 26);

            if (header[0] != 'O' || header[1] != 'g' || header[2] != 'g' || header[3] != 'S') {
                throw new IOException("Invalid Ogg capture pattern");
            }

            if (header[4] != 0) {
                throw new IOException("Unsupported Ogg bitstream version");
            }

            int pageFlags = header[5] & 0xFF;
            long granulePosition = readLongLE(header);
            int serial = readIntLE(header);
            int segmentCount = header[26] & 0xFF;

            if (streamSerial == null) {
                streamSerial = serial;
            } else if (streamSerial != serial) {
                throw new IOException("Chained or multiplexed Ogg streams are not supported");
            }

            byte[] lacing = new byte[segmentCount];
            input.readFully(lacing);

            int bodyLength = 0;

            for (byte lace : lacing) {
                bodyLength += lace & 0xFF;
            }

            byte[] body = new byte[bodyLength];
            input.readFully(body);

            boolean continued = (pageFlags & 0x01) != 0;

            if (!continued) {
                packetBuffer.reset();
                discardContinuedPacket = false;
            } else if (packetBuffer.size() == 0) {
                discardContinuedPacket = true;
            }

            List<byte[]> packets = new ArrayList<>();
            int bodyOffset = 0;

            for (byte laceValue : lacing) {
                int segmentLength = laceValue & 0xFF;

                if (discardContinuedPacket) {
                    if (segmentLength < 255) {
                        discardContinuedPacket = false;
                    }

                } else {
                    if ((long) packetBuffer.size() + segmentLength > MAX_PACKET_SIZE) {
                        throw new IOException("Ogg packet exceeds the maximum supported size");
                    }

                    if (segmentLength > 0) {
                        packetBuffer.write(body, bodyOffset, segmentLength);
                    }

                    if (segmentLength < 255) {
                        packets.add(packetBuffer.toByteArray());
                        packetBuffer.reset();
                    }
                }

                bodyOffset += segmentLength;
            }

            boolean eos = (pageFlags & 0x04) != 0;

            return new OggPage(packets, granulePosition, eos);
        }

        @Override
        public void close() {
            try {
                input.close();
            } catch (IOException ignored) {}
        }
    }
}
