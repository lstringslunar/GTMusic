package com.lstrings.gtmusic.api.audio.codec;

import paulscode.sound.ICodec;
import paulscode.sound.codecs.CodecWav;

/**
 * Wav (Waveform Audio File Format) implementation for GTMusic.
 */
public final class WavCodec extends CodecWav implements ICodec {

    public WavCodec() {
        super();
    }
}
