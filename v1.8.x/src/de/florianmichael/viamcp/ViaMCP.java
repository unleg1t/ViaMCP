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

package de.florianmichael.viamcp;

import com.mojang.authlib.GameProfile;
import com.viaversion.viabackwards.protocol.v1_17to1_16_4.Protocol1_17To1_16_4;
import com.viaversion.viabackwards.protocol.v26_2to26_1.Protocol26_2To26_1;
import com.viaversion.viaversion.api.Via;
import com.viaversion.viaversion.api.connection.UserConnection;
import com.viaversion.viaversion.protocols.v1_16_1to1_16_2.packet.ClientboundPackets1_16_2;
import com.viaversion.viaversion.protocols.v1_16_1to1_16_2.packet.ServerboundPackets1_16_2;
import com.viaversion.viaversion.protocols.v1_16_4to1_17.packet.ClientboundPackets1_17;
import com.viaversion.viaversion.protocols.v1_16_4to1_17.packet.ServerboundPackets1_17;
import com.viaversion.viabackwards.protocol.v1_20_3to1_20_2.Protocol1_20_3To1_20_2;
import com.viaversion.viaversion.api.protocol.packet.PacketWrapper;
import com.viaversion.viaversion.api.protocol.packet.State;
import com.viaversion.viaversion.api.type.Types;
import com.viaversion.viaversion.protocols.v26_3to26_4.provider.ConnectionOptionsProvider;
import com.viaversion.viaversion.protocols.v26_3to26_4.provider.KeyExchangeProvider;
import com.viaversion.viaversion.protocols.base.ServerboundLoginPackets;
import com.viaversion.viaversion.api.protocol.remapper.PacketHandlers;
import com.viaversion.viabackwards.protocol.v1_17to1_16_4.storage.PlayerLastCursorItem;
import com.viaversion.viaversion.protocols.v1_21_11to26_1.packet.ClientboundPackets26_1;


import cn.ghostkokoro.viafix.ViaConnectionOptionsProvider;
import cn.ghostkokoro.viafix.ViaKeyExchangeProvider;
import de.florianmichael.vialoadingbase.ViaLoadingBase;
import de.florianmichael.viamcp.gui.AsyncVersionSlider;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Session;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class ViaMCP {
    public final static int NATIVE_VERSION = 47;
    public static ViaMCP INSTANCE;
    public UserConnection user;
    
    public static void create() {
        INSTANCE = new ViaMCP();
    }

    private AsyncVersionSlider asyncVersionSlider;
    private boolean loginFixRegistered;
    private boolean transactionFixRegistered;

    public ViaMCP() {
        ViaLoadingBase.ViaLoadingBaseBuilder.create().runDirectory(new File("ViaMCP")).nativeVersion(NATIVE_VERSION).onProtocolReload(protocolVersion -> {
            if (getAsyncVersionSlider() != null) {
                getAsyncVersionSlider().setVersion(protocolVersion.getVersion());
            }
        }).build();

        // Both fixes have to be registered before the connection logs in, so they cannot wait for applyFix()
        fixHypixelLogin();
        fixTransactions();
    }
    
    /**
     * Registers the 26.4 login providers, so a 26.4 server can encrypt and compress the connection.
     * <p>
     * Call it for each new connection, right before {@code pipeline().addLast(new MCPVLBPipeline(user))}.
     * The project classes must load before the {@code SessionKeys26_4} copy inside {@code ViaVersion-*.jar},
     * otherwise Java 8 fails with {@code XDH KeyFactory not available}.
     */
    public void ensure264Providers() {
        Via.getManager().getProviders().use(KeyExchangeProvider.class, new ViaKeyExchangeProvider());
        Via.getManager().getProviders().use(ConnectionOptionsProvider.class, new ViaConnectionOptionsProvider());
    }

    /**
     * Kept for existing user code. ViaRewind 4.2.0 and newer confirm 1.9 teleports itself.
     * <p>
     * It also retries the login and transaction fixes: on some setups Via* platforms load
     * after the constructor, so the protocols were not there yet.
     */
    @Deprecated
    public void applyFix() {
        fixHypixelLogin();
        fixTransactions();
        // fix26_2Attributes();
    }

    private void fixTransactions() {
        if (transactionFixRegistered) {
            return;
        }

        final Protocol1_17To1_16_4 protocol = Via.getManager().getProtocolManager().getProtocol(Protocol1_17To1_16_4.class);
        if (protocol == null) {
            ViaLoadingBase.LOGGER.warning("ViaMCP: Protocol1_17To1_16_4 is not loaded yet, applyFix() tries the transaction fix again");
            return;
        }

        // We handle the differences between those versions in the net code, so we can make the Via handlers pass through
        protocol.registerClientbound(ClientboundPackets1_17.PING, ClientboundPackets1_16_2.CONTAINER_ACK, wrapper -> {}, true);
        protocol.registerServerbound(ServerboundPackets1_16_2.CONTAINER_ACK, ServerboundPackets1_17.PONG, wrapper -> {}, true);
        transactionFixRegistered = true;
    }
    
    private void fixHypixelLogin() {
        if (loginFixRegistered) {
            return;
        }

        final Protocol1_20_3To1_20_2 protocol = Via.getManager().getProtocolManager().getProtocol(Protocol1_20_3To1_20_2.class);
        if (protocol == null) {
            ViaLoadingBase.LOGGER.warning("ViaMCP: Protocol1_20_3To1_20_2 is not loaded yet, applyFix() tries the Hypixel login fix again");
            return;
        }

        protocol.registerServerbound(State.LOGIN, ServerboundLoginPackets.LOGIN_ACKNOWLEDGED, packetWrapper -> {
            final UserConnection userConnection = packetWrapper.user();
            if (userConnection != null) {
                this.user = userConnection;
            }
        });

        protocol.registerServerbound(State.LOGIN, ServerboundLoginPackets.HELLO, packetWrapper -> {
            final UserConnection userConnection = packetWrapper.user();
            final Session session = Minecraft.getMinecraft().getSession();
            final GameProfile profile = session != null ? session.getProfile() : null;
            final String playerName = profile != null ? profile.getName() : null;

            // Without a connection or a name the packet stays untouched, so no null pointer and no broken login
            if (userConnection == null || playerName == null || playerName.isEmpty()) {
                return;
            }

            // Offline sessions have no UUID, use the same one the server generates
            UUID uuid = profile.getId();
            if (uuid == null) {
                uuid = UUID.nameUUIDFromBytes(playerName.getBytes(StandardCharsets.UTF_8));
            }

            // Build the whole packet first, then cancel and send, so a failure cannot leave a half sent login
            final PacketWrapper hello = PacketWrapper.create(ServerboundLoginPackets.HELLO, userConnection);
            hello.write(Types.STRING, playerName);
            hello.write(Types.UUID, uuid);

            try {
                packetWrapper.cancel();
                hello.sendToServer(Protocol1_20_3To1_20_2.class);
            } catch (Exception exception) {
                exception.printStackTrace();
            }
        });

        loginFixRegistered = true;
    }
    
	private void fix26_2Attributes() {
    	Protocol26_2To26_1 protocol26_2To26_1 = Via.getManager().getProtocolManager().getProtocol(Protocol26_2To26_1.class);
    	protocol26_2To26_1.registerClientbound(ClientboundPackets26_1.UPDATE_ATTRIBUTES, ClientboundPackets26_1.UPDATE_ATTRIBUTES, handler -> {
    		int entityId = handler.passthrough(Types.VAR_INT);
    		int size = handler.passthrough(Types.VAR_INT);
    		int newSize = size;

			// You should make a tool to save new attributes according to entityId
			// For example:
			// NewAttributes data = NewAttributes.get(entityId);
			
    		for (int i = 0; i < size; i++) {
    			int attributeId = handler.read(Types.VAR_INT);
    			int mappedId = protocol26_2To26_1.getMappingData().getNewAttributeId(attributeId);
    			String attributeKey = protocol26_2To26_1.getMappingData().getAttributeMappings().identifier(attributeId);
    			
    			double base = handler.read(Types.DOUBLE);
    			int modifierSize = handler.read(Types.VAR_INT);

    			double addValue = 0.0D;
    			double addMultipliedBase = 0.0D;
    			double multipliedTotal = 1.0D;

    			if (mappedId == -1) {
    				newSize--;
    			} else {
    				handler.write(Types.VAR_INT, mappedId);
    				handler.write(Types.DOUBLE, base);
    				handler.write(Types.VAR_INT, modifierSize);
    			}

    			for (int j = 0; j < modifierSize; j++) {
    				String modifierId = handler.read(Types.STRING);
    				double amount = handler.read(Types.DOUBLE);
    				byte operation = handler.read(Types.BYTE);

    				if (operation == 0) {
    					addValue += amount;
    				} else if (operation == 1) {
    					addMultipliedBase += amount;
    				} else if (operation == 2) {
    					multipliedTotal *= 1.0D + amount;
    				}

    				if (mappedId != -1) {
    					handler.write(Types.STRING, modifierId);
    					handler.write(Types.DOUBLE, amount);
    					handler.write(Types.BYTE, operation);
    				}
    			}

    			double finalValue = (base + addValue + base * addMultipliedBase) * multipliedTotal;

    			if ("minecraft:air_drag_modifier".equals(attributeKey)) {
    				// data.airDrag = MathUtil.clamp(finalValue, 0.0D, 2048.0D); // air drag, same as block friction but in air.
    			} else if ("minecraft:bounciness".equals(attributeKey)) {
    				// data.bounciness = MathUtil.clamp(finalValue, 0.0D, 1.0D); // block bounciness
    			} else if ("minecraft:friction_modifier".equals(attributeKey)) {
    				// data.friction = MathUtil.clamp(finalValue, 0.0D, 2048.0D); // block friction, explains how fast player can move on blocks.
    			}
    		}

    		if (size != newSize) {
    			handler.set(Types.VAR_INT, 1, newSize);
    		}
    	}, true);
    }

    public void initAsyncSlider() {
        this.initAsyncSlider(5, 5, 110, 20);
    }

    public void initAsyncSlider(int x, int y, int width, int height) {
        asyncVersionSlider = new AsyncVersionSlider(-1, x, y, Math.max(width, 110), height);
    }

    public AsyncVersionSlider getAsyncVersionSlider() {
        return asyncVersionSlider;
    }
}
