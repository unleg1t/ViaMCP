/*
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package de.florianmichael.viamcp.fixes;

import java.util.ArrayList;
import java.util.List;

import com.viaversion.viabackwards.protocol.v1_17to1_16_4.Protocol1_17To1_16_4;
import com.viaversion.viabackwards.protocol.v1_19to1_18_2.Protocol1_19To1_18_2;
import com.viaversion.viabackwards.protocol.v1_21_2to1_21.Protocol1_21_2To1_21;
import com.viaversion.viarewind.protocol.v1_9to1_8.Protocol1_9To1_8;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.api.minecraft.BlockPosition;
import com.viaversion.viaversion.api.minecraft.item.StructuredItem;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v1_16_4to1_17.packet.ServerboundPackets1_17;
import com.viaversion.viaversion.protocols.v1_18_2to1_19.packet.ServerboundPackets1_19;
import com.viaversion.viaversion.protocols.v1_21to1_21_2.packet.ServerboundPackets1_21_2;
import com.viaversion.viaversion.protocols.v1_8to1_9.packet.ServerboundPackets1_9;
import de.florianmichael.vialoadingbase.ViaLoadingBase;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.item.ItemSword;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.network.play.client.C03PacketPlayer;
import net.minecraft.network.play.client.C07PacketPlayerDigging;
import net.minecraft.network.play.client.C08PacketPlayerBlockPlacement;
import net.minecraft.network.play.client.C0APacketAnimation;
import net.minecraft.network.play.client.C09PacketHeldItemChange;
import net.minecraft.network.play.client.C0EPacketClickWindow;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovementInput;

/**
 * Packet level fixes for protocols above 1.8.x.
 * <p>
 * All methods are static and are called directly from your own Minecraft hooks,
 * no event system is required. See the README for the hook points.
 */
public class PacketFix {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private static boolean lastOnGround;
    private static int containerStateId;
    private static int sequenceId;
    private static int lastInputFlags = -1;
    private static boolean serverUseItem;
    private static boolean clientUseSeen;
    private static int placeTick = Integer.MIN_VALUE;
    private static final List<Packet> heldPackets = new ArrayList<>();
    private static boolean movementTickOpen;

    private PacketFix() {
    }

    private static ProtocolVersion targetVersion() {
        return ViaLoadingBase.getInstance().getTargetVersion();
    }

    private static UserConnection connection() {
        for (UserConnection userConnection : Via.getManager().getConnectionManager().getConnections()) {
            return userConnection;
        }

        return null;
    }

    /**
     * Sends the 1.9+ swing animation. Needed because 1.8 clients send C0APacketAnimation,
     * which the 1.9+ server expects as SWING with a hand id.
     * <p>
     * Hook: EntityPlayerSP#swingItem()
     */
    public static void send1_9Animation() {
        final UserConnection userConnection = connection();
        if (userConnection == null || !userConnection.getProtocolInfo().getPipeline().contains(Protocol1_9To1_8.class)) {
            return;
        }

        final PacketWrapper swing = PacketWrapper.create(ServerboundPackets1_9.SWING, userConnection);
        swing.write(Types.VAR_INT, 0); // 0 = main hand

        try {
            swing.sendToServer(Protocol1_9To1_8.class);
        } catch (Exception exception) {
            exception.printStackTrace();
        }
    }

    /**
     * Cancels the vanilla 1.8 swing packet and sends the 1.9 swing packet instead.
     *
     * @return true if the vanilla packet must not be sent
     * <p>
     * Hook: NetworkManager#sendPacket(), before the packet is added to the queue
     */
    public static boolean replaceSwingAnimation(final Packet packet) {
        if (!(packet instanceof C0APacketAnimation) || !targetVersion().newerThan(ProtocolVersion.v1_8) || mc.isSingleplayer()) {
            return false;
        }

        final UserConnection userConnection = connection();
        if (userConnection == null || !userConnection.getProtocolInfo().getPipeline().contains(Protocol1_9To1_8.class)) {
            return false;
        }

        send1_9Animation();
        return true;
    }

    /**
     * Sends a 1.8 swing packet to the server, which gets translated to the 1.9+ hand swing.
     */
    public static void sendSwingAnimation() {
        mc.getNetHandler().addToSendQueue(new C0APacketAnimation());
    }

    /**
     * 1.8 keeps the item use while the player attacks, and it even swallows the attack while
     * an item is in use. 1.9+ has no attack during a use: the use has to end first.
     * <p>
     * When the use is still open on the server, Grim flags ``MultiActionsA`` (attacked while
     * using an item) and ``MultiActionsE`` (swung while using an item), and it cancels the
     * swing packet. The attack then has no swing, so ``PacketOrderB`` flags as well.
     *
     * @return true if the item use was released
     * <p>
     * Hook: Minecraft#clickMouse(), 1st line, before the swing
     */
    public static boolean releaseUseItem(final EntityPlayer player) {
        if (player == null || !targetVersion().newerThan(ProtocolVersion.v1_8) || !player.isUsingItem()) {
            return false;
        }

        // The 1.8 code: sync the held slot, send RELEASE_USE_ITEM, then stop the use
        mc.playerController.onStoppedUsingItem(player);
        return true;
    }

    public static boolean isLocalSwordBlock(final EntityPlayer player) {
        if (player == null || !targetVersion().newerThan(ProtocolVersion.v1_8)) {
            return false;
        }

        return isSword(player.getItemInUse());
    }

    public static boolean isLocalSwordUse(final Packet packet) {
        if (mc.thePlayer == null || !targetVersion().newerThan(ProtocolVersion.v1_8)) {
            return false;
        }

        if (packet instanceof C08PacketPlayerBlockPlacement) {
            final C08PacketPlayerBlockPlacement placement = (C08PacketPlayerBlockPlacement) packet;
            return placement.getPlacedBlockDirection() == 255 && isSword(placement.getStack());
        }

        if (packet instanceof C07PacketPlayerDigging) {
            return ((C07PacketPlayerDigging) packet).getStatus() == C07PacketPlayerDigging.Action.RELEASE_USE_ITEM
                    && (isSword(mc.thePlayer.getItemInUse()) || isSword(mc.thePlayer.getHeldItem()));
        }

        return false;
    }

    private static boolean isSword(final ItemStack stack) {
        return stack != null && stack.getItem() instanceof ItemSword;
    }

    /**
     * Ends an open item use before an attack packet leaves the client.
     * <p>
     * This is the same as {@link #releaseUseItem} but it sits on the packet path, so it also
     * runs for an attack that your own code builds, for example a kill aura or an autoclicker,
     * and for a swing that your own code sends.
     *
     * @return true if the item use was released
     * <p>
     * Hook: NetworkManager#sendPacket(), at the top of the method
     */
    public static boolean fixUseItemBeforeAttack(final Packet packet) {
        if (mc.thePlayer == null) {
            return false;
        }

        // A module can send the use packet itself, then the own item use of the client stays
        // closed. Track the use on the server side too, or the release never runs.
        // A use that the client started ends on both sides without a packet (eaten food,
        // shot bow), and the flag of the server use has to follow that end
        if (serverUseItem && !mc.thePlayer.isUsingItem()) {
            if (clientUseSeen) {
                serverUseItem = false;
            }
        } else if (serverUseItem) {
            clientUseSeen = true;
        }

        if (packet instanceof C08PacketPlayerBlockPlacement) {
            if (((C08PacketPlayerBlockPlacement) packet).getPlacedBlockDirection() == 255) {
                serverUseItem = true;
                clientUseSeen = false;
            } else {
                placeTick = mc.thePlayer.ticksExisted;
            }

            return false;
        }

        if (packet instanceof C07PacketPlayerDigging) {
            if (((C07PacketPlayerDigging) packet).getStatus() == C07PacketPlayerDigging.Action.RELEASE_USE_ITEM) {
                serverUseItem = false;
            }

            return false;
        }

        // A held slot change ends the use on 1.9+ servers too
        if (packet instanceof C09PacketHeldItemChange) {
            serverUseItem = false;
            return false;
        }

        if (packet instanceof C02PacketUseEntity) {
            if (((C02PacketUseEntity) packet).getAction() != C02PacketUseEntity.Action.ATTACK) {
                return false;
            }
        } else if (!(packet instanceof C0APacketAnimation)) {
            return false;
        }

        // A block placement swings too, and a release in the same tick as the placement packet
        // is PacketOrderI (type=release, rightClicking=true) and a setback
        if (!targetVersion().newerThan(ProtocolVersion.v1_8) || placeTick == mc.thePlayer.ticksExisted
                || (!serverUseItem && !mc.thePlayer.isUsingItem())) {
            return false;
        }

        serverUseItem = false;
        mc.playerController.onStoppedUsingItem(mc.thePlayer);
        return true;
    }

    /**
     * @return true when the last item use packet went out and no release packet did. This covers
     * a use that only a module opened: the client has no use of its own then, but the server
     * still predicts the 0.2 input and flags NoSlow on a full one.
     */
    public static boolean isServerUsingItem() {
        return serverUseItem;
    }

    /**
     * Opens the packet window of one movement tick.
     * <p>
     * 1.8 computes the move first and sends the movement packet last. A module in
     * ``onUpdateWalkingPlayer`` (a kill aura, an autoblock, a release mode of a no slow module)
     * sends the use and the release of a block between these two steps. The server then reads
     * that block state for a move that was computed without it: it predicts a 0.2 input for a
     * full speed move, or a full input for a slowed move. The offset is near 0.2, so Grim flags
     * ``NoSlow``. A quick block and release in the air makes one bad tick at the use and one at
     * the release, and the two ticks sit next to each other.
     * <p>
     * The fix holds these packets and sends them after the movement packet of the same tick, so
     * the block state starts and ends on the tick border that the move is computed on.
     *
     * <p>
     * Hook: EntityPlayerSP#onUpdateWalkingPlayer(), right after {@link #sendPlayerInput()}
     */
    public static void startMovementTick() {
        movementTickOpen = targetVersion().newerThan(ProtocolVersion.v1_8) && !mc.isSingleplayer() && mc.thePlayer != null;
    }

    /**
     * Sends the held packets, after the movement packet of this tick.
     *
     * <p>
     * Hook: EntityPlayerSP#onUpdateWalkingPlayer(), at the end of the method, before it returns
     */
    public static void finishMovementTick() {
        movementTickOpen = false;
        if (heldPackets.isEmpty()) {
            return;
        }

        final List<Packet> packets = new ArrayList<>(heldPackets);
        heldPackets.clear();

        // The packets go through the normal packet path again, so every fix of this class runs
        // on them a second time, now after the movement packet.
        for (final Packet packet : packets) {
            mc.getNetHandler().addToSendQueue(packet);
        }
    }

    /**
     * Holds the block state packets of a module, and the attack that follows them, until the
     * movement packet of this tick is out.
     *
     * @return true if the packet must not be sent now
     * <p>
     * Hook: NetworkManager#sendPacket(), 1st line of the method, before every other fix
     */
    public static boolean holdForMovement(final Packet packet) {
        if (!movementTickOpen) {
            return false;
        }

        // The attack and the swing have to stay behind the use and the release of the same tick,
        // so the server does not read them as a multi action (MultiActionsA, MultiActionsE).
        // They also must not skip the hold: a swing that is replaced by the 1.9 swing packet
        // leaves this method through another path, and it would then arrive before its release.
        if (isUseItemPacket(packet) || isAttackPacket(packet)) {
            heldPackets.add(packet);
            return true;
        }

        return false;
    }

    private static boolean isUseItemPacket(final Packet packet) {
        if (packet instanceof C08PacketPlayerBlockPlacement) {
            return ((C08PacketPlayerBlockPlacement) packet).getPlacedBlockDirection() == 255;
        }

        if (packet instanceof C07PacketPlayerDigging) {
            return ((C07PacketPlayerDigging) packet).getStatus() == C07PacketPlayerDigging.Action.RELEASE_USE_ITEM;
        }

        return false;
    }

    private static boolean isAttackPacket(final Packet packet) {
        if (packet instanceof C02PacketUseEntity) {
            return ((C02PacketUseEntity) packet).getAction() == C02PacketUseEntity.Action.ATTACK;
        }

        return packet instanceof C0APacketAnimation;
    }

    /**
     * 1.13+ servers do not swing the hand when an item is dropped, the client has to do it.
     *
     * @return true if a swing packet has to be sent
     * <p>
     * Hook: NetworkManager#sendPacket()
     */
    public static boolean isDropPacket(final Packet packet) {
        if (!targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_13)) {
            return false;
        }

        if (packet instanceof C07PacketPlayerDigging) {
            final C07PacketPlayerDigging.Action action = ((C07PacketPlayerDigging) packet).getStatus();
            return action == C07PacketPlayerDigging.Action.DROP_ITEM || action == C07PacketPlayerDigging.Action.DROP_ALL_ITEMS;
        }

        if (packet instanceof C0EPacketClickWindow) {
            return ((C0EPacketClickWindow) packet).getMode() == 4;
        }

        return false;
    }

    /**
     * Sets the container state id of the open screen. 1.19+ servers send this id with every
     * container content packet and expect it back in the click packet.
     */
    public static void setContainerStateId(final int stateId) {
        containerStateId = Math.max(stateId, 0);
    }

    /**
     * 1.19+ replaces window clicks with the 1.19 CONTAINER_CLICK packet, which carries the
     * container state id and an empty carried item.
     *
     * @return true if the vanilla packet must not be sent
     * <p>
     * Hook: NetworkManager#sendPacket()
     */
    public static boolean replaceContainerClick(final C0EPacketClickWindow packet) {
        if (!targetVersion().newerThan(ProtocolVersion.v1_18_2)) {
            return false;
        }

        final int slotId = packet.getSlotId();
        final int usedButton = packet.getUsedButton();
        final int mode = packet.getMode();
        if (slotId < -1 || usedButton < 0 || mode < 0 || mode > 6) {
            return false;
        }

        final UserConnection userConnection = connection();
        if (userConnection == null || !userConnection.getProtocolInfo().getPipeline().contains(Protocol1_19To1_18_2.class)) {
            return false;
        }

        final PacketWrapper click = PacketWrapper.create(ServerboundPackets1_19.CONTAINER_CLICK, userConnection);
        click.write(Types.BYTE, (byte) packet.getWindowId());
        click.write(Types.VAR_INT, containerStateId);
        click.write(Types.SHORT, (short) (slotId == -1 ? -999 : slotId)); // -999 = outside the window
        click.write(Types.BYTE, (byte) usedButton);
        click.write(Types.VAR_INT, mode);
        click.write(Types.VAR_INT, 0); // no changed slots
        click.write(Types.ITEM1_13_2, StructuredItem.empty()); // empty carried item

        try {
            click.sendToServer(Protocol1_19To1_18_2.class);
        } catch (Exception exception) {
            exception.printStackTrace();
            return false;
        }

        return true;
    }

    /**
     * Returns the next action sequence id for 1.19+ packets.
     */
    public static int nextSequenceId() {
        return ++sequenceId;
    }

    /**
     * 1.17+ moved block digging to the PLAYER_ACTION packet, 1.19+ added a sequence id to it.
     *
     * @return true if the vanilla packet must not be sent
     * <p>
     * Hook: NetworkManager#sendPacket()
     */
    public static boolean replacePlayerAction(final C07PacketPlayerDigging packet) {
        final ProtocolVersion targetVersion = targetVersion();
        if (targetVersion.olderThan(ProtocolVersion.v1_17)) {
            return false;
        }

        final C07PacketPlayerDigging.Action action = packet.getStatus();
        if (action != C07PacketPlayerDigging.Action.START_DESTROY_BLOCK && action != C07PacketPlayerDigging.Action.STOP_DESTROY_BLOCK) {
            return false;
        }

        final UserConnection userConnection = connection();
        if (userConnection == null) {
            return false;
        }

        final BlockPos position = packet.getPosition();
        final BlockPosition blockPosition = new BlockPosition(position.getX(), position.getY(), position.getZ());
        final short facing = (short) packet.getFacing().getIndex();

        try {
            if (targetVersion.newerThanOrEqualTo(ProtocolVersion.v1_19)) {
                if (!userConnection.getProtocolInfo().getPipeline().contains(Protocol1_19To1_18_2.class)) {
                    return false;
                }

                final PacketWrapper playerAction = PacketWrapper.create(ServerboundPackets1_19.PLAYER_ACTION, userConnection);
                playerAction.write(Types.VAR_INT, action.ordinal());
                playerAction.write(Types.BLOCK_POSITION1_14, blockPosition);
                playerAction.write(Types.UNSIGNED_BYTE, facing);
                playerAction.write(Types.VAR_INT, nextSequenceId());
                playerAction.sendToServer(Protocol1_19To1_18_2.class);
            } else {
                if (!userConnection.getProtocolInfo().getPipeline().contains(Protocol1_17To1_16_4.class)) {
                    return false;
                }

                final PacketWrapper playerAction = PacketWrapper.create(ServerboundPackets1_17.PLAYER_ACTION, userConnection);
                playerAction.write(Types.VAR_INT, action.ordinal());
                playerAction.write(Types.BLOCK_POSITION1_14, blockPosition);
                playerAction.write(Types.UNSIGNED_BYTE, facing);
                playerAction.sendToServer(Protocol1_17To1_16_4.class);
            }
        } catch (Exception exception) {
            exception.printStackTrace();
            return false;
        }

        return true;
    }

    /**
     * From 1.17 up to 1.20 the server expects a rotation reset after using an item
     * (block placement direction 255, for example when eating or shooting).
     *
     * @return true if the client has to reset its rotation
     * <p>
     * Hook: PlayerControllerMP#sendUseItem(), where the placement uses direction 255
     */
    public static boolean shouldResetRotation(final C08PacketPlayerBlockPlacement packet) {
        final ProtocolVersion targetVersion = targetVersion();
        return targetVersion.newerThanOrEqualTo(ProtocolVersion.v1_17)
                && targetVersion.olderThan(ProtocolVersion.v1_21)
                && packet.getPlacedBlockDirection() == 255;
    }

    /**
     * Sends the 1.21.2+ player input packet with the real keys of this client.
     * <p>
     * 1.21.2 moved the movement input to its own packet. ViaBackwards builds that packet from
     * the movement direction, not from the keys: it uses the last position delta, so any strafe,
     * any backwards move and any diagonal move can be reported as plain forward. Grim then
     * predicts the wrong input and flags Simulation, GroundSpoof and NoSlow.
     * <p>
     * Send this every tick, right before the movement packets, so it is the last input the
     * server reads.
     *
     * <p>
     * Hook: EntityPlayerSP#onUpdateWalkingPlayer(), at the top of the method
     */
    public static void sendPlayerInput() {
        if (!targetVersion().newerThanOrEqualTo(ProtocolVersion.v1_21_2) || mc.thePlayer == null) {
            return;
        }

        final MovementInput input = mc.thePlayer.movementInput;
        if (input == null) {
            return;
        }

        int flags = 0;
        if (input.moveForward > 0.0F) {
            flags |= 0x01; // forward
        } else if (input.moveForward < 0.0F) {
            flags |= 0x02; // backward
        }

        if (input.moveStrafe > 0.0F) {
            flags |= 0x04; // left
        } else if (input.moveStrafe < 0.0F) {
            flags |= 0x08; // right
        }

        if (input.jump) {
            flags |= 0x10; // jump
        }

        if (input.sneak) {
            flags |= 0x20; // sneak
        }

        if (mc.thePlayer.isSprinting()) {
            flags |= 0x40; // sprint
        }

        final UserConnection userConnection = connection();
        if (userConnection == null || flags == lastInputFlags) {
            return;
        }

        lastInputFlags = flags;

        final PacketWrapper playerInput = PacketWrapper.create(ServerboundPackets1_21_2.PLAYER_INPUT, userConnection);
        playerInput.write(Types.BYTE, (byte) flags);

        try {
            playerInput.sendToServer(Protocol1_21_2To1_21.class);
        } catch (Exception exception) {
            lastInputFlags = -1;
            exception.printStackTrace();
        }
    }

    /**
     * Drops the stored input, so the next tick sends the input packet again.
     */
    public static void resetPlayerInput() {
        lastInputFlags = -1;
    }

    /**
     * 1.9+ servers drop a flying packet that only repeats the last on-ground state,
     * because it would make the server rubberband the player.
     *
     * @return true if the packet must not be sent
     * <p>
     * Hook: EntityPlayerSP#onUpdateWalkingPlayer()
     */
    public static boolean isRedundantFlying(final C03PacketPlayer packet) {
        if (!targetVersion().newerThan(ProtocolVersion.v1_8)) {
            return false;
        }

        // getRotating() is the 1.8 MCP name of the rotation flag
        final boolean redundant = !packet.isMoving() && !packet.getRotating() && packet.isOnGround() == lastOnGround;
        lastOnGround = packet.isOnGround();
        return redundant;
    }
}
