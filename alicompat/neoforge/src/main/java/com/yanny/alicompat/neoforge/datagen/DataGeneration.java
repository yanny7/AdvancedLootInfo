package com.yanny.alicompat.neoforge.datagen;

import net.neoforged.neoforge.data.event.GatherDataEvent;

public class DataGeneration {
    public static void generate(GatherDataEvent.Client event) {
        event.addProvider((output) -> new LanguageProvider(output, "en_us"));
    }
}
