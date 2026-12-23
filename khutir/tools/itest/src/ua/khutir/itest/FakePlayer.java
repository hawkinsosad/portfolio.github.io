package ua.khutir.itest;

import com.mojang.authlib.GameProfile;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.embedded.EmbeddedChannel;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.*;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.phys.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;

import java.net.InetSocketAddress;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

/** Гравець без клієнта: справжній ServerPlayer, а дії йдуть тими самими пакетами, що й від гри. */
final class FakePlayer {
    final ServerPlayer nms;
    final List<String> chat = new CopyOnWriteArrayList<>();
    /** Те, що показала б книга рецептів у клієнті. */
    final Map<Integer, net.minecraft.world.item.crafting.display.RecipeDisplayEntry> book = new java.util.concurrent.ConcurrentHashMap<>();
    /** Адреса, через яку «зайшов» гравець, і посилання на ресурспак, яке він отримав. */
    static String joinedVia;
    volatile String packUrl;
    private int seq = 1;

    private final class Conn extends Connection {
        Conn() {
            super(PacketFlow.SERVERBOUND);
            channel = new EmbeddedChannel();
            address = new InetSocketAddress("127.0.0.1", 1);
            if (joinedVia != null) virtualHost = InetSocketAddress.createUnresolved(joinedVia, 25565);
        }
        @Override public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> i, T l) {}
        @Override public void setupOutboundProtocol(ProtocolInfo<?> i) {}
        @Override public boolean isConnected() { return true; }
        @Override public void send(Packet<?> p) { got(p); }
        @Override public void send(Packet<?> p, ChannelFutureListener l) { got(p); }
        @Override public void send(Packet<?> p, ChannelFutureListener l, boolean f) { got(p); }
    }

    private void got(Packet<?> p) {
        switch (p) {
            case ClientboundSystemChatPacket c -> chat.add(plain(c.content()));
            case ClientboundSetActionBarTextPacket c -> chat.add(plain(c.text()));
            case ClientboundKeepAlivePacket k -> later(() -> nms.connection.handleKeepAlive(new ServerboundKeepAlivePacket(k.getId())));
            case ClientboundPlayerPositionPacket t -> later(() -> nms.connection.handleAcceptTeleportPacket(new ServerboundAcceptTeleportationPacket(t.id(), nms.getX(), nms.getY(), nms.getZ(), nms.getYRot(), nms.getXRot())));
            case ClientboundResourcePackPushPacket r -> packUrl = r.url();
            case ClientboundRecipeBookAddPacket r -> {
                if (r.replace()) book.clear();
                for (var e : r.entries()) book.put(e.contents().id().index(), e.contents());
            }
            case ClientboundRecipeBookRemovePacket r -> r.recipes().forEach(i -> book.remove(i.index()));
            case ClientboundBundlePacket b -> b.subPackets().forEach(this::got);
            default -> {}
        }
    }

    private static String plain(net.minecraft.network.chat.Component c) { return c.getString(); }

    private void later(Runnable r) { Bukkit.getScheduler().runTask(ITest.instance, r); }

    FakePlayer(String name, Location at) {
        MinecraftServer s = MinecraftServer.getServer();
        GameProfile gp = new GameProfile(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes()), name);
        nms = new ServerPlayer(s, ((CraftWorld) at.getWorld()).getHandle(), gp, ClientInformation.createDefault());
        s.getPlayerList().placeNewPlayer(new Conn(), nms, CommonListenerCookie.createInitial(gp, false));
        nms.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
        bukkit().teleport(at);
    }

    Player bukkit() { return nms.getBukkitEntity(); }

    void sneak(boolean on) {
        nms.connection.handlePlayerInput(new ServerboundPlayerInputPacket(new Input(false, false, false, false, false, on, false)));
    }

    /** ПКМ по грані блоку. */
    void useOn(Block b, BlockFace f) {
        Vec3 hit = new Vec3(b.getX() + .5 + f.getModX() * .5, b.getY() + .5 + f.getModY() * .5, b.getZ() + .5 + f.getModZ() * .5);
        nms.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                new BlockHitResult(hit, Direction.valueOf(f.name()), new BlockPos(b.getX(), b.getY(), b.getZ()), false), seq++));
    }

    /** ПКМ «у повітря» — клієнт шле це й одразу після ПКМ по блоку чи гравцю, якщо там нічого не сталося. */
    void useAir() {
        nms.connection.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, seq++, 0f, -80f));
    }

    /** ПКМ по верху блоку в точці dx, dz на висоті h. */
    void useTop(Block b, double dx, double h, double dz) {
        nms.connection.handleUseItemOn(new ServerboundUseItemOnPacket(InteractionHand.MAIN_HAND,
                new BlockHitResult(new Vec3(b.getX() + dx, b.getY() + h, b.getZ() + dz), Direction.UP, new BlockPos(b.getX(), b.getY(), b.getZ()), false), seq++));
    }

    /** ПКМ по сутності. */
    void use(Entity e) {
        nms.connection.handleInteract(new ServerboundInteractPacket(e.getEntityId(), InteractionHand.MAIN_HAND, new Vec3(0, .3, 0), bukkit().isSneaking()));
    }

    /** ЛКМ по сутності. */
    void attack(Entity e) {
        nms.connection.handleAttack(new ServerboundAttackPacket(e.getEntityId()));
    }

    void click(int slot, boolean shift) {
        var m = nms.containerMenu;
        nms.connection.handleContainerClick(new ServerboundContainerClickPacket(m.containerId, m.getStateId(), (short) slot, (byte) 0,
                shift ? ContainerInput.QUICK_MOVE : ContainerInput.PICKUP, Int2ObjectMaps.emptyMap(), HashedStack.EMPTY));
    }

    org.bukkit.inventory.ItemStack result(net.minecraft.world.item.crafting.display.RecipeDisplayEntry e) {
        var l = e.resultItems(net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(nms.level()));
        return l.isEmpty() ? null : org.bukkit.craftbukkit.inventory.CraftItemStack.asBukkitCopy(l.getFirst());
    }

    /** Клік по рецепту в книзі. */
    void clickBook(int index) {
        nms.connection.handlePlaceRecipe(new ServerboundPlaceRecipePacket(nms.containerMenu.containerId,
                new net.minecraft.world.item.crafting.display.RecipeDisplayId(index), false));
    }

    boolean heard(String part) { return chat.stream().anyMatch(s -> s.contains(part)); }

    /** Фальшиве з'єднання сервер не тікає, тож про розрив повідомляємо самі — інакше гравець лишається у світі й тримає чанки. */
    void quit() {
        nms.connection.onDisconnect(new net.minecraft.network.DisconnectionDetails(net.minecraft.network.chat.Component.literal("bye")));
        if (Bukkit.getPlayer(nms.getUUID()) != null) throw new AssertionError("гравець не вийшов: " + nms.getUUID());
    }
}
