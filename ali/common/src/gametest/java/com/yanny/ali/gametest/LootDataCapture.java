package com.yanny.ali.gametest;

import com.yanny.aci.api.ICoreDataNode;
import com.yanny.aci.gametest.GoldenRenderer;
import com.yanny.aci.number.NumberFormatter;
import com.yanny.aci.tooltip.NumberOptions;
import com.yanny.ali.api.IClientUtils;
import com.yanny.ali.api.IDataNode;
import com.yanny.ali.api.IItemNode;
import com.yanny.ali.configuration.AliConfig;
import com.yanny.ali.manager.PluginManager;
import com.yanny.ali.network.AbstractServer;
import com.yanny.ali.network.LootDataChunkMessage;
import com.yanny.ali.network.LootDataReader;
import com.yanny.ali.plugin.client.TooltipUtils;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import com.yanny.ali.plugin.common.nodes.EntityLootTableNode;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.NotNull;

import java.io.ByteArrayOutputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

public class LootDataCapture {
    @NotNull
    public static Map<String, String> capture(AbstractServer aliServer, AliConfig config, RegistryAccess registryAccess) {
        IClientUtils utils = PluginManager.getInstance().clientRegistry;
        RegistryFriendlyByteBuf buf = LootDataReader.decompress(readChunks(aliServer), registryAccess);
        Map<Identifier, IDataNode> lootData = new HashMap<>();
        Map<Identifier, IDataNode> tradeData = new HashMap<>();

        try {
            LootDataReader.decode(utils, buf, lootData, tradeData);

            if (buf.isReadable()) {
                throw new GameTestAssertException(Component.literal(buf.readableBytes() + " byte(s) left unread after decoding"), 0);
            }
        } finally {
            buf.release();
        }

        Map<String, IDataNode> pages = new TreeMap<>();

        lootData.forEach((location, node) -> pages.put("loot/" + location.getNamespace() + "/" + location.getPath() + ".txt", node));
        tradeData.forEach((location, node) -> pages.put("trade/" + location.getNamespace() + "/" + location.getPath() + ".txt", node));

        Map<String, String> files = new TreeMap<>();

        pages.forEach((key, node) -> {
            files.put("normal/" + key, renderer(false, config, registryAccess).render(node));
            files.put("advanced/" + key, renderer(true, config, registryAccess).render(node));
        });

        return files;
    }

    private static byte[] readChunks(AbstractServer aliServer) {
        List<LootDataChunkMessage> chunks = aliServer.getChunks();
        ByteArrayOutputStream bos = new ByteArrayOutputStream();

        if (chunks.isEmpty()) {
            throw new GameTestAssertException(Component.literal("Server produced no loot data"), 0);
        }

        for (LootDataChunkMessage chunk : chunks) {
            bos.writeBytes(chunk.data());
        }

        return bos.toByteArray();
    }

    @NotNull
    private static GoldenRenderer renderer(boolean isAdvanced, AliConfig config, RegistryAccess registryAccess) {
        return new GoldenRenderer(isAdvanced, new NumberOptions(isAdvanced, config.showCharts, Locale.ROOT, false)) {
            @Override
            protected String describe(ICoreDataNode<?> node) {
                return node instanceof IItemNode itemNode ? itemToString(itemNode, registryAccess) : null;
            }

            @Override
            protected void appendExtra(StringBuilder builder, String indent, ICoreDataNode<?> node) {
                if (node instanceof EntityLootTableNode entityNode) {
                    for (EntityLootTableNode.Owner owner : entityNode.getOwners()) {
                        builder.append(indent).append("owner ").append(BuiltInRegistries.ENTITY_TYPE.getKey(owner.entityType())).append('\n');
                        appendTooltip(builder, indent + "  ", owner.infoTooltip());
                    }
                }
            }
        };
    }

    @NotNull
    private static String itemToString(IItemNode node, RegistryAccess registryAccess) {
        String count = " x" + NumberFormatter.slot(TooltipUtils.getSlotCount(node));

        return node.getItem().map((stack) -> stackToString(stack, count, registryAccess), (tag) -> "#" + tag.location() + (tag.isFor(Registries.ITEM) ? "" : " (" + tag.registry().identifier() + ")") + count);
    }

    @NotNull
    private static String stackToString(ItemStack stack, String count, RegistryAccess registryAccess) {
        String text = BuiltInRegistries.ITEM.getKey(stack.getItem()) + (stack.isEmpty() ? " x0" : count);
        DataComponentPatch patch = stack.getComponentsPatch();

        return patch.isEmpty() ? text : text + " " + DataComponentPatch.CODEC.encodeStart(registryAccess.createSerializationContext(NbtOps.INSTANCE), patch).getOrThrow();
    }
}
