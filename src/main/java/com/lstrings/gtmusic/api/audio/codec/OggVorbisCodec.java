package com.lstrings.gtmusic.api.audio.codec;

import paulscode.sound.ICodec;
import paulscode.sound.codecs.CodecJOrbis;

/**
 * OGG Vorbis implementation for GTMusic.
 * <p>
 * Supports Vorbis-encoded OGG files. Other codecs contained in the
 * OGG container format are not supported.
 */
public final class OggVorbisCodec extends CodecJOrbis implements ICodec {

    public OggVorbisCodec() {
        super();
    }
}
