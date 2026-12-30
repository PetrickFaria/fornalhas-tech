package br.com.petrick.fornalhastech.network;

import br.com.petrick.fornalhastech.FornalhasTech;
import br.com.petrick.fornalhastech.blockentity.TechFurnaceEntity;
import br.com.petrick.fornalhastech.menu.TechFurnaceMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;

public record SetVisualColorPacket(BlockPos pos, int color) implements CustomPacketPayload {
    public static final Type<SetVisualColorPacket> TYPE =
            new Type<>(Identifier.fromNamespaceAndPath(FornalhasTech.MODID, "set_visual_color"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SetVisualColorPacket> CODEC =
            StreamCodec.composite(BlockPos.STREAM_CODEC, SetVisualColorPacket::pos,
                    ByteBufCodecs.VAR_INT, SetVisualColorPacket::color, SetVisualColorPacket::new);

    @Override
    public Type<SetVisualColorPacket> type() {
        return TYPE;
    }

    public void handle(IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || color < -1 || color > TechFurnaceEntity.COPPER_COLOR) return;
        if (player.containerMenu instanceof TechFurnaceMenu menu
                && menu.getBlockPos().equals(pos)
                && menu.stillValid(player)
                && player.level().getBlockEntity(pos) instanceof TechFurnaceEntity furnace
                && (color == -1 || TechFurnaceEntity.canUseColor(furnace.coreTier(), color))) {
            if (color >= 0) menu.setVisualColorIndex(color);
            player.openMenu(furnace);
        }
    }
}
