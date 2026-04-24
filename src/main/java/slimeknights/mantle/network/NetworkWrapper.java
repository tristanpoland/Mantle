package slimeknights.mantle.network;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import slimeknights.mantle.Mantle;
import slimeknights.mantle.network.packet.ISimplePacket;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

/**
 * Network wrapper using NeoForge 1.21's payload-based networking.
 *
 * All packets in one channel share a single {@link ChannelPayload} type;
 * the int packet-id + raw bytes distinguish individual messages.
 *
 * Usage:
 *   // In RegisterPayloadHandlersEvent (mod bus):
 *   myWrapper.registerPayloads(event);
 *
 *   // Register packets before that event fires:
 *   myWrapper.registerPacket(MyPacket.class, MyPacket::new, null);
 */
@SuppressWarnings({"unused", "WeakerAccess"})
public class NetworkWrapper {
  private final String version;
  final ChannelPayload.Type payloadType;

  private final List<RegisteredPacket<?>> packets = new ArrayList<>();
  private final Map<Class<?>, Integer> classToId = new IdentityHashMap<>();
  private int nextId = 0;

  /** @deprecated Give your channel a version string. */
  @Deprecated
  public NetworkWrapper(ResourceLocation channelName) {
    this(channelName, "1");
  }

  public NetworkWrapper(ResourceLocation channelName, String version) {
    this.version = version;
    this.payloadType = new ChannelPayload.Type(channelName);
  }

  // ── Registration ────────────────────────────────────────────────────────

  /**
   * Registers an {@link ISimplePacket}.
   * @param direction  Unused; kept for source-level compatibility with the 1.20 API.
   */
  public <MSG extends ISimplePacket> void registerPacket(Class<MSG> clazz,
                                                          Function<FriendlyByteBuf, MSG> decoder,
                                                          @Nullable Object direction) {
    registerPacket(clazz, ISimplePacket::encode, decoder, ISimplePacket::handle, direction);
  }

  public <MSG> void registerPacket(Class<MSG> clazz,
                                    BiConsumer<MSG, FriendlyByteBuf> encoder,
                                    Function<FriendlyByteBuf, MSG> decoder,
                                    BiConsumer<MSG, IPayloadContext> handler,
                                    @Nullable Object direction) {
    registerPacketNoLogger(clazz, encoder, wrapLogger(clazz, decoder), handler, direction);
  }

  public <MSG> void registerPacketNoLogger(Class<MSG> clazz,
                                            BiConsumer<MSG, FriendlyByteBuf> encoder,
                                            Function<FriendlyByteBuf, MSG> decoder,
                                            BiConsumer<MSG, IPayloadContext> handler,
                                            @Nullable Object direction) {
    int id = nextId++;
    classToId.put(clazz, id);
    packets.add(new RegisteredPacket<>(clazz, encoder, decoder, handler));
  }

  private static <MSG> Function<FriendlyByteBuf, MSG> wrapLogger(Class<MSG> clazz,
                                                                   Function<FriendlyByteBuf, MSG> decoder) {
    return buf -> {
      try {
        return decoder.apply(buf);
      } catch (Exception e) {
        Mantle.logger.error("Exception decoding packet {}", clazz.getName(), e);
        throw e;
      }
    };
  }

  /**
   * Registers this channel with NeoForge.
   * Call from a {@link RegisterPayloadHandlersEvent} listener on the mod event bus.
   */
  public void registerPayloads(RegisterPayloadHandlersEvent event) {
    PayloadRegistrar registrar = event.registrar(version);
    registrar.playBidirectional(
      payloadType.neoType(),
      ChannelPayload.streamCodec(this),
      this::dispatch);
  }

  // ── Dispatch ────────────────────────────────────────────────────────────

  @SuppressWarnings("unchecked")
  private <MSG> void dispatch(ChannelPayload payload, IPayloadContext context) {
    RegisteredPacket<MSG> entry = (RegisteredPacket<MSG>) packets.get(payload.id());
    FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(payload.data()));
    MSG msg;
    try {
      msg = entry.decoder.apply(buf);
    } catch (Exception e) {
      Mantle.logger.error("Exception decoding packet id={}", payload.id(), e);
      return;
    }
    entry.handler.accept(msg, context);
  }

  // ── Payload factory ──────────────────────────────────────────────────────

  @SuppressWarnings("unchecked")
  private ChannelPayload makePayload(Object msg) {
    Integer id = classToId.get(msg.getClass());
    if (id == null) throw new IllegalArgumentException("Packet not registered: " + msg.getClass().getName());
    RegisteredPacket<Object> entry = (RegisteredPacket<Object>) packets.get(id);
    FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer());
    entry.encoder.accept(msg, buf);
    byte[] data = new byte[buf.readableBytes()];
    buf.readBytes(data);
    buf.release();
    return new ChannelPayload(id, data, payloadType);
  }

  // ── Sending ──────────────────────────────────────────────────────────────

  public void sendToServer(Object msg) {
    PacketDistributor.sendToServer(makePayload(msg));
  }

  public void sendTo(Object msg, Player player) {
    if (player instanceof ServerPlayer sp) sendTo(msg, sp);
  }

  public void sendTo(Object msg, ServerPlayer player) {
    PacketDistributor.sendToPlayer(player, makePayload(msg));
  }

  public void sendToClientsAround(Object msg, ServerLevel level, BlockPos pos) {
    PacketDistributor.sendToPlayersTrackingChunk(level, level.getChunkAt(pos).getPos(), makePayload(msg));
  }

  public void sendToTrackingAndSelf(Object msg, Entity entity) {
    PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, makePayload(msg));
  }

  public void sendToTracking(Object msg, Entity entity) {
    PacketDistributor.sendToPlayersTrackingEntity(entity, makePayload(msg));
  }

  public void sendVanillaPacket(Packet<?> packet, Entity entity) {
    if (entity instanceof ServerPlayer sp) sp.connection.send(packet);
  }

  // ── Internal types ────────────────────────────────────────────────────────

  private record RegisteredPacket<MSG>(
    Class<MSG> clazz,
    BiConsumer<MSG, FriendlyByteBuf> encoder,
    Function<FriendlyByteBuf, MSG> decoder,
    BiConsumer<MSG, IPayloadContext> handler
  ) {}
}
