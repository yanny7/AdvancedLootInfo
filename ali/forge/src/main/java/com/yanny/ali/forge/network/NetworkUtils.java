package com.yanny.ali.forge.network;

import com.yanny.ali.network.DoneMessage;
import com.yanny.ali.network.LootDataChunkMessage;
import com.yanny.ali.network.RequestLootDataMessage;
import com.yanny.ali.network.StartMessage;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.SimpleChannel;

import java.util.function.BiConsumer;

public class NetworkUtils {
    private static int messageId = 0;

    public static void registerClient(SimpleChannel channel) {
        Client client = new Client(channel);

        channel.messageBuilder(LootDataChunkMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .codec(LootDataChunkMessage.CODEC)
                .consumerNetworkThread((BiConsumer<LootDataChunkMessage, CustomPayloadEvent.Context>) client::onLootDataChunk)
                .add();
        channel.messageBuilder(StartMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .codec(StartMessage.CODEC)
                .consumerNetworkThread((BiConsumer<StartMessage, CustomPayloadEvent.Context>) client::onStart)
                .add();
        channel.messageBuilder(DoneMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .codec(DoneMessage.CODEC)
                .consumerNetworkThread((BiConsumer<DoneMessage, CustomPayloadEvent.Context>) client::onDone)
                .add();
    }

    public static void registerCommon(SimpleChannel channel, Server server) {
        channel.messageBuilder(RequestLootDataMessage.class, getMessageId(), NetworkDirection.PLAY_TO_SERVER)
                .codec(RequestLootDataMessage.CODEC)
                .consumerNetworkThread((BiConsumer<RequestLootDataMessage, CustomPayloadEvent.Context>) server::onStartSendingLootData)
                .add();
    }

    private static int getMessageId() {
        return ++messageId;
    }
}
