package com.lstrings.gtmusic;

import com.gtnewhorizon.gtnhlib.config.Config;

@Config(modid = GTMusicMod.MODID)
public class GTMusicConfig {

    @Config.LangKey("gtmusic.config.gain")
    @Config.Comment("Controls how much the volume decreases as the player moves farther away.\nThis value defines the volume multiplier at the maximum audible distance.\nA value of 1.0 means no volume reduction.")
    @Config.RangeFloat(min = 0.01F, max = 0.99F)
    public static float gain = 0.25F;

    @Config.LangKey("gtmusic.config.fade_duration_ms")
    @Config.Comment("Controls the fade in and out duration, in milliseconds, of the transition between audio tracks.")
    @Config.RangeInt(min = 0, max = 10000)
    public static int fade_duration_ms = 3000;

    @Config.LangKey("gtmusic.config.fast_fade_duration_ms")
    @Config.Comment("Controls the fast fade-out duration, in milliseconds, of the transition between audio tracks.\nThis is used when player teleports/moves far away from the source.")
    @Config.RangeInt(min = 0, max = 10000)
    public static int fast_fade_duration_ms = 300;

    @Config.LangKey("gtmusic.config.fast_fade_range")
    @Config.Comment("The fade-out duration decreases to the fast fade-out duration linearly within the range.\nSet to 0 to use the fast fade-out duration immediately outside the playback range.")
    @Config.RangeInt(min = 0, max = 256)
    public static int fast_fade_range = 16;

}
