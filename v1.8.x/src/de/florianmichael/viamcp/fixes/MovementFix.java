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

/**
 * Movement helpers for servers that run the Grim 2.x prediction engine.
 * <p>
 * Grim counts the movement packets between two position packets. The limit is
 * 20 for a 1.8 client and 19 for every newer client (BadPacketsE, BadPacketsV).
 * A 1.8 client refreshes its position after 20 packets, but the server sees the
 * target version, so Grim uses the 19 limit and flags the client.
 * <p>
 * All methods are static and are called directly from your own Minecraft hooks,
 * no event system is required. See the README for the hook points.
 */
public class MovementFix {
    private static final Minecraft mc = Minecraft.getMinecraft();

    private MovementFix() {
    }

    /**
     * Returns the tick count at which the next position packet has to be sent.
     * <p>
     * 20 is the vanilla 1.8 value. 19 sends the position one packet earlier, so the
     * masked target version stays inside the 19 packet window of Grim.
     *
     * @return 19 for a target version above 1.8, otherwise 20
     */
    public static int positionUpdateTicks() {
        // Riding sends its own position packets, keep the vanilla value there
        if (mc.thePlayer == null || mc.thePlayer.ridingEntity != null) {
            return 20;
        }

        return ViaLoadingBase.getInstance().getTargetVersion().newerThan(ProtocolVersion.v1_8) ? 19 : 20;
    }

    /**
     * Grim simulates the movement of the version that the server sees. A 1.8 client that
     * says it is 1.21.x moves a little differently every tick.
     * <p>
     * Grim gives the 0.03 movement tolerance (and the GroundSpoof vertical tolerance) only
     * to clients below 1.18.2. Every newer client gets 0.0002.
     *
     * @return true if the selected target version still gets the 0.03 tolerance
     */
    public static boolean hasPredictionTolerance() {
        return ViaLoadingBase.getInstance().getTargetVersion().olderThan(ProtocolVersion.v1_18_2);
    }

    /**
     * A 1.8 client sends a position only when the position moved more than 0.03
     * (squared 9.0E-4) or after 20 packets. The small movement of a stop, of a start and of
     * a push is never reported, so the server keeps the old position and Grim sees the
     * player in the air or next to its own body.
     * <p>
     * This returns true when the position changed at all, so every such tick is reported.
     * Other players then see the real movement, and a hit does not make the body jump.
     *
     * @return true if a position packet has to be sent for this movement
     * <p>
     * Hook: EntityPlayerSP#onUpdateWalkingPlayer(), added to the ``flag2`` check
     */
    public static boolean shouldReportPosition(final double deltaX, final double deltaY, final double deltaZ) {
        if (!ViaLoadingBase.getInstance().getTargetVersion().newerThan(ProtocolVersion.v1_8)) {
            return false;
        }

        return deltaX != 0.0D || deltaY != 0.0D || deltaZ != 0.0D;
    }

    /**
     * Same as {@link #positionUpdateTicks()}, but for the check in the code.
     *
     * @return true if the client has to send a position packet in this tick
     * <p>
     * Hook: EntityPlayerSP#onUpdateWalkingPlayer(), the position part of the packet choice
     */
    public static boolean shouldRefreshPosition(final int ticks) {
        return ticks >= positionUpdateTicks();
    }
}
