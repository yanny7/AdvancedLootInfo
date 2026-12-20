package com.yanny.awi.forge.network;

import com.yanny.awi.network.DoneMessage;
import com.yanny.awi.network.RequestWorldgenDataMessage;
import com.yanny.awi.network.StartMessage;
import com.yanny.awi.network.WorldgenDataChunkMessage;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.SimpleChannel;

import java.util.function.BiConsumer;

public class NetworkUtils {
    private static int messageId = 0;

    public static void registerClient(SimpleChannel channel) {
        Client client = new Client(channel);

        channel.messageBuilder(WorldgenDataChunkMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .codec(WorldgenDataChunkMessage.CODEC)
                .consumerNetworkThread((BiConsumer<WorldgenDataChunkMessage, CustomPayloadEvent.Context>) client::onWorldgenDataChunk)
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
        channel.messageBuilder(RequestWorldgenDataMessage.class, getMessageId(), NetworkDirection.PLAY_TO_SERVER)
                .codec(RequestWorldgenDataMessage.CODEC)
                .consumerNetworkThread((BiConsumer<RequestWorldgenDataMessage, CustomPayloadEvent.Context>) server::onStartSendingWorldgenData)
                .add();
    }

    private static int getMessageId() {
        return ++messageId;
    }
}
