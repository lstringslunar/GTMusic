package com.lstrings.gtmusic.api.audio;

import java.io.File;
import java.io.IOException;

import javax.sound.sampled.AudioFormat;

import net.minecraft.client.Minecraft;

import com.lstrings.gtmusic.api.audio.codec.UniversalCodec;

import paulscode.sound.SoundBuffer;
import paulscode.sound.SoundSystem;

public class Utils {

    private Utils() {}

    public static SoundSystem getSoundSystem() {
        return Minecraft.getMinecraft()
            .getSoundHandler().sndManager.sndSystem;
    }

    /**
     * Calculates the duration of an audio file by counting decoded PCM frames.
     * 
     * @return duration in milliseconds
     */
    public static long getDurationMillis(File file) throws IOException {
        if (file == null || !file.isFile()) {
            throw new IOException("Audio file does not exist: " + file);
        }

        UniversalCodec codec = new UniversalCodec();

        try {
            if (!codec.initialize(
                file.toURI()
                    .toURL())) {
                throw new IOException("Could not initialize audio decoder: " + file);
            }

            long totalFrames = 0;
            AudioFormat format = null;

            while (!codec.endOfStream()) {
                SoundBuffer buffer = codec.read();

                if (buffer == null || buffer.audioData == null) {
                    if (codec.endOfStream()) {
                        break;
                    }

                    throw new IOException("Audio decoder stopped before reaching EOF: " + file);
                }

                format = codec.getAudioFormat();

                if (format == null) {
                    throw new IOException("Audio decoder did not provide an audio format: " + file);
                }

                int frameSize = format.getFrameSize();
                float frameRate = format.getFrameRate();

                if (frameSize <= 0 || frameRate <= 0 || Float.isNaN(frameRate)) {
                    throw new IOException("Invalid decoded audio format: " + file);
                }

                int length = buffer.audioData.length;

                if (length % frameSize != 0) {
                    throw new IOException("Decoded PCM data is not frame-aligned: " + file);
                }

                totalFrames += length / frameSize;
            }

            if (format == null) {
                throw new IOException("Audio file contains no decoded audio: " + file);
            }

            return Math.round(totalFrames * 1000.0 / format.getFrameRate());

        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Failed to calculate audio duration: " + file, e);
        } finally {
            codec.cleanup();
        }
    }

}
