package slimeknights.mantle.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Multiplexed payload that carries all packets registered to a single {@link NetworkWrapper}.
 * The {@code id} selects the decoder/handler; {@code data} is the raw serialized packet.
 */
public record ChannelPayload(int id, byte[] data, Type channelType) implements CustomPacketPayload {

  @Override
  public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
    return channelType.neoType();
  }

  /** Per-channel type wrapper — one instance per {@link NetworkWrapper}. */
  public static class Type {
    private final CustomPacketPayload.Type<ChannelPayload> neoType;

    public Type(ResourceLocation id) {
      this.neoType = new CustomPacketPayload.Type<>(id);
    }

    public CustomPacketPayload.Type<ChannelPayload> neoType() {
      return neoType;
    }
  }

  /** Builds a {@link StreamCodec} bound to the given wrapper's payload type. */
  static StreamCodec<FriendlyByteBuf, ChannelPayload> streamCodec(NetworkWrapper wrapper) {
    Type type = wrapper.payloadType;
    return StreamCodec.of(
      (buf, payload) -> {
        buf.writeVarInt(payload.id());
        buf.writeByteArray(payload.data());
      },
      buf -> new ChannelPayload(buf.readVarInt(), buf.readByteArray(), type)
    );
  }
}
