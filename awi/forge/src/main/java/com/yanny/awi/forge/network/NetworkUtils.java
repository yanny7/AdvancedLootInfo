package com.yanny.awi.forge.network;

import com.yanny.awi.network.DoneMessage;
import com.yanny.awi.network.RequestWorldgenDataMessage;
import com.yanny.awi.network.StartMessage;
import com.yanny.awi.network.WorldgenDataChunkMessage;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.simple.SimpleChannel;

public class NetworkUtils {
    private static int messageId = 0;

    public static void registerClient(SimpleChannel channel) {
        Client client = new Client(channel);

        channel.messageBuilder(WorldgenDataChunkMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(WorldgenDataChunkMessage::encode).decoder(WorldgenDataChunkMessage::new).consumerNetworkThread(client::onWorldgenDataChunk).add();
        channel.messageBuilder(StartMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(StartMessage::encode).decoder(StartMessage::new).consumerNetworkThread(client::onStart).add();
        channel.messageBuilder(DoneMessage.class, getMessageId(), NetworkDirection.PLAY_TO_CLIENT)
                .encoder(DoneMessage::encode).decoder(DoneMessage::new).consumerNetworkThread(client::onDone).add();
    }

    public static void registerCommon(SimpleChannel channel, Server server) {
        channel.messageBuilder(RequestWorldgenDataMessage.class, getMessageId(), NetworkDirection.PLAY_TO_SERVER)
                .encoder(RequestWorldgenDataMessage::encode).decoder(RequestWorldgenDataMessage::new).consumerNetworkThread(server::onStartSendingWorldgenData).add();
    }

    private static int getMessageId() {
        return ++messageId;
    }
}
