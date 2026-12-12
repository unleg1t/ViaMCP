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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion;
import de.florianmichael.vialoadingbase.ViaLoadingBase;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C02PacketUseEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

/**
 * Packet order fixes for attacks and entity interactions.
 * <p>
 * All methods are static and are called directly from your own Minecraft hooks,
 * no event system is required. See the README for the hook points.
 */
public class AttackOrder {
    private static final Minecraft mc = Minecraft.getMinecraft();

    // 1.9+ player hitbox, without the 0.1 expansion that only 1.8 has
    private static final double MAX_HORIZONTAL = 0.3D;
    private static final double MAX_VERTICAL = 1.8D;

    // 1.9+ attack range is 3.0, and the server measures it to the real hitbox
    private static final double ATTACK_REACH = 3.0D;
    private static final double REACH_MARGIN = 0.05D;

    public static void sendConditionalSwing(MovingObjectPosition mop) {
        if (mop != null && mop.typeOfHit != MovingObjectPosition.MovingObjectType.ENTITY) mc.thePlayer.swingItem();
    }

    public static void sendFixedAttack(EntityPlayer entityIn, Entity target) {
        if (ViaLoadingBase.getInstance().getTargetVersion().olderThanOrEqualTo(ProtocolVersion.v1_8)) {
            mc.thePlayer.swingItem();
            mc.playerController.attackEntity(entityIn, target);
        } else {
            // 1.9+ cannot attack during an item use, so the use ends first, then the attack,
            // then the swing. This keeps Grim quiet about MultiActionsA/E and PacketOrderB.
            PacketFix.releaseUseItem(entityIn);
            mc.playerController.attackEntity(entityIn, target);
            mc.thePlayer.swingItem();
        }
    }

    /**
     * Returns the interaction vector for ``PlayerControllerMP#isPlayerRightClickingOnEntity``.
     * <p>
     * A 1.8 client hits the expanded hitbox (0.1 on every side), so its vector can be up to
     * 0.4 on the horizontal axes and from -0.1 to 1.9 on the vertical axis. 1.9+ expanded
     * the hitbox only for clients below 1.9, so Grim expects at most 0.3 and 0 to 1.8 from a
     * client that reports 1.21.x, and it flags ``InvalidInteractCursor`` beyond that.
     * <p>
     * Hook: PlayerControllerMP#isPlayerRightClickingOnEntity(), replace the ``Vec3 vec3`` line
     * with ``Vec3 vec3 = AttackOrder.interactVector(entityIn, movingObject);``
     */
    public static Vec3 interactVector(final Entity target, final MovingObjectPosition mop) {
        if (target == null || mop == null || mop.hitVec == null) {
            return new Vec3(0.0D, 0.0D, 0.0D);
        }

        final double x = mop.hitVec.xCoord - target.posX;
        final double y = mop.hitVec.yCoord - target.posY;
        final double z = mop.hitVec.zCoord - target.posZ;

        if (ViaLoadingBase.getInstance().getTargetVersion().olderThanOrEqualTo(ProtocolVersion.v1_8)) {
            return new Vec3(x, y, z);
        }

        return new Vec3(clamp(x, MAX_HORIZONTAL), clamp(y, 0.0D, MAX_VERTICAL), clamp(z, MAX_HORIZONTAL));
    }

    /**
     * 1.8 hits the expanded hitbox (0.1 on every side) and its ray reaches 4.5, so a 1.8
     * client can send an attack that is 3.1 away. 1.9+ measures to the real hitbox and
     * allows 3.0, so Grim flags Reach on that attack.
     * <p>
     * This returns true when the target is out of that range. The attack packet then has to
     * be dropped, because the server would flag it.
     */
    public static boolean isAttackTooFar(final Entity target) {
        if (target == null || mc.thePlayer == null
                || ViaLoadingBase.getInstance().getTargetVersion().olderThanOrEqualTo(ProtocolVersion.v1_8)) {
            return false;
        }

        final Vec3 eyes = mc.thePlayer.getPositionEyes(1.0F);
        final AxisAlignedBB box = target.getEntityBoundingBox();

        final double dx = Math.max(0.0D, Math.max(box.minX - eyes.xCoord, eyes.xCoord - box.maxX));
        final double dy = Math.max(0.0D, Math.max(box.minY - eyes.yCoord, eyes.yCoord - box.maxY));
        final double dz = Math.max(0.0D, Math.max(box.minZ - eyes.zCoord, eyes.zCoord - box.maxZ));

        return Math.sqrt(dx * dx + dy * dy + dz * dz) > ATTACK_REACH - REACH_MARGIN;
    }

    /**
     * Drops an attack packet for a target that the 1.9+ server sees as out of range.
     *
     * @return true if the packet must not be sent
     * <p>
     * Hook: NetworkManager#sendPacket(), at the top of the method
     */
    public static boolean cancelAttackOutOfReach(final Packet packet) {
        if (!(packet instanceof C02PacketUseEntity) || mc.theWorld == null) {
            return false;
        }

        final C02PacketUseEntity use = (C02PacketUseEntity) packet;
        if (use.getAction() != C02PacketUseEntity.Action.ATTACK) {
            return false;
        }

        return isAttackTooFar(use.getEntityFromWorld(mc.theWorld));
    }

    private static double clamp(final double value, final double max) {
        return clamp(value, -max, max);
    }

    private static double clamp(final double value, final double min, final double max) {
        if (value < min) {
            return min;
        }

        return value > max ? max : value;
    }
}
