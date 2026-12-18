package com.lstrings.gtmusic.registries;

import static com.lstrings.gtmusic.GTMusicMod.GTMUSIC_LOG;
import static com.lstrings.gtmusic.api.enums.MetaTileEntityIDs.*;

import net.minecraft.init.Blocks;
import net.minecraft.item.ItemStack;

import com.lstrings.gtmusic.common.tileentities.machines.basic.MTEMusicPlayer;

import gregtech.api.enums.ItemList;
import gregtech.api.enums.Materials;
import gregtech.api.enums.OrePrefixes;
import gregtech.api.metatileentity.implementations.MTEBasicMachineWithRecipe;
import gregtech.api.util.GTModHandler;

public class MetaTileEntitiesRegistry implements Runnable {

    public static ItemStack musicPlayer_LV;
    public static ItemStack musicPlayer_MV;
    public static ItemStack musicPlayer_HV;
    public static ItemStack musicPlayer_EV;
    public static ItemStack musicPlayer_IV;

    private static void registerMusicPlayers() {
        musicPlayer_LV = new MTEMusicPlayer(
            MUSIC_PLAYER_LV.ID,
            "basicmachine.musicplayer.tier.01",
            "Basic Music Player",
            1).getStackForm(1L);

        musicPlayer_MV = new MTEMusicPlayer(
            MUSIC_PLAYER_MV.ID,
            "basicmachine.musicplayer.tier.02",
            "Advanced Music Player",
            2).getStackForm(1L);

        musicPlayer_HV = new MTEMusicPlayer(
            MUSIC_PLAYER_HV.ID,
            "basicmachine.musicplayer.tier.03",
            "Advanced Music Player II",
            3).getStackForm(1L);

        musicPlayer_EV = new MTEMusicPlayer(
            MUSIC_PLAYER_EV.ID,
            "basicmachine.musicplayer.tier.04",
            "Advanced Music Player III",
            4).getStackForm(1L);

        musicPlayer_IV = new MTEMusicPlayer(
            MUSIC_PLAYER_IV.ID,
            "basicmachine.musicplayer.tier.05",
            "Advanced Music Player IV",
            5).getStackForm(1L);

        GTModHandler.addMachineCraftingRecipe(
            musicPlayer_LV,
            new Object[] { "CMC", "JHJ", "CSC", 'H', MTEBasicMachineWithRecipe.X.HULL, 'C',
                MTEBasicMachineWithRecipe.X.CIRCUIT, 'S', MTEBasicMachineWithRecipe.X.SENSOR, 'M',
                OrePrefixes.plate.get(Materials.Glass), 'J', new ItemStack(Blocks.jukebox) },
            1);

        GTModHandler.addMachineCraftingRecipe(
            musicPlayer_MV,
            new Object[] { "CMC", "JHJ", "CSC", 'H', MTEBasicMachineWithRecipe.X.HULL, 'C',
                MTEBasicMachineWithRecipe.X.CIRCUIT, 'S', MTEBasicMachineWithRecipe.X.SENSOR, 'M',
                ItemList.Cover_Screen.get(1L), 'J', new ItemStack(Blocks.jukebox) },
            2);

        GTModHandler.addMachineCraftingRecipe(
            musicPlayer_HV,
            new Object[] { "CMC", "JHJ", "CSC", 'H', MTEBasicMachineWithRecipe.X.HULL, 'C',
                MTEBasicMachineWithRecipe.X.CIRCUIT, 'S', MTEBasicMachineWithRecipe.X.SENSOR, 'M',
                ItemList.Cover_Screen.get(1L), 'J', new ItemStack(Blocks.jukebox) },
            3);

        GTModHandler.addMachineCraftingRecipe(
            musicPlayer_EV,
            new Object[] { "CMC", "JHJ", "CSC", 'H', MTEBasicMachineWithRecipe.X.HULL, 'C',
                MTEBasicMachineWithRecipe.X.CIRCUIT, 'S', MTEBasicMachineWithRecipe.X.SENSOR, 'M',
                ItemList.Cover_Screen.get(1L), 'J', new ItemStack(Blocks.jukebox) },
            4);

        GTModHandler.addMachineCraftingRecipe(
            musicPlayer_IV,
            new Object[] { "CMC", "JHJ", "CSC", 'H', MTEBasicMachineWithRecipe.X.HULL, 'C',
                MTEBasicMachineWithRecipe.X.CIRCUIT, 'S', MTEBasicMachineWithRecipe.X.SENSOR, 'M',
                ItemList.Cover_Screen.get(1L), 'J', new ItemStack(Blocks.jukebox) },
            5);

    }

    @Override
    public void run() {
        GTMUSIC_LOG.info("Registering meta tile entities.");
        registerMusicPlayers();

    }

}
