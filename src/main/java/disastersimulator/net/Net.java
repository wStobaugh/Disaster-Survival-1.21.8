package disastersimulator.net;

import disastersimulator.DisasterSimulator;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.RegistryByteBuf;
import net.minecraft.network.codec.PacketCodec;
import net.minecraft.network.codec.PacketCodecs;
import net.minecraft.network.packet.CustomPayload;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;

public final class Net {
    private Net() {}

    /* ---------- Shared wire types ---------- */

    public record CardWire(String id, String name, String description, Identifier texture) {
        public static final PacketCodec<RegistryByteBuf, CardWire> CODEC = PacketCodec.tuple(
                PacketCodecs.STRING, CardWire::id,
                PacketCodecs.STRING, CardWire::name,
                PacketCodecs.STRING, CardWire::description,
                Identifier.PACKET_CODEC, CardWire::texture,
                CardWire::new
        );
    }

    /* ---------- S2C payloads ---------- */

    public record OpenCardsS2CPayload(List<CardWire> cards) implements CustomPayload {
        public static final Id<OpenCardsS2CPayload> ID =
                new Id<>(Identifier.of(DisasterSimulator.MOD_ID, "open_cards"));
        public static final PacketCodec<RegistryByteBuf, OpenCardsS2CPayload> CODEC =
                PacketCodec.tuple(PacketCodecs.collection(ArrayList::new, CardWire.CODEC),
                        OpenCardsS2CPayload::cards, OpenCardsS2CPayload::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    public record AnnounceS2CPayload(String title, String subtitle) implements CustomPayload {
        public static final Id<AnnounceS2CPayload> ID =
                new Id<>(Identifier.of(DisasterSimulator.MOD_ID, "announce"));
        public static final PacketCodec<RegistryByteBuf, AnnounceS2CPayload> CODEC =
                PacketCodec.tuple(PacketCodecs.STRING, AnnounceS2CPayload::title,
                        PacketCodecs.STRING, AnnounceS2CPayload::subtitle,
                        AnnounceS2CPayload::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    /* ---------- C2S payload ---------- */

    public record PickCardC2SPayload(String id) implements CustomPayload {
        public static final Id<PickCardC2SPayload> ID =
                new Id<>(Identifier.of(DisasterSimulator.MOD_ID, "pick_card"));
        public static final PacketCodec<RegistryByteBuf, PickCardC2SPayload> CODEC =
                PacketCodec.tuple(PacketCodecs.STRING, PickCardC2SPayload::id, PickCardC2SPayload::new);
        @Override public Id<? extends CustomPayload> getId() { return ID; }
    }

    /* ---------- Registration ---------- */

    /** Call on BOTH client & server init. */
    private static boolean REGISTERED = false;
    public static synchronized void registerPayloadTypes() {
        // Prevent double register
        if (REGISTERED) return;
        REGISTERED = true;
        PayloadTypeRegistry.playS2C().register(OpenCardsS2CPayload.ID, OpenCardsS2CPayload.CODEC);
        PayloadTypeRegistry.playS2C().register(AnnounceS2CPayload.ID, AnnounceS2CPayload.CODEC);
        PayloadTypeRegistry.playC2S().register(PickCardC2SPayload.ID, PickCardC2SPayload.CODEC);
    }

    /* ---------- Convenience senders ---------- */

    public static void s2cOpenCards(ServerPlayerEntity to, List<CardWire> cards) {
        ServerPlayNetworking.send(to, new OpenCardsS2CPayload(cards));
    }

    public static void s2cAnnounce(Iterable<ServerPlayerEntity> players, String title, String subtitle) {
        var payload = new AnnounceS2CPayload(title, subtitle);
        for (ServerPlayerEntity p : players) {
            ServerPlayNetworking.send(p, payload);
        }
    }

    /* ---------- C2S receiver hook ---------- */

    public static void c2sRegisterPickHandler(BiConsumer<ServerPlayerEntity, String> onPick) {
        ServerPlayNetworking.registerGlobalReceiver(PickCardC2SPayload.ID, (payload, context) -> {
            var player = context.player();
            context.server().execute(() -> onPick.accept(player, payload.id()));
        });
    }
}
