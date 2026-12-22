package com.lstrings.gtmusic.api.enums;

import static com.cleanroommc.modularui.drawable.UITexture.fullImage;

import org.jetbrains.annotations.NotNull;

import com.cleanroommc.modularui.drawable.ColorType;
import com.cleanroommc.modularui.drawable.UITexture;

import gregtech.api.interfaces.IIconContainer;
import gregtech.client.iconContainers.blocks.GTCustomOptionalBlockIconContainer;

public class Textures {

    public static final IIconContainer OVERLAY_TOP_MUSICPLAYER = createCustomOptional("OVERLAY_TOP_MUSICPLAYER"),
        OVERLAY_FRONT_MUSICPLAYER = createCustomOptional("OVERLAY_FRONT_MUSICPLAYER"),
        OVERLAY_FRONT_MUSICPLAYER_ACTIVE = createCustomOptional("OVERLAY_FRONT_MUSICPLAYER_ACTIVE"),
        OVERLAY_SIDE_MUSICPLAYER = createCustomOptional("OVERLAY_SIDE_MUSICPLAYER");

    private static @NotNull IIconContainer createCustomOptional(@NotNull String name) {
        return GTCustomOptionalBlockIconContainer.create("gtmusic", name);
    }

    public static final UITexture BUTTON_PLAY = createFullImage("BUTTON_PLAY");
    public static final UITexture BUTTON_PAUSE = createFullImage("BUTTON_PAUSE");
    public static final UITexture BUTTON_PREVIOUS = createFullImage("BUTTON_PREVIOUS");
    public static final UITexture BUTTON_NEXT = createFullImage("BUTTON_NEXT");
    public static final UITexture BUTTON_LOOP = createFullImage("BUTTON_LOOP");
    public static final UITexture BUTTON_LOOP_DISABLED = createFullImage("BUTTON_LOOP_DISABLED");
    public static final UITexture BUTTON_SHUFFLE = createFullImage("BUTTON_SHUFFLE");
    public static final UITexture BUTTON_SHUFFLE_DISABLED = createFullImage("BUTTON_SHUFFLE_DISABLED");
    public static final UITexture BUTTON_VOLUME = createFullImage("BUTTON_VOLUME");
    public static final UITexture BUTTON_VOLUME_DISABLED = createFullImage("BUTTON_VOLUME_DISABLED");
    public static final UITexture BUTTON_PLAYLIST = createFullImage("BUTTON_PLAYLIST");
    public static final UITexture BUTTON_SETTINGS = createFullImage("BUTTON_SETTINGS");
    public static final UITexture BUTTON_3D = createFullImage("BUTTON_3D");
    public static final UITexture BUTTON_MUSICFOLDER = createFullImage("BUTTON_MUSICFOLDER");

    public static final UITexture PROGRESSBAR = createFullImage("PROGRESSBAR");
    public static final UITexture COVER_EMPTY = createFullImage("COVER_EMPTY");

    public static final UITexture BACKGROUND_TRACK0 = createFullImage("BACKGROUND_TRACK0");
    public static final UITexture BACKGROUND_TRACK1 = createFullImage("BACKGROUND_TRACK1");
    public static final UITexture BACKGROUND_TRACK2 = createFullImage("BACKGROUND_TRACK2");

    private static UITexture createFullImage(String path) {
        return fullImage("gtmusic", "gui/" + path, ColorType.DEFAULT);
    }

    public static void init() {}
}
