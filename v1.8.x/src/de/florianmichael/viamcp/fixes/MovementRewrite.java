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
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;

/**
 * Rewrites the movement of the 1.8 client with the movement of the target version.
 * <p>
 * Grim and every other prediction based anticheat simulate the movement of the version that
 * the server sees. The server sees the target version, so the 1.8 movement has to follow the
 * same rules, or every tick has a small offset.
 * <p>
 * Checked against the 26.3 client jar:
 * `LivingEntity#travel`, `#travelInAir`, `#travelInWater`, `#travelInLava`,
 * `#handleRelativeFrictionAndCalculateMovement`, `#handleOnClimbable`,
 * `#getFrictionInfluencedSpeed`, `#getFluidFallingAdjustedMovement`, `#jumpOutOfFluid`,
 * `#aiStep`, `Entity#getInputVector` and `Player#travel`.
 * <p>
 * Covered paths: air, ground, water, lava, ladders and the fluid jump out.
 * <p>
 * The limb swing (the walk animation) is updated in {@link #travel} too. 1.8 updates it at
 * the end of the replaced method, so the animation would freeze without it.
 * Not covered: elytra (1.8 has none), riding, attributes (`FRICTION_MODIFIER`,
 * `AIR_DRAG_MODIFIER`, `GRAVITY`, `WATER_MOVEMENT_EFFICIENCY`), powder snow and the
 * collision code itself. The 1.8 collision code stays in use.
 * <p>
 * All methods are static and are called directly from your own Minecraft hooks,
 * no event system is required. See the README for the hook points.
 */
public final class MovementRewrite {
    private static final Minecraft mc = Minecraft.getMinecraft();
    private static final double MODERN_MIN_MOTION = 0.003D; // 1.9+
    private static final double LEGACY_MIN_MOTION = 0.005D; // 1.8
    private static final double MODERN_HORIZONTAL_MIN_MOTION = 9.0E-6D; // 1.21.5+ uses the squared horizontal length
    private static final double GRAVITY = 0.08D;
    private static final float AIR_SPEED = 0.02F;
    private static final float SPRINT_AIR_SPEED = 0.026F;
    private static final double AIR_DRAG = 0.98D;
    private static final double WATER_DRAG = 0.8D;
    private static final float BLOCK_FRICTION = 0.91F;
    private static final float SWIM_SPEED = 0.02F;
    private static final float MODERN_ACCELERATION = 0.21600002F; // 1.14+
    private static final float SWEET_SPOT_SLIPPERINESS = 0.6F; // 26.2+: this value and below uses the speed as it is
    private static final double MIN_INPUT = 1.0E-7D; // modern input vector threshold
    private static final double CLIMB_LIMIT = 0.15D;
    private static final double CLIMB_BOOST = 0.2D;
    private static final double FLUID_JUMP_BOOST = 0.3D;
    private static final float ITEM_USE_INPUT_SCALE = 0.2F;

    private static int itemSlowTick = Integer.MIN_VALUE;
    private static float itemSlowMultiplier = 1.0F;

    private MovementRewrite() {
    }

    /**
     * @return true if the selected target version moves like 1.9 or newer
     */
    public static boolean isModern() {
        return ViaLoadingBase.getInstance().getTargetVersion().newerThan(ProtocolVersion.v1_8);
    }

    /**
     * Drops very small motion, like the client of the target version does.
     * <p>
     * 1.8 drops motion below 0.005. 1.9+ drops motion below 0.003 on each axis. 1.21.5+ drops
     * the horizontal pair when its squared length is below 9.0E-6, and the vertical axis below 0.003.
     *
     * <p>
     * Hook: EntityLivingBase#onLivingUpdate(), replace the three
     * ``if (Math.abs(this.motionX) &lt; 0.005D)`` checks with this call.
     */
    public static void cutMotion(final EntityLivingBase entity) {
        final ProtocolVersion target = ViaLoadingBase.getInstance().getTargetVersion();

        if (target.olderThanOrEqualTo(ProtocolVersion.v1_8)) {
            cutAxis(entity, LEGACY_MIN_MOTION);
            return;
        }

        // 26.3: a player cuts the horizontal pair as one vector, X and Z together
        if (target.newerThanOrEqualTo(ProtocolVersion.v1_21_5)) {
            if (entity.motionX * entity.motionX + entity.motionZ * entity.motionZ < MODERN_HORIZONTAL_MIN_MOTION) {
                entity.motionX = 0.0D;
                entity.motionZ = 0.0D;
            }

            if (Math.abs(entity.motionY) < MODERN_MIN_MOTION) {
                entity.motionY = 0.0D;
            }

            return;
        }

        cutAxis(entity, MODERN_MIN_MOTION);
    }

    private static void cutAxis(final EntityLivingBase entity, final double min) {
        if (Math.abs(entity.motionX) < min) {
            entity.motionX = 0.0D;
        }

        if (Math.abs(entity.motionY) < min) {
            entity.motionY = 0.0D;
        }

        if (Math.abs(entity.motionZ) < min) {
            entity.motionZ = 0.0D;
        }
    }

    /**
     * Moves the player for one tick with the movement of the target version, for every path:
     * air, ground, water, lava and ladders.
     *
     * <p>
     * Hook: EntityLivingBase#moveEntityWithHeading(). Put this at the top of the method:
     * <pre>
     * if (MovementRewrite.travel(this, strafe, forward)) {
     *     return;
     * }
     * // vanilla 1.8 code for everything that is not covered
     * </pre>
     *
     * @return true if this method moved the player, false if the vanilla code has to run
     */
    public static boolean travel(final EntityLivingBase entity, final float strafe, final float forward) {
        return travel(entity, strafe, forward, entity.rotationYaw);
    }

    /**
     * Same as {@link #travel(EntityLivingBase, float, float)}, but with the yaw of the move.
     * <p>
     * A client with a rotation manager moves with the yaw of the rotation that the server
     * sees, not with ``rotationYaw``. Pass that yaw here, or the rotation manager move fix
     * is skipped and the player walks in the direction of the look.
     *
     * <p>
     * Hook: EntityLivingBase#moveEntityWithHeading()
     */
    public static boolean travel(final EntityLivingBase entity, float strafe, float forward, final float yaw) {
        // Only the own player moves like the target version. A remote player or a bot moves
        // with the position packets of the server.
        if (!isModern() || !(entity instanceof EntityPlayer) || entity != mc.thePlayer) {
            return false;
        }

        final EntityPlayer player = (EntityPlayer) entity;

        // Riding and flying keep the 1.8 code. Elytra does not exist in 1.8.
        if (player.ridingEntity != null || player.capabilities.isFlying) {
            return false;
        }

        // The slow of an item use is a part of the input, so it has to be the amount that the
        // server predicts. Grim wants 0.2 while the server thinks a use is open, and the full
        // input when it does not. A value between the two matches neither and flags NoSlow.
        //
        // 1.8 multiplies the input by 0.2 in EntityPlayerSP#onLivingUpdate. A module that frees
        // the slow replaces that value, and then it owns the input: the slow is not applied
        // again, or the no slow module would do nothing. The value of the last scale is read
        // from {@link #noteItemUseSlow(float)}.
        if (player.isUsingItem() || PacketFix.isServerUsingItem()) {
            final float factor = itemUseFactor(player);
            strafe *= factor;
            forward *= factor;
        }

        // 1.13+ swims with the look direction while sprinting in water
        if (player.isSprinting() && player.isInWater() && swimsWhenSprinting()) {
            swimPush(player);
        }

        if (entity.isInWater()) {
            travelInWater(entity, strafe, forward, yaw);
            finishStep(entity);
            return true;
        }

        if (entity.isInLava()) {
            travelInLava(entity, strafe, forward, yaw);
            finishStep(entity);
            return true;
        }

        travelOnGroundOrAir(entity, strafe, forward, yaw);
        finishStep(entity);
        return true;
    }

    /**
     * Records the multiplier that the 1.8 item use slow applied to the input of this tick.
     * <p>
     * Pass 1.0F when a module cancelled the slow. {@link #travel} then keeps the input of the
     * module, because a value other than 0.2 means that the module set it. Only the untouched
     * 0.2 of the 1.8 code is corrected: to the 0.2 that the server predicts, or to the full
     * input when the release already went out.
     * <p>
     * Without this call the item use slow of a client module stays as it is.
     *
     * <p>
     * Hook: EntityPlayerSP#onLivingUpdate(), inside the item use block, after the input scale
     */
    public static void noteItemUseSlow(final float multiplier) {
        itemSlowTick = mc.thePlayer == null ? Integer.MIN_VALUE : mc.thePlayer.ticksExisted;
        itemSlowMultiplier = multiplier;
    }

    /**
     * @return the factor that brings the input of this tick to the value of the target version,
     * or 1.0 when this tick has no record of the 1.8 item use slow
     */
    private static float itemUseFactor(final EntityPlayer player) {
        if (itemSlowTick != player.ticksExisted) {
            return PacketFix.isServerUsingItem() ? ITEM_USE_INPUT_SCALE : 1.0F;
        }

        final float applied = itemSlowMultiplier;
        if (applied <= 0.0F) {
            return 1.0F;
        }

        // A no slow module changed the slow, so the input stays as the module set it
        if (applied != ITEM_USE_INPUT_SCALE) {
            return 1.0F;
        }

        // The vanilla slow is in the input. A use that the server no longer sees loses it.
        return PacketFix.isServerUsingItem() ? 1.0F : 1.0F / applied;
    }

    /**
     * A player that holds jump on a ladder gets the 0.2 boost in the modern client too.
     */
    private static boolean isJumping(final EntityLivingBase entity) {
        return entity instanceof net.minecraft.client.entity.EntityPlayerSP
                && ((net.minecraft.client.entity.EntityPlayerSP) entity).movementInput.jump;
    }

    /**
     * The modern client cuts the small motion at the end of the move, not at the start of the
     * next tick. 1.8 cuts first, so a motion of 0.004 was dropped one tick too early and the
     * last step of a stop was lost (one Simulation flag).
     */
    private static void finishStep(final EntityLivingBase entity) {
        // Grim (SprintE) wants no sprint in the tick after a horizontal collision, for example
        // a jump into the side of a stair or a slab. 1.8 stops the sprint in onLivingUpdate
        // one tick later, which is too late for that check.
        if (entity instanceof EntityPlayer && entity.isCollidedHorizontally && entity.isSprinting()) {
            ((EntityPlayer) entity).setSprinting(false);
        }

        cutMotion(entity);
        updateLimbSwing(entity);
    }

    /**
     * The last lines of the 1.8 ``EntityLivingBase#moveEntityWithHeading``. When
     * {@link #travel} returns true, that code does not run, so the walk animation stops:
     * the legs do not move, the player looks like it floats, and the body jerks when the
     * value changes again (for example when the player gets hit).
     */
    private static void updateLimbSwing(final EntityLivingBase entity) {
        entity.prevLimbSwingAmount = entity.limbSwingAmount;

        final double movedX = entity.posX - entity.prevPosX;
        final double movedZ = entity.posZ - entity.prevPosZ;

        float swing = MathHelper.sqrt_double(movedX * movedX + movedZ * movedZ) * 4.0F;
        if (swing > 1.0F) {
            swing = 1.0F;
        }

        entity.limbSwingAmount += (swing - entity.limbSwingAmount) * 0.4F;
        entity.limbSwing += entity.limbSwingAmount;
    }

    /**
     * Kept for code that used the first version of this class.
     */
    public static boolean travelNormal(final EntityLivingBase entity, final float strafe, final float forward) {
        return travel(entity, strafe, forward);
    }

    private static boolean swimsWhenSprinting() {
        return ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_13);
    }

    /**
     * Player#travel: a sprinting player in water is pushed to the look direction.
     */
    private static void swimPush(final EntityPlayer player) {
        final float pitch = player.rotationPitch;
        final double lookY = -MathHelper.sin(pitch * 0.017453292F);

        final double push = lookY < -0.2D ? 0.085D : 0.06D;

        // A player that looks up and jumps does not get the push. isJumping is protected in 1.8,
        // so read the jump key of the local player instead.
        if (lookY > 0.0D && player instanceof net.minecraft.client.entity.EntityPlayerSP
                && ((net.minecraft.client.entity.EntityPlayerSP) player).movementInput.jump) {
            return;
        }

        player.motionY += (lookY - player.motionY) * push;
    }

    /**
     * 26.3 LivingEntity#travelInAir with the ladder part of
     * LivingEntity#handleRelativeFrictionAndCalculateMovement.
     */
    private static void travelOnGroundOrAir(final EntityLivingBase entity, final float strafe, final float forward, final float yaw) {
        final boolean onGround = entity.onGround;
        final float slipperiness = onGround ? blockSlipperiness(entity) : 1.0F; // 26.3: 1.0 in the air
        final float friction = slipperiness * BLOCK_FRICTION;
        final float speed;

        if (!onGround) {
            // The air speed of the target version. Do not read jumpMovementFactor: 1.8 does
            // not always update it when the sprint starts again in the air, and Grim then
            // predicts another speed than the client moves (Simulation on a re-sprint).
            speed = entity.isSprinting() ? SPRINT_AIR_SPEED : AIR_SPEED;
        } else if (slipperiness <= SWEET_SPOT_SLIPPERINESS
                && ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v26_2)) {
            speed = entity.getAIMoveSpeed(); // 26.3 drops the 0.21600002 factor at 0.6 and below
        } else {
            speed = entity.getAIMoveSpeed() * (MODERN_ACCELERATION / (slipperiness * slipperiness * slipperiness));
        }

        moveRelative(entity, strafe, forward, speed, yaw);
        climb(entity);
        entity.moveEntity(entity.motionX, entity.motionY, entity.motionZ);

        // Ladder boost after the move
        if ((entity.isCollidedHorizontally || isJumping(entity)) && entity.isOnLadder()) {
            entity.motionY = CLIMB_BOOST;
        }

        // End of the tick, same order as the modern client: gravity, air drag, block friction
        entity.motionY = (entity.motionY - GRAVITY) * AIR_DRAG;
        entity.motionX *= (double) friction;
        entity.motionZ *= (double) friction;
    }

    /**
     * 26.3 LivingEntity#travelInWater. The water movement efficiency attribute is 0 on a 1.8
     * client, so the efficiency part is not needed.
     */
    private static void travelInWater(final EntityLivingBase entity, final float strafe, final float forward, final float yaw) {
        final boolean falling = entity.motionY <= 0.0D;
        final float slowDown = entity.isSprinting() ? 0.9F : 0.8F; // getWaterSlowDown() is 0.8

        moveRelative(entity, strafe, forward, SWIM_SPEED, yaw);
        entity.moveEntity(entity.motionX, entity.motionY, entity.motionZ);

        if (entity.isCollidedHorizontally && entity.isOnLadder()) {
            entity.motionY = CLIMB_BOOST;
        }

        entity.motionX *= (double) slowDown;
        entity.motionY *= WATER_DRAG;
        entity.motionZ *= (double) slowDown;

        fluidFallingAdjustment(entity, falling);
        jumpOutOfFluid(entity);
    }

    /**
     * 26.3 LivingEntity#travelInLava.
     */
    private static void travelInLava(final EntityLivingBase entity, final float strafe, final float forward, final float yaw) {
        final boolean falling = entity.motionY <= 0.0D;

        moveRelative(entity, strafe, forward, SWIM_SPEED, yaw);
        entity.moveEntity(entity.motionX, entity.motionY, entity.motionZ);

        // isInShallowFluid(LAVA) in 26.3 is a fluid height check. A 1.8 client has no fluid
        // heights, so inside a lava block counts as deep.
        if (entity.isInsideOfMaterial(net.minecraft.block.material.Material.lava)) {
            entity.motionX *= 0.5D;
            entity.motionY *= WATER_DRAG;
            entity.motionZ *= 0.5D;
            fluidFallingAdjustment(entity, falling);
        } else {
            entity.motionX *= 0.5D;
            entity.motionY *= 0.5D;
            entity.motionZ *= 0.5D;
        }

        entity.motionY -= GRAVITY / 4.0D;

        jumpOutOfFluid(entity);
    }

    /**
     * 26.3 LivingEntity#getFluidFallingAdjustedMovement: gravity inside a fluid is gravity / 16,
     * with a small correction so the client does not report -0.003 forever.
     */
    private static void fluidFallingAdjustment(final EntityLivingBase entity, final boolean falling) {
        if (entity.isSprinting()) {
            return;
        }

        final double step = GRAVITY / 16.0D;

        if (falling && Math.abs(entity.motionY - 0.005D) >= 0.003D && Math.abs(entity.motionY - step) < 0.003D) {
            entity.motionY = -0.003D;
        } else {
            entity.motionY -= step;
        }
    }

    /**
     * 26.3 LivingEntity#jumpOutOfFluid: a player that swims against a wall gets pushed up.
     */
    private static void jumpOutOfFluid(final EntityLivingBase entity) {
        if (!entity.isCollidedHorizontally) {
            return;
        }

        final double y = entity.motionY + 0.6D - entity.posY + GRAVITY;

        if (entity.isOffsetPositionInLiquid(entity.motionX, y, entity.motionZ)) {
            entity.motionY = FLUID_JUMP_BOOST;
        }
    }

    /**
     * 26.3 LivingEntity#handleOnClimbable. Does nothing when the entity is not on a ladder.
     */
    private static void climb(final EntityLivingBase entity) {
        if (!entity.isOnLadder()) {
            return;
        }

        entity.fallDistance = 0.0F;

        entity.motionX = MathHelper.clamp_double(entity.motionX, -CLIMB_LIMIT, CLIMB_LIMIT);
        entity.motionZ = MathHelper.clamp_double(entity.motionZ, -CLIMB_LIMIT, CLIMB_LIMIT);
        entity.motionY = Math.max(entity.motionY, -CLIMB_LIMIT);

        // Sneaking stops the slide down, the modern client uses the same rule
        if (entity.motionY < 0.0D && entity.isSneaking()) {
            entity.motionY = 0.0D;
        }
    }

    /**
     * Adds the input to the motion with the modern client math (double precision).
     */
    private static void moveRelative(final EntityLivingBase entity, final float strafe, final float forward, final float speed, final float yaw) {
        final double lengthSquared = (double) strafe * (double) strafe + (double) forward * (double) forward;

        if (lengthSquared < MIN_INPUT) {
            return;
        }

        final double scale = squareInput() ? squareScale(lengthSquared, strafe, forward) : (lengthSquared > 1.0D ? 1.0D / Math.sqrt(lengthSquared) : 1.0D);
        final double inputX = (double) strafe * scale * (double) speed;
        final double inputZ = (double) forward * scale * (double) speed;

        final float sin = MathHelper.sin(yaw * 0.017453292F);
        final float cos = MathHelper.cos(yaw * 0.017453292F);

        entity.motionX += inputX * (double) cos - inputZ * (double) sin;
        entity.motionZ += inputZ * (double) cos + inputX * (double) sin;
    }

    /**
     * 1.21.5+ keeps the full speed of a diagonal move: the input is scaled to the unit
     * square, not to the unit circle. A diagonal is 0.707 on each axis there, and 0.693
     * with the older math.
     */
    private static boolean squareInput() {
        return ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_21_5);
    }

    private static double squareScale(final double lengthSquared, final float strafe, final float forward) {
        final double length = Math.sqrt(lengthSquared);
        final double other = Math.min(Math.abs(strafe), Math.abs(forward));
        final double longest = Math.max(Math.abs(strafe), Math.abs(forward));
        final double additional = longest == 0.0D ? 0.0D : other / longest;
        final double distance = Math.sqrt(1.0D + additional * additional);

        return Math.min(length * distance, 1.0D) / length;
    }

    /**
     * Returns the slipperiness of the block below the entity.
     */
    private static float blockSlipperiness(final EntityLivingBase entity) {
        final int x = MathHelper.floor_double(entity.posX);
        final int y = MathHelper.floor_double(entity.getEntityBoundingBox().minY) - 1;
        final int z = MathHelper.floor_double(entity.posZ);

        final Block block = entity.worldObj.getBlockState(new BlockPos(x, y, z)).getBlock();
        return block.slipperiness;
    }
}
