package br.com.petrick.fornalhastech.network;

import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

public final class ModNetwork {
    private ModNetwork() {}

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(SetVisualColorPacket.TYPE, SetVisualColorPacket.CODEC, SetVisualColorPacket::handle);
    }
}
