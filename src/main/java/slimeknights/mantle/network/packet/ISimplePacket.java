package slimeknights.mantle.network.packet;

import net.minecraft.network.FriendlyByteBuf;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Packet interface to add common methods for registration.
 * In NeoForge 1.21, handlers receive {@link IPayloadContext} directly instead of
 * the old {@code Supplier<NetworkEvent.Context>}.
 */
public interface ISimplePacket {
  /**
   * Encodes a packet for the buffer
   * @param buf  Buffer instance
   */
  void encode(FriendlyByteBuf buf);

  /**
   * Handles receiving the packet.
   * @param context  Payload context — call {@code context.enqueueWork(Runnable)} for thread-safe work.
   *                 No need to call {@code setPacketHandled()} — NeoForge handles this automatically.
   */
  void handle(IPayloadContext context);
}
