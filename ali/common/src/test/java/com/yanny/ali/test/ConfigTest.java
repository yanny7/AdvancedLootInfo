package com.yanny.ali.test;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.yanny.aci.test.utils.TestUtils;
import com.yanny.ali.Utils;
import com.yanny.ali.configuration.AliConfig;
import com.yanny.ali.configuration.BlockLootCategory;
import com.yanny.ali.configuration.ConfigUtils;
import com.yanny.ali.platform.TestPlatformHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ConfigTest {
    @TempDir
    Path configDir;

    @BeforeEach
    public void setUp() {
        TestPlatformHelper.CONFIG_DIR = configDir;
    }

    @AfterEach
    public void tearDown() {
        TestPlatformHelper.CONFIG_DIR = null;
    }

    @Test
    public void testCreatedConfigFile() throws IOException {
        AliConfig config = ConfigUtils.readConfiguration();

        assertTrue(Files.exists(configFile()));
        assertEquals(expectedConfig(), writtenConfig());
        assertEquals(AliConfig.CURRENT_VERSION, config.configVersion);
    }

    @Test
    public void testMissingKeysUseDefaultValues() throws IOException {
        writeConfig("{\"configVersion\": " + AliConfig.CURRENT_VERSION + "}");

        AliConfig config = ConfigUtils.readConfiguration();
        AliConfig defaults = new AliConfig();

        assertTrue(backups().isEmpty());
        assertTrue(config.hideDefaultBlockLoot);
        assertTrue(config.showInGameNames);
        assertFalse(config.logMoreStatistics);
        assertEquals(defaults.blockCategories, config.blockCategories);
        assertEquals(defaults.entityCategories, config.entityCategories);
        assertEquals(defaults.gameplayCategories, config.gameplayCategories);
        assertEquals(defaults.tradeCategories, config.tradeCategories);
        assertEquals(defaults.disabledEntities, config.disabledEntities);
        assertEquals(defaults.defaultBlockLootConditions, config.defaultBlockLootConditions);
        assertEquals(defaults.defaultBlockLootFunctions, config.defaultBlockLootFunctions);
    }

    @Test
    public void testNullListsUseDefaultValues() {
        writeConfig("""
                {
                  "configVersion": %d,
                  "blockCategories": null,
                  "entityCategories": null,
                  "gameplayCategories": null,
                  "tradeCategories": null,
                  "disabledEntities": null,
                  "defaultBlockLootConditions": null,
                  "defaultBlockLootFunctions": null
                }
                """.formatted(AliConfig.CURRENT_VERSION));

        AliConfig config = ConfigUtils.readConfiguration();
        AliConfig defaults = new AliConfig();

        assertEquals(defaults.blockCategories, config.blockCategories);
        assertEquals(defaults.entityCategories, config.entityCategories);
        assertEquals(defaults.gameplayCategories, config.gameplayCategories);
        assertEquals(defaults.tradeCategories, config.tradeCategories);
        assertEquals(defaults.disabledEntities, config.disabledEntities);
        assertEquals(defaults.defaultBlockLootConditions, config.defaultBlockLootConditions);
        assertEquals(defaults.defaultBlockLootFunctions, config.defaultBlockLootFunctions);
    }

    @Test
    public void testCustomValuesAreLoaded() {
        writeConfig("""
                {
                  "configVersion": %d,
                  "hideDefaultBlockLoot": false,
                  "logMoreStatistics": true,
                  "disabledEntities": ["minecraft:sheep"],
                  "defaultBlockLootConditions": ["minecraft:survives_explosion", "minecraft:match_tool"],
                  "defaultBlockLootFunctions": []
                }
                """.formatted(AliConfig.CURRENT_VERSION));

        AliConfig config = ConfigUtils.readConfiguration();

        assertFalse(config.hideDefaultBlockLoot);
        assertTrue(config.logMoreStatistics);
        assertEquals(List.of(ResourceLocation.fromNamespaceAndPath("minecraft", "sheep")), config.disabledEntities);
        assertEquals(List.of(ResourceLocation.fromNamespaceAndPath("minecraft", "survives_explosion"), ResourceLocation.fromNamespaceAndPath("minecraft", "match_tool")),
                config.defaultBlockLootConditions);
        assertEquals(List.of(), config.defaultBlockLootFunctions);
    }

    @Test
    public void testOutdatedConfigIsRecreated() throws IOException {
        writeConfig("{\"configVersion\": 0, \"logMoreStatistics\": true}");

        AliConfig config = ConfigUtils.readConfiguration();

        assertEquals(List.of("{\"configVersion\": 0, \"logMoreStatistics\": true}"), backups());
        assertEquals(expectedConfig(), writtenConfig());
        assertEquals(AliConfig.CURRENT_VERSION, config.configVersion);
        assertFalse(config.logMoreStatistics);
    }

    @Test
    public void testCategoryListsMatchOnlyWhatTheyName() {
        BlockLootCategory typo = blockCategory("[\"mymod:ore\"]");
        BlockLootCategory unparseable = blockCategory("[\"Not An Id\"]");
        BlockLootCategory crops = blockCategory("[\"#minecraft:crops\", \"minecraft:stone\"]");
        BlockLootCategory all = blockCategory("[]");

        assertFalse(typo.validate(Blocks.STONE));
        assertFalse(unparseable.validate(Blocks.STONE));
        assertTrue(crops.validate(Blocks.STONE));
        assertTrue(crops.validate(Blocks.WHEAT));
        assertFalse(crops.validate(Blocks.DIRT));
        assertTrue(all.validate(Blocks.DIRT));
        assertEquals(JsonParser.parseString("[\"mymod:ore\"]"), toJson(typo).getAsJsonObject().get("blocks"));
    }

    @Test
    public void testCategoryResolvesIconAndCatalystsWhenUsed() {
        String json = "{\"key\": \"ali:test\", \"icon\": \"mymod:icon\", \"hide\": true, \"catalysts\": [{\"item\": \"mymod:tool\"}, {\"item\": \"minecraft:stone\"}], \"blocks\": []}";
        BlockLootCategory category = fromJson(json);

        assertEquals(1, category.getCatalysts().size());
        assertTrue(category.getCatalysts().get(0).test(Blocks.STONE.asItem().getDefaultInstance()));
        assertEquals(Items.AIR, category.getIcon());
        assertEquals(JsonParser.parseString(json), toJson(category));
    }

    private static BlockLootCategory blockCategory(String blocks) {
        return fromJson("{\"key\": \"ali:test\", \"icon\": \"minecraft:stone\", \"hide\": true, \"blocks\": " + blocks + "}");
    }

    private static BlockLootCategory fromJson(String json) {
        return BlockLootCategory.CODEC.codec().parse(ConfigUtils.ops(), JsonParser.parseString(json)).getOrThrow();
    }

    private static JsonElement toJson(BlockLootCategory category) {
        return BlockLootCategory.CODEC.codec().encodeStart(ConfigUtils.ops(), category).getOrThrow();
    }

    private Path configFile() {
        return configDir.resolve(Utils.MOD_ID).resolve(Utils.COMMON_CONFIG_NAME);
    }

    private List<String> backups() throws IOException {
        return TestUtils.readBackups(configDir.resolve(Utils.MOD_ID), Utils.COMMON_CONFIG_NAME);
    }

    private void writeConfig(String content) {
        try {
            Files.createDirectories(configFile().getParent());
            Files.writeString(configFile(), content);
        } catch (IOException e) {
            throw new AssertionError("Failed to prepare configuration file", e);
        }
    }

    private JsonElement writtenConfig() throws IOException {
        return JsonParser.parseString(Files.readString(configFile()));
    }

    private static JsonElement expectedConfig() throws IOException {
        try (InputStream stream = ConfigTest.class.getResourceAsStream("/config/" + Utils.COMMON_CONFIG_NAME)) {
            assertNotNull(stream, "Missing expected configuration file");
            return JsonParser.parseString(new String(stream.readAllBytes(), StandardCharsets.UTF_8));
        }
    }
}
