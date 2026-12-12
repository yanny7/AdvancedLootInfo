package com.yanny.ali.neoforge.datagen;

import com.yanny.ali.datagen.FakeLootProvider;
import net.neoforged.neoforge.data.event.GatherDataEvent;

public class DataGeneration {
    public static void generate(GatherDataEvent.Client event) {
        event.addProvider((output) -> new LanguageProvider(output, "en_us"));
        event.addProvider(FakeLootProvider::new);
    }
}
