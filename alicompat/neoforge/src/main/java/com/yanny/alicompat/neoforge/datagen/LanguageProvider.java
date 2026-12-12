package com.yanny.alicompat.neoforge.datagen;

import com.yanny.alicompat.ModCompatManager;
import net.minecraft.data.PackOutput;

class LanguageProvider extends net.neoforged.neoforge.common.data.LanguageProvider {
    public LanguageProvider(PackOutput output, String locale) {
        super(output, locale);
    }

    @Override
    protected void addTranslations() {
        ModCompatManager.collectTranslations(false).forEach(this::add);
    }
}
