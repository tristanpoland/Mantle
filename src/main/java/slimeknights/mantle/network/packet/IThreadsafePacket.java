package slimeknights.mantle.network.packet;

import net.neoforged.neoforge.network.handling.IPayloadContext;

/**
 * Packet that automatically queues its logic on the main thread for thread safety.
 */
public interface IThreadsafePacket extends ISimplePacket {
  @Override
  default void handle(IPayloadContext context) {
    context.enqueueWork(() -> handleThreadsafe(context));
  }

  /**
   * Handles receiving the packet on the main server/client thread.
   * @param context  Payload context — use {@code (ServerPlayer) context.player()} to get the sender on the server.
   */
  void handleThreadsafe(IPayloadContext context);
}
