package com.lstrings.gtmusic.common.gui;

import static com.lstrings.gtmusic.GTMusicMod.GTMUSIC_LOG;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

import com.cleanroommc.modularui.api.IPanelHandler;
import com.cleanroommc.modularui.api.drawable.IKey;
import com.cleanroommc.modularui.api.widget.IWidget;
import com.cleanroommc.modularui.drawable.DynamicDrawable;
import com.cleanroommc.modularui.drawable.Stencil;
import com.cleanroommc.modularui.screen.ModularPanel;
import com.cleanroommc.modularui.screen.viewport.ModularGuiContext;
import com.cleanroommc.modularui.utils.Alignment;
import com.cleanroommc.modularui.utils.Color;
import com.cleanroommc.modularui.value.BoolValue;
import com.cleanroommc.modularui.value.StringValue;
import com.cleanroommc.modularui.value.sync.BooleanSyncValue;
import com.cleanroommc.modularui.value.sync.DoubleSyncValue;
import com.cleanroommc.modularui.value.sync.GenericListSyncHandler;
import com.cleanroommc.modularui.value.sync.PanelSyncManager;
import com.cleanroommc.modularui.widget.ParentWidget;
import com.cleanroommc.modularui.widget.Widget;
import com.cleanroommc.modularui.widget.scroll.VerticalScrollData;
import com.cleanroommc.modularui.widgets.ButtonWidget;
import com.cleanroommc.modularui.widgets.ListWidget;
import com.cleanroommc.modularui.widgets.ProgressWidget;
import com.cleanroommc.modularui.widgets.ScrollingTextWidget;
import com.cleanroommc.modularui.widgets.SliderWidget;
import com.cleanroommc.modularui.widgets.TextWidget;
import com.cleanroommc.modularui.widgets.ToggleButton;
import com.cleanroommc.modularui.widgets.layout.Flow;
import com.cleanroommc.modularui.widgets.textfield.TextFieldWidget;
import com.lstrings.gtmusic.api.enums.Textures;
import com.lstrings.gtmusic.client.audio.CoverTextures;
import com.lstrings.gtmusic.client.audio.MusicLibrary;
import com.lstrings.gtmusic.client.audio.MusicLibrary.MusicMetadata;
import com.lstrings.gtmusic.common.tileentities.machines.basic.MTEMusicPlayer;
import com.lstrings.gtmusic.common.tileentities.machines.basic.MTEMusicPlayer.PlaylistTrack;

import gregtech.api.modularui2.GTGuiTextures;
import gregtech.api.recipe.BasicUIProperties;
import gregtech.common.gui.modularui.singleblock.base.MTEBasicMachineBaseGui;

public class MTEMusicPlayerGui extends MTEBasicMachineBaseGui<MTEMusicPlayer> {

    private IPanelHandler playlistPanel;
    private PanelSyncManager playlistSyncManager;

    private ListWidget<IWidget, ?> selectedTrackList;
    private ListWidget<IWidget, ?> availableTrackList;

    private String search = "";

    private static final float TEXT_SCALE_SMALL = 0.5F;
    private static final float TEXT_SCALE_MEDIUM = 0.75F;

    public MTEMusicPlayerGui(MTEMusicPlayer machine, BasicUIProperties properties) {
        super(machine, properties);
        useGregTechLogo(true);
    }

    // -------------------------------------------------------- Overrides

    @Override
    protected boolean supportsTopRightCornerFlow() {
        return false;
    }

    @Override
    protected boolean supportsBottomLeftCornerFlow() {
        return false;
    }

    @Override
    protected boolean supportsBottomRightCornerFlow() {
        return false;
    }

    @Override
    protected boolean supportsMuffler() {
        return false;
    }

    @Override
    protected boolean supportsPowerSwitch() {
        return false;
    }

    @Override
    protected boolean supportsChargerSlot() {
        return false;
    }

    @Override
    protected boolean doesAddSpecialSlot() {
        return false;
    }

    // -------------------------------------------------------- Main Panel / Top Section

    @Override
    protected Flow createItemRecipeArea(ModularPanel panel, PanelSyncManager syncManager) {
        return Flow.col()
            .fullWidth()
            .height(54)
            .padding(0)
            .childPadding(2)
            .child(
                Flow.col()
                    .fullWidth()
                    .height(48)
                    .child(createAlbumCover())
                    .child(
                        makeLogoWidget().rightRel(0F)
                            .bottomRel(0F)))
            .child(createProgressBar(panel, syncManager));
    }

    private Flow createAlbumCover() {
        return Flow.row()
            .size(48)
            .center()
            .background(GTGuiTextures.SLOT_ITEM_STANDARD)
            .child(
                new DynamicDrawable(() -> CoverTextures.get(machine.getCurrentTrackHash(), Textures.COVER_EMPTY))
                    .asWidget()
                    .size(46)
                    .center());

    }

    @Override
    protected ProgressWidget createProgressBar(ModularPanel panel, PanelSyncManager syncManager) {

        DoubleSyncValue progressSyncer = new DoubleSyncValue(() -> {

            long duration = machine.getCurrentTrackDurationMillis();

            if (duration <= 0L) {
                return 0.0D;
            }

            long position = machine.getPlaybackPositionMillis();

            return Math.max(0.0D, Math.min(1.0D, (double) position / duration));
        });

        syncManager.syncValue("playbackProgress", 0, progressSyncer);

        return new ProgressWidget().size(162, 4)
            .horizontalCenter()
            .texture(Textures.PROGRESSBAR, 162)
            .value(progressSyncer)
            .tooltipAutoUpdate(true);
    }

    // -------------------------------------------------------- Main Panel / Bottom Section

    @Override
    protected ParentWidget<?> createBottomSection(ModularPanel panel, PanelSyncManager syncManager) {
        BooleanSyncValue playValue = new BooleanSyncValue(machine::isPlayRequested, machine::setPlayRequested)
            .allowC2S();

        BooleanSyncValue loopValue = new BooleanSyncValue(machine::isLoop, machine::setLoop).allowC2S();

        BooleanSyncValue shuffleValue = new BooleanSyncValue(machine::isShuffle, machine::setShuffle).allowC2S();

        syncManager.registerSyncedAction("previousTrack", false, true, buffer -> machine.previousTrack());
        syncManager.registerSyncedAction("nextTrack", false, true, buffer -> machine.nextTrack());

        return new ParentWidget<>().fullWidth()
            .height(SLOT_SIZE)
            .horizontalCenter()
            .bottomRel(0F)
            .child(createPlaylistButton(panel, syncManager).leftRel(0F))
            .child(
                Flow.row()
                    .coverChildren()
                    .center()
                    .childPadding(0)
                    .child(createShuffleButton(shuffleValue))
                    .child(createPreviousButton(syncManager))
                    .child(createPlayButton(playValue))
                    .child(createNextButton(syncManager))
                    .child(createLoopButton(loopValue)))
            .child(createSettingsButton(panel, syncManager).rightRel(0F));
    }

    private ToggleButton createPlayButton(BooleanSyncValue value) {
        return new ToggleButton().padding(1)
            .disableThemeBackground(true)
            .disableHoverThemeBackground(true)
            .overlay(false, Textures.BUTTON_PLAY)
            .overlay(true, Textures.BUTTON_PAUSE)
            .value(value);
    }

    private ToggleButton createLoopButton(BooleanSyncValue value) {
        return new ToggleButton().padding(1)
            .disableThemeBackground(true)
            .disableHoverThemeBackground(true)
            .overlay(false, Textures.BUTTON_LOOP_DISABLED)
            .overlay(true, Textures.BUTTON_LOOP)
            .value(value);
    }

    private ToggleButton createShuffleButton(BooleanSyncValue value) {
        return new ToggleButton().padding(1)
            .disableThemeBackground(true)
            .disableHoverThemeBackground(true)
            .overlay(false, Textures.BUTTON_SHUFFLE_DISABLED)
            .overlay(true, Textures.BUTTON_SHUFFLE)
            .value(value);
    }

    private ButtonWidget<?> createPreviousButton(PanelSyncManager syncManager) {
        return new ButtonWidget<>().padding(1)
            .disableThemeBackground(true)
            .disableHoverThemeBackground(true)
            .overlay(Textures.BUTTON_PREVIOUS)
            .onMousePressed(mouseButton -> {
                if (syncManager.isClient()) {
                    syncManager.callSyncedAction("previousTrack", buffer -> {});
                }
                return true;
            });
    }

    private ButtonWidget<?> createNextButton(PanelSyncManager syncManager) {
        return new ButtonWidget<>().padding(1)
            .disableThemeBackground(true)
            .disableHoverThemeBackground(true)
            .overlay(Textures.BUTTON_NEXT)
            .onMousePressed(mouseButton -> {
                if (syncManager.isClient()) {
                    syncManager.callSyncedAction("nextTrack", buffer -> {});
                }
                return true;
            });
    }

    private ToggleButton createPlaylistButton(ModularPanel panel, PanelSyncManager syncManager) {
        playlistPanel = syncManager.syncedPanel(
            "playlistPanel",
            true,
            (panelSyncManager, iPanelHandler) -> createPlaylistPanel(panel, panelSyncManager));

        return new ToggleButton().padding(1)
            .overlay(Textures.BUTTON_PLAYLIST)
            .value(new BoolValue.Dynamic(playlistPanel::isPanelOpen, open -> {
                if (open) {
                    playlistPanel.openPanel();
                } else {
                    playlistPanel.closePanel();
                }
            }));
    }

    private ToggleButton createSettingsButton(ModularPanel panel, PanelSyncManager syncManager) {
        IPanelHandler settingsPanel = syncManager.syncedPanel(
            "settingsPanel",
            true,
            (panelSyncManager, iPanelHandler) -> createSettingsPanel(panel, syncManager));

        return new ToggleButton().padding(1)
            .overlay(Textures.BUTTON_SETTINGS)
            .value(new BoolValue.Dynamic(settingsPanel::isPanelOpen, open -> {
                if (open) {
                    settingsPanel.openPanel();
                } else {
                    settingsPanel.closePanel();
                }
            }));
    }

    // -------------------------------------------------------- Playlist Panel

    private ModularPanel createPlaylistPanel(ModularPanel panel, PanelSyncManager syncManager) {

        registerPlaylistSync(syncManager);

        // Initialize the local library before resolving selected tracks.
        Widget<?> availableList = createAvailableTrackList(syncManager);
        Widget<?> selectedList = createSelectedTrackList();

        populateSelectedTrackList();

        return new ModularPanel("playlistPanel") {

            @Override
            public boolean isDraggable() {
                return false;
            }
        }.relative(panel)
            .width(176)
            .coverChildrenHeight()
            .rightRel(1F)
            .top(-15)
            .padding(7)
            .child(
                Flow.col()
                    .fullWidth()
                    .coverChildrenHeight()
                    .childPadding(2)
                    .child(
                        new ParentWidget<>().fullWidth()
                            .height(8)
                            .child(
                                new TextWidget<>(
                                    IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.selected_tracks"))
                                        .fullHeight()
                                        .left(3)
                                        .bottom(1)
                                        .scale(TEXT_SCALE_MEDIUM)
                                        .textAlign(Alignment.BottomLeft)))
                    .child(
                        new ParentWidget<>().fullWidth()
                            .height(77)
                            .padding(1)
                            .background(GTGuiTextures.SLOT_ITEM_STANDARD)
                            .child(selectedList))
                    .child(
                        new ParentWidget<>().fullWidth()
                            .height(10)
                            .child(
                                new TextWidget<>(
                                    IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.available_tracks"))
                                        .fullHeight()
                                        .left(3)
                                        .bottom(1)
                                        .scale(TEXT_SCALE_MEDIUM)
                                        .textAlign(Alignment.BottomLeft))
                            .child(createSearchTextField()))
                    .child(
                        new ParentWidget<>().fullWidth()
                            .height(77)
                            .padding(1)
                            .background(GTGuiTextures.SLOT_ITEM_STANDARD)
                            .child(availableList)));
    }

    private void registerPlaylistSync(PanelSyncManager syncManager) {
        playlistSyncManager = syncManager;

        GenericListSyncHandler<PlaylistTrack> playlistSyncer = new GenericListSyncHandler<>(
            machine::getPlaylist,
            tracks -> {
                machine.setPlaylist(tracks);
                refreshSelectedTrackList();
            },
            buffer -> {
                try {
                    String hash = buffer.readStringFromBuffer(64);
                    long durationMillis = buffer.readLong();
                    return new PlaylistTrack(hash, durationMillis);
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            },
            (buffer, track) -> {
                try {
                    buffer.writeStringToBuffer(track.getHash());
                    buffer.writeLong(track.getDurationMillis());
                } catch (IOException e) {
                    throw new UncheckedIOException(e);
                }
            },
            (a, b) -> a.getHash()
                .equals(b.getHash()) && a.getDurationMillis() == b.getDurationMillis(),
            null);

        syncManager.syncValue("playlist", 0, playlistSyncer);

        syncManager.registerSyncedAction("addTrack", false, true, buffer -> {
            try {
                String hash = buffer.readStringFromBuffer(64);
                long durationMillis = buffer.readLong();
                machine.addTrack(hash, durationMillis);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });

        syncManager.registerSyncedAction("removeTrack", false, true, buffer -> {
            try {
                String hash = buffer.readStringFromBuffer(64);
                machine.removeTrack(hash);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        });
    }

    private TextFieldWidget createSearchTextField() {
        return new TextFieldWidget() {

            // These overrides disable scroll bar.
            @Override
            public void beforeResize(boolean onOpen) {
                super.beforeResize(onOpen);

                // Revert applyAdditionalOffset()
                getScrollArea().getScrollPadding()
                    .scrollPaddingAll(0);
            }

            @Override
            public void postDraw(ModularGuiContext context, boolean transformed) {
                if (!transformed) {
                    Stencil.remove();

                    // Skip drawScrollbar() and drawScrollShadow()
                }
            }
        }.size(64, 10)
            .rightRel(0F)
            .bottomRel(0F)
            .setScale(TEXT_SCALE_MEDIUM)
            .paddingBottom(1)
            .setTextAlignment(Alignment.BottomLeft)
            .hintText("Search track")
            .value(new StringValue.Dynamic(() -> search, value -> {
                search = value;
                refreshAvailableTrackList();
            }))
            .autoUpdateOnChange(true)
            .setMaxLength(64);
    }

    private ButtonWidget<?> createTrackButton(int index, String title, String artist, long durationMillis,
        Runnable onClick) {

        String trackName = title + " - " + artist;

        return new ButtonWidget<>().fullWidth()
            .height(15)
            .leftRel(0F)
            .disableThemeBackground(true)
            .disableHoverThemeBackground(true)
            .background(Textures.BACKGROUND_TRACK0)
            .hoverBackground(Textures.BACKGROUND_TRACK1)
            .child(
                Flow.row()
                    .full()
                    .childPadding(3)
                    .child(
                        new TextWidget<>(Integer.toString(index)).size(17)
                            .scale(TEXT_SCALE_MEDIUM)
                            .textAlign(Alignment.Center)
                            .color(Color.WHITE.main))
                    .child(
                        new ScrollingTextWidget(IKey.str(trackName)).width(100)
                            .fullHeight()
                            .scale(TEXT_SCALE_MEDIUM)
                            .textAlign(Alignment.CenterLeft)
                            .color(Color.WHITE.main))
                    .child(
                        new TextWidget<>(formatTrackDuration(durationMillis)).width(30)
                            .fullHeight()
                            .scale(TEXT_SCALE_MEDIUM)
                            .textAlign(Alignment.CenterRight)
                            .color(Color.WHITE.main)))
            .onMousePressed(mouseButton -> {
                onClick.run();
                return true;
            });
    }

    private Widget<?> createSelectedTrackList() {
        ListWidget<IWidget, ?> list = new ListWidget<>().full()
            .padding(0)
            .background(Textures.BACKGROUND_TRACK0)
            .scrollDirection(new VerticalScrollData().texture(Textures.BACKGROUND_TRACK2));

        selectedTrackList = list;

        return list;
    }

    private void refreshSelectedTrackList() {
        if (selectedTrackList == null) {
            return;
        }

        selectedTrackList.removeAll();

        populateSelectedTrackList();
    }

    private void populateSelectedTrackList() {
        if (selectedTrackList == null) {
            return;
        }

        List<PlaylistTrack> tracks = machine.getPlaylist();

        int displayIndex = 0;

        for (PlaylistTrack track : tracks) {
            String hash = track.getHash();
            long durationMillis = track.getDurationMillis();

            MusicMetadata metadata = MusicLibrary.getInstance()
                .getTrackByHash(hash);

            String title = metadata != null && hasText(metadata.title) ? metadata.title : "Unknown Track";
            String artist = metadata != null && hasText(metadata.artist) ? metadata.artist : "Unknown Artist";

            displayIndex++;

            selectedTrackList
                .child(createTrackButton(displayIndex, title, artist, durationMillis, () -> requestRemoveTrack(hash)));
        }

        if (displayIndex == 0) {
            selectedTrackList.child(
                new TextWidget<>(IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.no_selected_tracks"))
                    .height(15)
                    .scale(TEXT_SCALE_MEDIUM));
        }
    }

    private Widget<?> createAvailableTrackList(PanelSyncManager syncManager) {
        ListWidget<IWidget, ?> list = new ListWidget<>().full()
            .padding(0)
            .background(Textures.BACKGROUND_TRACK0)
            .scrollDirection(new VerticalScrollData().texture(Textures.BACKGROUND_TRACK2));

        availableTrackList = list;

        // The music library is client-local.
        if (!syncManager.isClient()) {
            return list;
        }

        try {
            MusicLibrary.getInstance()
                .initialize();
            populateAvailableTrackList();
        } catch (IOException e) {
            GTMUSIC_LOG.error("Failed to initialize local music library", e);
            list.child(new TextWidget<>("Failed to load music library").height(15));
        }

        return list;
    }

    private void refreshAvailableTrackList() {
        if (availableTrackList == null) {
            return;
        }

        // Fix MUI2 scroll value out of bounds after removing widgets
        availableTrackList.getScrollData()
            .scrollTo(availableTrackList.getScrollArea(), 0);

        availableTrackList.removeAll();
        populateAvailableTrackList();

        // refreshSelectedTrackList();
    }

    private void populateAvailableTrackList() {
        if (availableTrackList == null) {
            return;
        }

        List<MusicMetadata> tracks = MusicLibrary.getInstance()
            .getTracks();

        if (tracks.isEmpty()) {
            availableTrackList.child(
                new TextWidget<>(IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.no_available_tracks"))
                    .height(15)
                    .scale(TEXT_SCALE_MEDIUM));
            return;
        }

        String query = search.trim()
            .toLowerCase(Locale.ROOT);
        String[] searchTerms = query.isEmpty() ? new String[0] : query.split("\\s+");
        int displayIndex = 0;

        for (MusicMetadata metadata : tracks) {
            String title = hasText(metadata.title) ? metadata.title : "Unknown Title";
            String artist = hasText(metadata.artist) ? metadata.artist : "Unknown Artist";

            String normalizedTitle = title.toLowerCase(Locale.ROOT);
            String normalizedArtist = artist.toLowerCase(Locale.ROOT);

            boolean matches = true;

            for (String term : searchTerms) {
                if (!normalizedTitle.contains(term) && !normalizedArtist.contains(term)) {
                    matches = false;
                    break;
                }
            }

            if (!matches) {
                continue;
            }

            displayIndex++;

            availableTrackList.child(
                createTrackButton(
                    displayIndex,
                    title,
                    artist,
                    metadata.durationMillis,
                    () -> requestAddTrack(metadata.hash, metadata.durationMillis)));
        }
    }

    private void requestAddTrack(String hash, long durationMillis) {
        if (playlistSyncManager == null) {
            return;
        }

        playlistSyncManager.callSyncedAction("addTrack", buffer -> {
            try {
                buffer.writeStringToBuffer(hash);
                buffer.writeLong(durationMillis);
            } catch (IOException e) {
                throw new RuntimeException("Failed to serialize addTrack payload", e);
            }
        });
    }

    private void requestRemoveTrack(String hash) {
        if (playlistSyncManager == null) {
            return;
        }

        playlistSyncManager.callSyncedAction("removeTrack", buffer -> {
            try {
                buffer.writeStringToBuffer(hash);
            } catch (IOException e) {
                throw new RuntimeException("Failed to serialize removeTrack payload", e);
            }
        });
    }

    private String formatTrackDuration(long durationMillis) {
        if (durationMillis <= 0) {
            return "--:--";
        }

        long totalSeconds = durationMillis / 1000L;
        long hours = totalSeconds / 3600L;
        long minutes = (totalSeconds % 3600L) / 60L;
        long seconds = totalSeconds % 60L;

        if (hours > 0) {
            return String.format("%d:%02d:%02d", hours, minutes, seconds);
        }

        return String.format("%02d:%02d", minutes, seconds);
    }

    private boolean hasText(String value) {
        return value != null && !value.trim()
            .isEmpty();
    }

    private ToggleButton createRefreshLibraryButton(PanelSyncManager syncManager) {
        AtomicBoolean success = new AtomicBoolean(false);

        return new BusyToggleButton(syncManager::isClient, () -> {
            try {
                MusicLibrary.getInstance()
                    .rescan();
                success.set(true);
            } catch (IOException e) {
                success.set(false);
                GTMUSIC_LOG.error("Failed to refresh local music library", e);
            }
        }, () -> {
            if (!success.get()) return;
            CoverTextures.clear();
            refreshAvailableTrackList();
            refreshSelectedTrackList();
        }).padding(1)
            .overlay(Textures.BUTTON_MUSICFOLDER)
            .addTooltip(false, IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.refresh"))
            .addTooltip(true, IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.refreshing"));
    }

    // -------------------------------------------------------- Settings Panel

    private ModularPanel createSettingsPanel(ModularPanel panel, PanelSyncManager syncManager) {
        return new ModularPanel("settingsPanel") {

            @Override
            public boolean isDraggable() {
                return false;
            }
        }.relative(panel)
            .coverChildren()
            .leftRel(1F)
            .topRel(0F)
            .padding(7)
            .child(
                Flow.col()
                    .coverChildren()
                    .childPadding(2)
                    .child(
                        new TextWidget<>(IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.volume"))
                            .leftRel(0F)
                            .scale(TEXT_SCALE_MEDIUM))
                    .child(createVolumeSettings())
                    .child(
                        new TextWidget<>(IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.range"))
                            .leftRel(0F)
                            .scale(TEXT_SCALE_MEDIUM))
                    .child(createRangeSettings())
                    .child(
                        new TextWidget<>(IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.misc"))
                            .leftRel(0F)
                            .scale(TEXT_SCALE_MEDIUM))
                    .child(createMiscellaneousSettings(syncManager)));
    }

    private Flow createVolumeSettings() {
        DoubleSyncValue volumeValue = new DoubleSyncValue(
            () -> machine.getVolume() * 100.0D,
            value -> machine.setVolume(value / 100.0D)).allowC2S();

        return Flow.row()
            .coverChildrenWidth()
            .height(15)
            .childPadding(3)
            .child(
                new Widget<>().size(16)
                    .verticalCenter()
                    .overlay(Textures.BUTTON_VOLUME))
            .child(
                new ParentWidget<>().size(54, 3)
                    .verticalCenter()
                    .background(GTGuiTextures.SLOT_ITEM_STANDARD)
                    .child(
                        new SliderWidget().fullWidth()
                            .height(10)
                            .verticalCenter()
                            .sliderSize(4, 10)
                            .bounds(0, 100)
                            .stopper(1)
                            .stopperTexture(null)
                            .scrollValues(1, 10, 100, 1000)
                            .value(volumeValue)))
            .child(
                new TextWidget<>(IKey.dynamic(() -> Integer.toString((int) Math.round(volumeValue.getDoubleValue()))))
                    .width(20)
                    .verticalCenter()
                    .textAlign(Alignment.Center));
    }

    private Flow createMiscellaneousSettings(PanelSyncManager syncManager) {
        BooleanSyncValue spatialValue = new BooleanSyncValue(machine::isSpatial, machine::setSpatial).allowC2S();

        return Flow.row()
            .fullWidth()
            .height(SLOT_SIZE)
            .childPadding(2)
            .child(
                new ToggleButton().padding(1)
                    .overlay(Textures.BUTTON_3D)
                    .value(spatialValue)
                    .addTooltip(false, IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.enable_spatial"))
                    .addTooltip(true, IKey.lang("gtmusic.blockmachines.basicmachine.musicplayer.gui.disable_spatial")))
            .child(createRefreshLibraryButton(syncManager));
    }

    private Flow createRangeSettings() {
        int maxRange = machine.getMaxRangeOffset();

        return Flow.col()
            .coverChildren()
            .child(createRangeRow("X-", machine::getRangeXNegative, machine::setRangeXNegative, maxRange))
            .child(createRangeRow("X+", machine::getRangeXPositive, machine::setRangeXPositive, maxRange))
            .child(createRangeRow("Y-", machine::getRangeYNegative, machine::setRangeYNegative, maxRange))
            .child(createRangeRow("Y+", machine::getRangeYPositive, machine::setRangeYPositive, maxRange))
            .child(createRangeRow("Z-", machine::getRangeZNegative, machine::setRangeZNegative, maxRange))
            .child(createRangeRow("Z+", machine::getRangeZPositive, machine::setRangeZPositive, maxRange));
    }

    private Flow createRangeRow(String label, IntSupplier getter, IntConsumer setter, int maxRange) {
        DoubleSyncValue rangeValue = new DoubleSyncValue(
            getter::getAsInt,
            value -> setter.accept((int) Math.round(value))).allowC2S();

        return Flow.row()
            .coverChildrenWidth()
            .height(15)
            .childPadding(3)
            .child(
                new TextWidget<>(label).width(16)
                    .verticalCenter()
                    .textAlign(Alignment.Center))
            .child(
                new ParentWidget<>().size(54, 3)
                    .verticalCenter()
                    .background(GTGuiTextures.SLOT_ITEM_STANDARD)
                    .child(
                        new SliderWidget().fullWidth()
                            .height(10)
                            .verticalCenter()
                            .sliderSize(4, 10)
                            .sliderTexture(GTGuiTextures.BUTTON_STANDARD)
                            .bounds(0, maxRange)
                            .stopper(1)
                            .stopperTexture(null)
                            .scrollValues(1, 10, 100, 1000)
                            .value(rangeValue)))
            .child(
                new TextWidget<>(IKey.dynamic(() -> Integer.toString((int) Math.round(rangeValue.getDoubleValue()))))
                    .width(20)
                    .verticalCenter()
                    .textAlign(Alignment.Center));
    }

}
