package com.lstrings.gtmusic;

import java.io.File;

import net.minecraftforge.common.config.Configuration;

public class Config {

    public static float gain = 0.25F;

    public static void synchronizeConfiguration(File configFile) {
        Configuration configuration = new Configuration(configFile);

        gain = configuration
            .getFloat("gain", Configuration.CATEGORY_GENERAL, gain, 0.1F, 0.9F, "Minimum gain at max range");

        if (configuration.hasChanged()) {
            configuration.save();
        }
    }
}
