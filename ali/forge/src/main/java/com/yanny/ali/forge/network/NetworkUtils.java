package com.yanny.ali.forge.network;

import com.yanny.ali.network.DoneMessage;
import com.yanny.ali.network.LootDataChunkMessage;
import com.yanny.ali.network.RequestLootDataMessage;
import com.yanny.ali.network.StartMessage;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;

public class NetworkUtils {
    private static int messageId = 0;

    public static void registerClient(SimpleChannel channel) {
        Client client = new Client(channel);

        channel.messageBuilder(LootDataChunkMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(LootDataChunkMessage::encode).decoder(LootDataChunkMessage::new).consumerNetworkThread(client::onLootDataChunk).add();
        channel.messageBuilder(StartMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StartMessage::encode).decoder(StartMessage::new).consumerNetworkThread(client::onStart).add();
        channel.messageBuilder(DoneMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DoneMessage::encode).decoder(DoneMessage::new).consumerNetworkThread(client::onDone).add();
    }

    public static void registerCommon(SimpleChannel channel, Server server) {
        channel.messageBuilder(RequestLootDataMessage.class, getMessageId(), NetworkDirection.PLAY_TO_SERVER)
                .encoder(RequestLootDataMessage::encode).decoder(RequestLootDataMessage::new).consumerNetworkThread(server::onStartSendingLootData).add();
    }

    private static int getMessageId() {
        return ++messageId;
    }
}
