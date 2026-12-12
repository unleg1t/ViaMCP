# ViaMCP
ViaVersion VersionSwitcher for Minecraft Coder Pack (MCP)

## About
This repository only supports **1.8.x clients**. The ``v1.12.x`` and ``v1.21.x`` client versions were removed, so all code and all hook points below are for a 1.8.x client.

This project is a version switcher for the protocol, not a bypass. The fixes below only make the client send and move with the rules of the selected version, so a server reads a normal client of that version. They do not target, defeat or hide from any anticheat or server side check, and this repository has no code for a named anticheat. Select the target version that the server allows, and follow its rules.

If you are interested in the project, or you have issues / suggestions, feel free to join our discord!
[![Discord](https://img.shields.io/badge/Discord-Join-5865F2?logo=discord&logoColor=white)](https://discord.gg/V6xUFnmRpJ)

## Content
<!-- TOC -->
* [ViaMCP](#viamcp)
  * [Setup](#setup)
    * [Main-Class](#main-class)
    * [NetworkManager](#networkmanager)
  * [Version Control](#version-control)
    * [Version Slider](#version-slider)
  * [Clientside Fixes](#clientside-fixes)
    * [Attack Order Fixes](#attack-order-fixes)
    * [Swing Animation Fix for 1.9+](#swing-animation-fix-for-19)
    * [Interact Cursor Fix for 1.9+](#interact-cursor-fix-for-19)
    * [Attack Reach Fix for 1.9+](#attack-reach-fix-for-19)
    * [Block Sound Fixes](#block-sound-fixes)
    * [Drop Item Swing Fix for 1.13+](#drop-item-swing-fix-for-113)
    * [Block Placement Rotation Fix for 1.17 - 1.20.x](#block-placement-rotation-fix-for-117---120x)
    * [Player Action Fix for 1.17+](#player-action-fix-for-117)
    * [Inventory Click Fix for 1.19+](#inventory-click-fix-for-119)
    * [Flying Packet Fix for 1.9+](#flying-packet-fix-for-19)
    * [Transaction Fixes for 1.17+](#transaction-fixes-for-117)
    * [SequenceId Fixes for 1.19+](#sequenceid-fix-for-119)
    * [~~Client Tick Fixes for 1.21.2+~~](#client-tick-fixes-for-1212)
    * [New Attributes Fixes for 26.2+](#new-attributes-fix-for-262)
    * [Hypixel Join Fix](#hypixel-join-fix)
    * [Login Fixes for 26.4+](#login-fixes-for-264)
    * [Other version dependent hook points](#other-version-dependent-hook-points)
  * [Version Behaviour Checklist](#version-behaviour-checklist)
  * [Sending raw packets (e.g 1.9 interactions)](#sending-raw-packets-eg-19-interactions)
  * [Exporting Without JAR Files](#exporting-without-jar-files)
<!-- TOC -->
# Updating notice for the latest version (if you are on ViaVersion 5.9.x or above)
ViaVersion 5.9.0 did some changes to the packet registrations and Protocol API, you need to make sure your codes are being loaded after Via* platforms initiated.

For example

Like you do as [this](#main-class) do, after that you need delay the registration or replacement you have implemented.
```java
try {
    ViaMCP.create();

    // The login fix and the transaction fix are registered in the ViaMCP constructor, they are ready now.

    // In case you want a version slider like in the Minecraft options, you can use this code here, please choose one of those:

    ViaMCP.INSTANCE.initAsyncSlider(); // For top left aligned slider
    ViaMCP.INSTANCE.initAsyncSlider(x, y, width (min. 110), height (recommended 20)); // For custom position and size slider

    // here
    new Thread(() -> {
        try {
            Thread.sleep(1000); // Just make sure the viaversions are fully loaded, adjust it depend on your device.
        } catch (Throwable ignored) {}

        ViaMCP.INSTANCE.applyFix(); // Deprecated: it retries the login and transaction fix, nothing else.
    }).start();
} catch (Exception e) {
    e.printStackTrace();
}
```

Moreover, you have to update your registration code if you ever overrided packets which are *already registered* in Via* libraries:
```java
// Old
final Protocol1_17To1_16_4 protocol = Via.getManager().getProtocolManager().getProtocol(Protocol1_17To1_16_4.class);
protocol.registerClientbound(ClientboundPackets1_17.PING, ClientboundPackets1_16_2.CONTAINER_ACK, wrapper -> {}, true);
protocol.registerServerbound(ServerboundPackets1_16_2.CONTAINER_ACK, ServerboundPackets1_17.PONG, wrapper -> {}, true);

// New
final Protocol1_17To1_16_4 protocol = Via.getManager().getProtocolManager().getProtocol(Protocol1_17To1_16_4.class);
protocol.replaceClientbound(ClientboundPackets1_17.PING, wrapper -> {});
protocol.replaceServerbound(ServerboundPackets1_16_2.CONTAINER_ACK, wrapper -> {});
```
Otherwise, your registration code may be forcely overrided by ViaVersion itself or result in a failure (not working or crash).

# Updating notice for existing users (if you are new to ViaMCP, you can ignore this)
ViaVersion 4.10.0 did some changes to the ProtocolVersion API, you have to update your own code if you ever used the ViaLoadingBase class:
```java
// Old
ViaLoadingBase.getInstance().getTargetVersion().isOlderThan(ProtocolVersion.v1_8);
ViaLoadingBase.getInstance().getTargetVersion().isNewerThan(ProtocolVersion.v1_8);
ViaLoadingBase.getInstance().getTargetVersion().isNewerThanOrEqualTo(ProtocolVersion.v1_8);
ViaLoadingBase.getInstance().getTargetVersion().isOlderThanOrEqualTo(ProtocolVersion.v1_8);

ViaLoadingBase.getInstance().getTargetVersion().getIndex();

// New
ViaLoadingBase.getInstance().getTargetVersion().olderThan(ProtocolVersion.v1_8);
ViaLoadingBase.getInstance().getTargetVersion().newerThan(ProtocolVersion.v1_8);
ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_8);
ViaLoadingBase.getInstance().getTargetVersion().olderThanOrEqualTo(ProtocolVersion.v1_8);

ViaLoadingBase.PROTOCOLS.indexOf(ViaLoadingBase.getInstance().getTargetVersion());
```
In addition to that, the *ComparableProtocolVersion* class has been removed and it's methods have been moved to the *ProtocolVersion* class.

## Setup
Firstly, you will need to add the listed libraries into your dependencies in IntelliJ or Eclipse

Dependencies (Included inside ``libraries`` folder)
```
ViaVersion-[ver]-downgraded.jar > ViaVersion > https://github.com/ViaVersion/ViaVersion
ViaBackwards-[ver]-downgraded.jar > ViaBackwards > https://github.com/ViaVersion/ViaBackwards
ViaRewind-[ver]-downgraded.jar > ViaRewind > https://github.com/ViaVersion/ViaRewind
```

Secondly, you need to add code that allows you to actually use ViaMCP. Copy the ``v1.8.x`` folder, it is the only supported client version in this repository.

NOTE:
ViaVersion 5.0.0+ doesn't support Java 8 anymore, therefore when updating the libraries yourself, you need to download
the -Java8 jar files from the [ci server](https://ci.viaversion.com/) or generate them yourself using [this](https://github.com/ViaVersion/ViaForge/tree/legacy-1.8?tab=readme-ov-file#installation) tool.
*If you find the java source files lacking imports, fix it yourself.*

### Main-Class
Add this to the main class of your client (aka injection function)

```java
try {
    ViaMCP.create();
    
    // In case you want a version slider like in the Minecraft options, you can use this code here, please choose one of those:
          
    ViaMCP.INSTANCE.initAsyncSlider(); // For top left aligned slider
    ViaMCP.INSTANCE.initAsyncSlider(x, y, width (min. 110), height (recommended 20)); // For custom position and size slider
} catch (Exception e) {
    e.printStackTrace();
}
```

### NetworkManager
You will need to modify 2 methods inside NetworkManager.java

**1. Hook ViaVersion into the Netty Pipeline**

Find the method, that is ``func_181124_a``, ``createNetworkManagerAndConnect`` or contains ``(Bootstrap)((Bootstrap)((Bootstrap)(new Bootstrap()).group((EventLoopGroup)lazyloadbase.getValue())``

Find the vanilla network pipeline call:
```java
// 1.8.x client
p_initChannel_1_.pipeline().addLast((String)"timeout", (ChannelHandler)(new ReadTimeoutHandler(30))).addLast((String)"splitter", (ChannelHandler)(new MessageDeserializer2())).addLast((String)"decoder", (ChannelHandler)(new MessageDeserializer(EnumPacketDirection.CLIENTBOUND))).addLast((String)"prepender", (ChannelHandler)(new MessageSerializer2())).addLast((String)"encoder", (ChannelHandler)(new MessageSerializer(EnumPacketDirection.SERVERBOUND))).addLast((String)"packet_handler", (ChannelHandler)networkmanager);
```

After the vanilla network pipeline call, add the ViaMCP protocol pipeline hook:
```java
if (p_initChannel_1_ instanceof SocketChannel && ViaLoadingBase.getInstance().getTargetVersion().getVersion() != ViaMCP.NATIVE_VERSION) {
    final UserConnection user = new UserConnectionImpl(p_initChannel_1_, true);
    new ProtocolPipelineImpl(user);
    
    p_initChannel_1_.pipeline().addLast(new MCPVLBPipeline(user));
}
```

Your code should look like this afterwards (1.8.x for example), the vanilla network pipeline call should not be commented out and the ViaMCP protocol pipeline hook should be after the vanilla network pipeline call:
```java
p_initChannel_1_.pipeline().addLast((String)"timeout", (ChannelHandler)(new ReadTimeoutHandler(30))).addLast((String)"splitter", (ChannelHandler)(new MessageDeserializer2())).addLast((String)"decoder", (ChannelHandler)(new MessageDeserializer(EnumPacketDirection.CLIENTBOUND))).addLast((String)"prepender", (ChannelHandler)(new MessageSerializer2())).addLast((String)"encoder", (ChannelHandler)(new MessageSerializer(EnumPacketDirection.SERVERBOUND))).addLast((String)"packet_handler", (ChannelHandler)networkmanager);

if (p_initChannel_1_ instanceof SocketChannel && ViaLoadingBase.getInstance().getTargetVersion().getVersion() != ViaMCP.NATIVE_VERSION) {
    final UserConnection user = new UserConnectionImpl(p_initChannel_1_, true);
    new ProtocolPipelineImpl(user);
    
    p_initChannel_1_.pipeline().addLast(new MCPVLBPipeline(user));
}
```
###### Side note: If you want to send custom packets, you have to store the UserConnection instance in a variable for later, it's important that this variable is NOT STATIC since it's also used for pinging servers!

**2. Fix the compression in the NetworkManager#setCompressionTreshold function**

Simply call the following code at the end of the method in Minecraft:
```java
this.channel.pipeline().fireUserEventTriggered(new CompressionReorderEvent());
```

## Version Control
You will need to add a button to access the protocol switcher (or alternatively use the version slider under this section) <br>
In ``addSingleplayerMultiplayerButtons()`` function add (if in GuiMainMenu):
```java
this.buttonList.add(new GuiButton(69, 5, 5, 90, 20, "Version"));
```
In ``actionPerformed()`` function add:
```java
if (button.id == 69)
{
    this.mc.displayGuiScreen(new GuiProtocolSelector(this));
}
```
### Version Slider
You can also use a version slider to control ViaMCP versions
```java
this.buttonList.add(ViaMCP.INSTANCE.getAsyncVersionSlider());
```

## Clientside Fixes
All fixes below are plain static calls. There is no event system, no listener and no dependency on a client base: you call the method from the Minecraft method that is named in the section.

The class and method names are the 1.8.9 MCP ones (``Minecraft#clickMouse``, ``NetworkManager#sendPacket(Packet packetIn)`` and so on).

### Attack Order Fixes
**Class: Minecraft.java** <br>
**Function: clickMouse()** <br>

Replace ``this.thePlayer.swingItem();`` on the 1st line in the if-clause with:
```java
AttackOrder.sendConditionalSwing(this.objectMouseOver);
```
Replace ``this.playerController.attackEntity(this.thePlayer, this.objectMouseOver.entityHit);`` in the switch in case ``ENTITY`` with:
```java
AttackOrder.sendFixedAttack(this.thePlayer, this.objectMouseOver.entityHit);

```

An attack during an item use needs one more line. 1.8 keeps the item use open while it attacks, and 1.9+ has no attack during a use, so the server has to get the end of the use first:

**Class: Minecraft.java** <br>
**Function: clickMouse()** <br>
Add this as the 1st line of the method, before the swing:
```java
PacketFix.releaseUseItem(this.thePlayer);
```
Without it the server reads an attack and a swing while its use is still open. 1.9+ has no attack during a use, so the server drops the swing and the attack of that tick.

It also ends the use on the server, so the server does not keep a use open.

An attack that your own code builds never reaches ``clickMouse``. For those, put the release on the packet path instead, where every attack goes through:

**Class: NetworkManager.java** <br>
**Function: sendPacket(Packet)** <br>
Add this with the other fixes:
```java
if (AttackOrder.cancelAttackOutOfReach(packetIn)) return;
PacketFix.fixUseItemBeforeAttack(packetIn);
```
The attack is checked first, so a dropped attack does not end your block. This call covers the mouse, your own code and the raw packet, for an attack and for a swing, so the server never reads an attack or a swing during a use.

The release runs while the server use is open (``PacketFix.isServerUsingItem()``) or while the own use of the client is open (``isUsingItem()``). Both are needed: a use packet that your own code sends only opens the use on the server, so the own use of the client never opens there, and without the release every attack is an attack during a use and every swing is a swing during a use.

Two limits keep the release out of the wrong ticks. A use that the client started and then ended by itself (eaten food, shot bow) is cleared, so a later swing does not send a release into the next use. And a tick that already sent a block placement sends no release: 1.9+ does not accept a release in the same tick as a placement, so the server ignores it and the client sends the release in the next tick.

One limit: a 1.8 client only shows the sword block pose while its own item use is open. After the release the pose is gone, because 1.9+ has no sword block. If you want the pose for the look only, set it in your render code, not in the item use.

### Block State Timing Fix for 1.9+
1.8 computes the move first and sends the movement packet last. Code that runs in ``onUpdateWalkingPlayer`` sends the block use and the block release between these two steps. The server then reads that block state for a move that was computed without it: it predicts a 0.2 input for a full speed move, or a full input for a slowed move. The offset is near 0.2. A quick block and release makes one bad tick at the use and one at the release, so the server corrects the position on two ticks in a row. You see it in the air, where nothing hides the offset.

**Class: EntityPlayerSP.java** <br>
**Function: onUpdateWalkingPlayer()** <br>
Add the first call after ``PacketFix.sendPlayerInput();`` and the second call at the end of the method:
```java
PacketFix.startMovementTick();
// the vanilla body of the method, the PreMotion event and the movement packet included
PacketFix.finishMovementTick();
```

**Class: NetworkManager.java** <br>
**Function: sendPacket(Packet)** <br>
Add this as the 1st line of the method, before the other fixes:
```java
if (PacketFix.holdForMovement(packetIn)) return;
```

``startMovementTick`` opens the window of one tick and ``finishMovementTick`` closes it. In the window, ``holdForMovement`` holds the use packet (``C08`` with direction 255), the release packet (``C07`` with ``RELEASE_USE_ITEM``) and the attack or the swing that follows them. ``finishMovementTick`` sends the held packets right after the movement packet, in the same order, so the server reads the block state of a tick on the tick border that the move is computed on.

A 1.8 target and single player keep the vanilla order, the window stays closed there.

### Interact Cursor Fix for 1.9+
A 1.8 client hits the expanded hitbox, 0.1 on every side, so its interaction vector can reach 0.4 on the horizontal axes and go from -0.1 to 1.9 on the vertical axis. The server expands the hitbox only for clients below 1.9, so a client that reports 1.21.x has to send 0.3 or less on the horizontal axes and 0 to 1.8 on the vertical axis. A larger value is not valid for that version. This is what you see when you right click a player while you block.

**Class: PlayerControllerMP.java** <br>
**Function: isPlayerRightClickingOnEntity(EntityPlayer player, Entity entityIn, MovingObjectPosition movingObject)** <br>
Replace the ``Vec3 vec3 = new Vec3(...)`` line with:
```java
Vec3 vec3 = AttackOrder.interactVector(entityIn, movingObject);
```
The helper returns the vanilla vector for a 1.8 target and a clamped vector for a newer target, so the local ``interactAt`` stays correct.

### Attack Reach Fix for 1.9+
1.8 hits the expanded hitbox and its entity ray reaches 4.5, so it can send an attack 3.1 away. 1.9+ measures to the real hitbox and allows 3.0, so that attack is too far for the version the server sees. This is what you see on a boat or on a bot that moves on the server.

**Class: NetworkManager.java** <br>
**Function: sendPacket(Packet)** <br>
Add this with the other fixes:
```java
if (AttackOrder.cancelAttackOutOfReach(packetIn)) return;
```
``AttackOrder.isAttackTooFar(Entity)`` returns true when the target is more than 2.95 away from your eyes, for a target above 1.8. The attack packet is then dropped, because the server would reject it. Your client still swings, so the fight looks the same.

The order matters. For a 1.9+ target the attack has to come first and the swing after it. The server reads the swing as the end of the attack, so a swing before the attack leaves the attack open, and the next movement packet finds an open attack.

Every attack from your own code has to use the helper, not ``swingItem()`` then ``attackEntity()``:
```java
AttackOrder.sendFixedAttack(mc.thePlayer, target);
```

### Sword Block on 1.9+
A 1.8 client blocks a sword with an item use, and that use goes to the server. 1.9+ has no sword block: the server keeps a use open that does nothing, and every hit then needs a release. That use and its release do not match the rules of 1.9+, so the server rejects them.

Keep the block on the client only. The pose still shows, because the client still starts its own item use. The server never sees the use, so no release is needed.

**Class: NetworkManager.java** <br>
**Function: sendPacket(Packet)** <br>
Add this with the other fixes:
```java
if (PacketFix.isLocalSwordUse(packetIn)) return;
```

**Class: EntityPlayerSP.java** <br>
**Function: onLivingUpdate()** <br>
1.8 stops the sprint while an item use is open. With a client-only block the server has no use, so keep the sprint:
```java
return this.isUsingItem() && !PacketFix.isLocalSwordBlock(this);
```
Use that method in the sprint checks in place of ``this.isUsingItem()``.

A 1.8 target is unchanged: ``isLocalSwordUse`` returns false there.

### Swing Animation Fix for 1.9+
1.8 clients send ``C0APacketAnimation``, 1.9+ servers expect a ``SWING`` packet with a hand id.

**Class: NetworkManager.java** <br>
**Function: sendPacket(Packet)** <br>
Add this at the top of the method, after the item use release and the reach check, so the vanilla packet is dropped and the 1.9 packet is sent instead:
```java
PacketFix.fixUseItemBeforeAttack(packetIn); // must run before this line
if (PacketFix.replaceSwingAnimation(packetIn)) return;
```

If you would rather send it yourself, keep ``C0APacketAnimation`` for 1.8 only and call the helper in ``EntityPlayerSP#swingItem()`` (this is where the vanilla ``this.sendQueue.addToSendQueue(new C0APacketAnimation());`` is):
```java
if (ViaLoadingBase.getInstance().getTargetVersion().olderThanOrEqualTo(ProtocolVersion.v1_8)) {
    this.sendQueue.addToSendQueue(new C0APacketAnimation());
} else {
    PacketFix.send1_9Animation();
}
```

### Block Sound Fixes
**Block Placement**

Replace all code in ``onItemUse`` function in the ``ItemBlock`` class with:
```java
return FixedSoundEngine.onItemUse(this, stack, playerIn, worldIn, pos, side, hitX, hitY, hitZ);
```

**Block Breaking**

Replace all code in ``destroyBlock`` function in the ``World`` class with:
```java
return FixedSoundEngine.destroyBlock(this, pos, dropBlock);
```

### Drop Item Swing Fix for 1.13+
1.13+ servers no longer swing the hand when the client drops an item, so the arm animation stops.

**Class: NetworkManager.java** <br>
**Function: sendPacket(Packet)** <br>
Add this after the swing fix:
```java
if (PacketFix.isDropPacket(packetIn)) {
    PacketFix.sendSwingAnimation();
}
```

A drop reaches this hook from ``EntityPlayerSP#dropOneItem(boolean)`` (``C07PacketPlayerDigging.Action.DROP_ITEM`` and ``DROP_ALL_ITEMS``) or from a window click with mode 4.

### Block Placement Rotation Fix for 1.17 - 1.20.x
1.17 to 1.20 servers want a rotation reset after an item use. The client marks this use with the placement direction 255, which ``new C08PacketPlayerBlockPlacement(ItemStack)`` sets (for example when eating or shooting).

**Class: PlayerControllerMP.java** <br>
**Function: sendUseItem(EntityPlayer playerIn, World worldIn, ItemStack itemStackIn)** <br>
Replace the send line (``this.netClientHandler.addToSendQueue(new C08PacketPlayerBlockPlacement(playerIn.inventory.getCurrentItem()));``) with:
```java
C08PacketPlayerBlockPlacement placement = new C08PacketPlayerBlockPlacement(playerIn.inventory.getCurrentItem());

if (PacketFix.shouldResetRotation(placement)) {
    // Reset the server side rotation of your client here, for example with your rotation manager.
}

this.netClientHandler.addToSendQueue(placement);
```
``onPlayerRightClick(...)`` sends a real block face from 0 to 5, so that method does not need this fix.

### Player Action Fix for 1.17+
1.17 moved block digging to ``PLAYER_ACTION`` and 1.19 added a sequence id to it. This fix sends the correct packet form and keeps the sequence id.

**Class: NetworkManager.java** <br>
**Function: sendPacket(Packet)** <br>
Add this after the swing fix:
```java
if (packetIn instanceof C07PacketPlayerDigging && PacketFix.replacePlayerAction((C07PacketPlayerDigging) packetIn)) return;
```

If you prefer to send it directly in your controller, call ``PacketFix.replacePlayerAction(packet)`` there and use ``PacketFix.nextSequenceId()`` for your own packets.

### Inventory Click Fix for 1.19+
1.19+ servers want the container state id and an empty carried item in every window click. Without it the server ignores the click or kicks you.

**Class: NetworkManager.java** <br>
**Function: sendPacket(Packet)** <br>
Add this after the swing fix:
```java
if (packetIn instanceof C0EPacketClickWindow && PacketFix.replaceContainerClick((C0EPacketClickWindow) packetIn)) return;
```

The state id comes from the last container content packet of the server. Call ``PacketFix.setContainerStateId(stateId)`` from the place where your client reads that id. If your client does not track it, leave it at 0.

### Flying Packet Fix for 1.9+
1.9+ servers rubberband the player when a flying packet repeats a position and an on-ground state without moving.

**Class: EntityPlayerSP.java** <br>
**Function: onUpdateWalkingPlayer()** <br>
The packet without any movement comes from the last ``else`` branch. Replace it with:
```java
else
{
    C03PacketPlayer packet = new C03PacketPlayer(this.onGround);

    if (!PacketFix.isRedundantFlying(packet)) {
        this.sendQueue.addToSendQueue(packet);
    }
}
```

### Movement Packet Window Fix (1.9+)
A 1.9+ server counts the movement packets between two position packets. It accepts at most **19** of them. A 1.8 client sends 20, so it sends one packet more than the target version allows.

The limit is **20** packets for a 1.8 client and **19** for every newer client. A 1.8 client refreshes its position after 20 packets, but the server sees the target version, so it uses the 19 limit.

Send the position one packet earlier:

**Class: EntityPlayerSP.java** <br>
**Function: onUpdateWalkingPlayer()** <br>
Replace ``this.positionUpdateTicks >= 20`` with:
```java
this.positionUpdateTicks >= MovementFix.positionUpdateTicks()
```

The method returns 20 for a 1.8 target and for a player in a vehicle, and 19 for every newer target, so at most 19 packets sit between two positions.

A 1.8 client also drops every position that moved less than 0.03. The slow movement of a stop, of a start and of a hit is then never reported, so the server keeps the old position and the player jerks. Add the small movement check to the same line:
```java
boolean flag2 = d0 * d0 + d1 * d1 + d2 * d2 > 9.0E-4D || this.positionUpdateTicks >= MovementFix.positionUpdateTicks() || MovementFix.shouldReportPosition(d0, d1, d2);
```
``shouldReportPosition`` returns true when the position changed at all, for a target above 1.8. Other players then see the real movement instead of a body that floats and jerks, and the server has the true position of every tick.

What the target version already accepts, so you do not need a fix for it:

- One movement packet per tick. ViaBackwards 5.12.0+ sends the ``CLIENT_TICK_END`` packet by itself, so do not send your own.
- Teleport confirm order. ViaRewind 4.2.1 confirms 1.9 teleports in the right order, so do not send your own confirm packet.
- Sprint and sneak state are sent in the 1.21.2+ input packet. ViaBackwards builds that packet from the movement delta, not from your keys, so use the input fix below.
- Pitch range. The 1.8 client already clamps the pitch to -90 to 90, which is the valid range.
- The extra flying packet with the same on-ground state is fine, as long as you send one packet per tick.

#### Movement when the version is masked
The server moves the player with the rules of the version that **the server sees**. ViaMCP sends the target version in the handshake, so the server moves the player with 1.21.x physics while the client moves like 1.8. Every tick then has a small offset, and the server corrects the position:

- Small offset on every tick: the server starts to correct the position from an offset of about **0.1**.
- On-ground state: the server compares the on-ground state in the packet with its own. A jump or a landing that is off by one tick gives a larger offset and a larger correction.

The server also allows the **0.03** movement tolerance only to clients below 1.18.2. A masked client gets about **0.0002**.

So:

- Server accepts 1.8: select **1.8** as the target. The client sends its native handshake, the server uses 1.8 physics, and the offsets are gone.
- Server needs 1.9 - 1.17: pick the lowest version the server accepts. The 0.03 tolerance then hides the small differences.
- Server needs 1.18.2 or newer (for example Hypixel with 1.21.4): no packet fix removes the difference. The server uses 1.21.x physics, and a 1.8 client cannot move like that. The position correction stays.

``MovementFix.hasPredictionTolerance()`` returns true when the selected target still gets the 0.03 tolerance.

### Movement Rewrite for 1.9+ Targets
``MovementRewrite`` moves the player with the rules of the target version instead of the 1.8 rules. This removes the offsets that a prediction engine sees when a 1.8 client is simulated as a newer client.

> **Note:** The rewrite uses the prediction engine of **"A Simulation-based Anticheat"** as its base of reference. That engine simulates every tick of the target version, so it shows the exact offset of the 1.8 movement against the modern rules. Every value below was taken from that comparison, not from a guess. The reference covers the movement math only, and this project does not use it to bypass any check.

**Class: EntityLivingBase.java** <br>
**Function: onLivingUpdate()** <br>
Replace the three ``if (Math.abs(this.motionX) < 0.005D)`` checks (motionX, motionY, motionZ) with:
```java
MovementRewrite.cutMotion(this);
```
1.8 drops motion below 0.005. 1.9+ drops motion below 0.003 on each axis. 1.21.5+ drops the horizontal pair when its squared length is below 9.0E-6, and the vertical axis below 0.003. The rewrite uses the value of the target version.

1.8 does this cut at the start of the tick, before the move. 1.9+ does it at the end of the move. ``MovementRewrite.travel`` calls ``cutMotion`` at its end too, so the last step of a stop is not lost one tick early. Keep the call in ``onLivingUpdate`` as well; it does no harm after the end of the move.

**Class: EntityLivingBase.java** <br>
**Function: moveEntityWithHeading()** <br>
Put this at the top of the method:
```java
if (MovementRewrite.travel(this, strafe, forward)) {
    return;
}
// keep the vanilla 1.8 code for flying, riding and every other case
```
If your client has a rotation manager and a move fix, pass the yaw of the move too. The rewrite then moves with the yaw that the server sees, like your ``moveFlying`` does:
```java
if (MovementRewrite.travel(this, strafe, forward, this.movementYaw)) {
    return;
}
```
The overload without a yaw uses ``rotationYaw``. Only the own player is rewritten; a remote player and a bot move with the packets of the server.

The item use slow needs one more hook, or ``travel`` leaves the input as it is:

**Class: EntityPlayerSP.java** <br>
**Function: onLivingUpdate()** <br>
Inside the ``if (this.isUsingItem() && !this.isRiding())`` block, after the input is scaled, pass the multiplier that was applied (``1.0F`` when your own event cancelled the slow):
```java
MovementRewrite.noteItemUseSlow(multiplier);
```
``travel`` compares this value with the safe ``0.2``. When the value is different, your own code changed the slow and the input stays as your code set it. When the value is ``0.2``, the input goes to the ``0.2`` that the server predicts, or back to the full input when the release already went out. A sneaking use (``0.3`` of the keys with ``0.2`` of the item) is no longer left in between.

The rewrite does this:

- Input vector and yaw rotation in double precision. The 1.8 client uses float and a 1.0E-4 input threshold, the modern client uses double and 1.0E-7.
- 1.14+ acceleration: ``speed * (0.21600002 / slipperiness^3)`` instead of ``speed * (0.16277136 / (slipperiness * 0.91)^3)``. 26.2+ uses the plain speed when the slipperiness is 0.6 or lower.
- Air friction is ``0.91``, not ``slipperiness * 0.91``. The 1.8 code computes this again after the move, so check your copy if you edit it.
- Air speed stays ``0.02``, or ``0.026`` while sprinting (``jumpMovementFactor``).
- Same tick order as the modern client: input, move, then ``motionY = (motionY - 0.08) * 0.98`` and ``motionX/Z *= friction``.
- Water: slow down ``0.9`` while sprinting and ``0.8`` otherwise, swim speed ``0.02``, drag ``(slowDown, 0.8, slowDown)``, then the fluid gravity and the swim out of the fluid. 1.13+ adds the look push while sprinting in water.
- Lava: swim speed ``0.02``, drag ``(0.5, 0.8, 0.5)`` inside a lava block and ``0.5`` otherwise, ``motionY -= 0.08 / 4``, then the swim out of the fluid.
- Ladder: clamp to ``0.15``, no slide while sneaking, and the ``0.2`` boost after a move into a wall or with jump held.
- Item in use: 1.8 multiplies the input by 0.2, on the ground and in the air. ``travel`` brings the untouched 0.2 to the value that the server predicts: 0.2 while it thinks a use is open, and the full input when the release already went out (1.9+ has no sword block, so every release mode ends the use). That fixes a sneaking use, where the sneak 0.3 used to sit in between the two predictions. A multiplier other than 0.2 means that your own code set the input, so ``travel`` leaves it alone and your speed stays as it is.
- Item use without an own use of the client (a use packet that your own code sends): the server predicts 0.2, so ``travel`` scales the input to 0.2 as well.
- Diagonal move: 1.21.5+ scales the input to the unit square, not to the unit circle, so a diagonal keeps 0.707 on each axis.
- Walk animation: the last lines of the 1.8 method update ``prevLimbSwingAmount``, ``limbSwingAmount`` and ``limbSwing``. ``travel`` returns before them, so it does the same update itself. Without that line the legs do not move, the player looks like it floats, and the body jerks when the value changes again, for example on a hit.
- Fluid gravity: ``gravity / 16``, with the ``-0.003`` correction of the modern client.
- Swim out of a fluid: ``0.3`` up when the player swims against a wall.

The values above were checked against the 26.3 client jar (``LivingEntity#travelInAir``, ``#travelInWater``, ``#travelInLava``, ``#handleRelativeFrictionAndCalculateMovement``, ``#getFrictionInfluencedSpeed``, ``#getFluidFallingAdjustedMovement``, ``#jumpOutOfFluid``, ``#aiStep``, ``Entity#getInputVector`` and ``Player#travel``).

The rewrite does **not** cover elytra (1.8 has none), riding, flying, the movement attributes (``FRICTION_MODIFIER``, ``AIR_DRAG_MODIFIER``, ``GRAVITY``, ``WATER_MOVEMENT_EFFICIENCY``), powder snow and the collision code. The 1.8 collision code stays in use, so differences from the modern collision code (steps, edges, slabs) stay.

### Player Input Fix for 1.21.2+
1.21.2 moved the movement input to its own packet. ViaBackwards builds that packet from the last position delta, not from the keys, so it reports plain forward for strafes, backwards and diagonal moves. The server then reads the wrong input, so it moves the player with the wrong speed: a strafe, a backwards move and a diagonal move are all read as plain forward. A jump or a landing is then off, and a use is read as a full speed move.

**Class: EntityPlayerSP.java** <br>
**Function: onUpdateWalkingPlayer()** <br>
Add this at the top of the method, before the movement packets are queued:
```java
PacketFix.sendPlayerInput();
```

The flag bits are the 1.21.2 ones: ``0x01`` forward, ``0x02`` backward, ``0x04`` left, ``0x08`` right, ``0x10`` jump, ``0x20`` sneak, ``0x40`` sprint. The packet is sent only when the flags change, and it goes out before the movement packet of the same tick, so it is the input the server reads.

Call ``PacketFix.resetPlayerInput()`` when you leave a server, so the next server gets the input again.

### Transaction Fixes for 1.17+
The ``fixTransactions();`` call is already in the ``ViaMCP`` constructor now, so ViaVersion doesn't remap anything in transaction packets.
After that, you need to do some changes in the Game code:

**Class: S32PacketConfirmTransaction.java** <br>
**Function: readPacketData()** <br>

Replace the code with this method:
```java
public void readPacketData(PacketBuffer buf) throws IOException {
    if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_17)) {
        this.windowId = buf.readInt();
    } else {
        this.windowId = buf.readUnsignedByte();
        this.actionNumber = buf.readShort();
        this.field_148893_c = buf.readBoolean();
    }
}
```

**Class: C0FPacketConfirmTransaction.java** <br>
**Function: writePacketData()** <br>

Replace the code with this method:
```java
public void writePacketData(PacketBuffer buf) throws IOException {
    if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_17)) {
        buf.writeInt(this.windowId);
    } else {
        buf.writeByte(this.windowId);
        buf.writeShort(this.uid);
        buf.writeByte(this.accepted ? 1 : 0);
    }
}
```

Note: this code can be different depending on your mappings and game version, you just need to make sure
it only reads the window id and doesn't read the rest of the packet because we previously removed the 
ViaVersion handlers which would have handled the rest of the packet.

**Class: NetHandlerPlayClient.java** <br>
**Function: handleConfirmTransaction()** <br>
 
Add this code after the checkThreadAndEnqueue function call:
```java
if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_17)) {
    this.addToSendQueue(new C0FPacketConfirmTransaction(packetIn.getWindowId(), 0, false));
    return;
}
```
### SequenceId Fix for 1.19+
The sequence id is needed for the block, item and container packets of 1.19+. If you use ``PacketFix.replacePlayerAction`` and ``PacketFix.replaceContainerClick``, the sequence id is already handled there. If you send these packets yourself, add the code below to the class ``PlayerControllerMP``:
```java
private int sequenceId;

public int getSequenceId() {
    return ++this.sequenceId;
}
```
Then replace the packet code in the functions below:

**Function: clickBlock(BlockPos loc, EnumFacing face)** <br>
**Replace: C07/CPacketPlayerDigging packet on action START_DESTROY_BLOCK** <br>
```java
if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_19)) {
    PacketWrapper packet = PacketWrapper.create(ServerboundPackets1_19.PLAYER_ACTION, Via.getManager().getConnectionManager().getConnections().iterator().next());
    packet.write(Types.VAR_INT, C07PacketPlayerDigging.Action.START_DESTROY_BLOCK.ordinal());
    packet.write(Types.BLOCK_POSITION1_14, new BlockPosition(loc.getX(), loc.getY(), loc.getZ()));
    packet.write(Types.BYTE, (byte) face.getIndex());
    packet.write(Types.VAR_INT, this.getSequenceId());
    packet.sendToServer(Protocol1_19To1_18_2.class);
}
```

**Function: onPlayerDamageBlock(BlockPos posBlock, EnumFacing directionFacing)** <br>
**Replace: C07/CPacketPlayerDigging packet on action START_DESTROY_BLOCK** <br>
```java
if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_19)) {
    PacketWrapper packet = PacketWrapper.create(ServerboundPackets1_19.PLAYER_ACTION, Via.getManager().getConnectionManager().getConnections().iterator().next());
    packet.write(Types.VAR_INT, C07PacketPlayerDigging.Action.START_DESTROY_BLOCK.ordinal());
    packet.write(Types.BLOCK_POSITION1_14, new BlockPosition(posBlock.getX(), posBlock.getY(), posBlock.getZ()));
    packet.write(Types.BYTE, (byte) directionFacing.getIndex());
    packet.write(Types.VAR_INT, this.getSequenceId());
    packet.sendToServer(Protocol1_19To1_18_2.class);
}
```
**Replace: C07/CPacketPlayerDigging packet on action STOP_DESTROY_BLOCK** <br>
```java
if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_19)) {
    PacketWrapper packet = PacketWrapper.create(ServerboundPackets1_19.PLAYER_ACTION, Via.getManager().getConnectionManager().getConnections().iterator().next());
    packet.write(Types.VAR_INT, C07PacketPlayerDigging.Action.STOP_DESTROY_BLOCK.ordinal());
    packet.write(Types.BLOCK_POSITION1_14, new BlockPosition(posBlock.getX(), posBlock.getY(), posBlock.getZ()));
    packet.write(Types.BYTE, (byte) directionFacing.getIndex());
    packet.write(Types.VAR_INT, this.getSequenceId());
    packet.sendToServer(Protocol1_19To1_18_2.class);
}
```

**Function: onPlayerRightClick(EntityPlayerSP player, WorldClient worldIn, ItemStack heldStack, BlockPos hitPos, EnumFacing side, Vec3 hitVec)** <br>
**Replace: C08PacketPlayerBlockPlacement/CPacketPlayerBlockPlacement packet send code** <br>
```java
if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_19)) {
    PacketWrapper packet = PacketWrapper.create(ServerboundPackets1_19.USE_ITEM_ON, Via.getManager().getConnectionManager().getConnections().iterator().next());
    packet.write(Types.VAR_INT, 0);
    packet.write(Types.BLOCK_POSITION1_14, new BlockPosition(hitPos.getX(), hitPos.getY(), hitPos.getZ()));
    packet.write(Types.VAR_INT, side.ordinal());
    packet.write(Types.FLOAT, Float.valueOf(f)); // Change the arg according to your client code.
    packet.write(Types.FLOAT, Float.valueOf(f1));
    packet.write(Types.FLOAT, Float.valueOf(f2));
    packet.write(Types.BOOLEAN, false);
    packet.write(Types.VAR_INT, this.getSequenceId());
    packet.sendToServer(Protocol1_19To1_18_2.class);
}
```

**Function: sendUseItem(EntityPlayer playerIn, World worldIn, ItemStack itemStackIn)** <br>
**Replace: C08PacketPlayerBlockPlacement/CPacketPlayerBlockPlacement packet send code** <br>
```java
if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_19)) {
    PacketWrapper packet = PacketWrapper.create(ServerboundPackets1_19.USE_ITEM, Via.getManager().getConnectionManager().getConnections().iterator().next());
    packet.write(Types.VAR_INT, 0);
    packet.write(Types.VAR_INT, this.getSequenceId());
    packet.sendToServer(Protocol1_19To1_18_2.class);
}
```

### ~~Client Tick Fixes for 1.21.2+~~
> **Note:** This fix is no longer needed. ViaBackwards (5.12.0+) now sends the ``CLIENT_TICK_END`` packet automatically (see [``PlayerPacketsTickTask``](https://github.com/ViaVersion/ViaBackwards/blob/master/common/src/main/java/com/viaversion/viabackwards/protocol/v1_21_2to1_21/task/PlayerPacketsTickTask.java)), so the code below is kept for reference only and should not be applied.

Insert the code below in the end of function ``runTick()`` in the class ``Minecraft``:
```java
if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_21_2)) {
    UserConnection connection = Via.getManager().getConnectionManager().getConnections().iterator().next();
	PacketWrapper packet = PacketWrapper.create(ServerboundPackets1_21_2.CLIENT_TICK_END, null, connection);
	packet.sendToServer(Protocol1_21_2To1_21.class);
}
```

### New Attributes Fix for 26.2+
Since it's not allowed to share any minecraft source code, I have to make the *attributes* update independent from MCP.

**Please follow the steps below to apply the fix if you want :)**

``AIR_DRAG_MODIFIER``: The origin minecraft's air friction is **0.98**, check your ``LocalPlayer.java(for modern version)`` / ``EntityPlayerSP.java(for legacy version)``, ``LivingEntity.java(modern)`` / ``EntityLivingBase.java(legacy)``, ``Entity.java``,then replace all *0.98* to the new air friction.

``BOUNCINESS``: Find the code that makes player stop(delta movement is 0.0) when collided horizontally, it's most probably in ``LocalPlayer.java`` / ``EntityPlayerSP.java``, then rewrite the *Vec3 delta movement / motionXZ* which is 0.0 to the new attributes you got.

``FRICTION_MODIFIER``: Find the code that affects block friction, the origin minecraft's block friction is **0.91**, and it's most probably in ``LivingEntity.java`` / ``EntityLivingBase.java``, then replace them to the new attributes you got.

### Hypixel Join Fix
The ``fixHypixelLogin();`` call is already in the ``ViaMCP`` constructor now, so the login packet is correct before the server answers. Offline sessions get the offline UUID of their name, which Hypixel accepts.

The fix has these checks:

- If ``Protocol1_20_3To1_20_2`` is not loaded yet, nothing is registered and ``applyFix()`` tries again later. Both fixes register only once, so nothing is registered twice.
- If the connection, the session, the profile or the player name is missing, the vanilla packet is left alone. The fix never runs on a null value.
- The new ``HELLO`` packet is written completely before the vanilla packet is cancelled, and the send is in a try/catch. The login order stays the same, and a failure cannot leave a half sent login.

Then insert the code below in the head of ``runTick()`` function in the class ``Minecraft``:
```java
PacketWrapperImpl packet = null;
PacketWrapperImpl packetInfo = null;
int modelParts = 0;
// Hypixel only allow 1.21.4+ client to login.
if (ViaLoadingBase.getInstance().getTargetVersion().newerThanOrEqualTo(ProtocolVersion.v1_21_4)) {
	packet = (PacketWrapperImpl) PacketWrapper.create(ServerboundConfigurationPackets1_20_2.CUSTOM_PAYLOAD, ViaMCP.INSTANCE.user);
	packet.write(Types.STRING, "minecraft:brand");
	packet.write(Types.STRING, "vanilla");
	packet.sendToServer(Protocol1_20_3To1_20_2.class);
	                     
	packetInfo = (PacketWrapperImpl) PacketWrapper.create(ServerboundConfigurationPackets1_20_2.CLIENT_INFORMATION, ViaMCP.INSTANCE.user);
	packetInfo.write(Types.STRING, Minecraft.getMinecraft().gameSettings.language.toLowerCase());
	packetInfo.write(Types.BYTE, (byte) Minecraft.getMinecraft().gameSettings.renderDistanceChunks);
	packetInfo.write(Types.VAR_INT, Minecraft.getMinecraft().gameSettings.chatVisibility.ordinal());
	packetInfo.write(Types.BOOLEAN, Minecraft.getMinecraft().gameSettings.chatColours);
	                     
	for (EnumPlayerModelParts parts : Minecraft.getMinecraft().gameSettings.getModelParts()) {
	    modelParts |= parts.getPartMask();
	}
	                     
	packetInfo.write(Types.UNSIGNED_BYTE, (short) modelParts);
	packetInfo.write(Types.VAR_INT, 1);
	packetInfo.write(Types.BOOLEAN, true);
	packetInfo.write(Types.BOOLEAN, true);
	packetInfo.sendToServer(Protocol1_20_3To1_20_2.class);
}
```

### Other version dependent hook points
Some fixes of Rise are not code, only a version check in a Minecraft method. The source drop has the methods empty, so there is no code to copy. If you need them, use the newer than 1.8 check in these places:

- Mouse over / hitbox size for 1.9+: ``Minecraft#getMouseOver()``
- Ladder collision box for 1.9+: ``BlockLadder#getCollisionBoundingBox()``
- Minimum motion for 1.9+: ``EntityLivingBase#moveEntityWithHeading()``
- Movement speed potion friction for 1.17+: ``EntityLivingBase#moveEntityWithHeading()``. Skip the fix when the block below the player is ``Blocks.ice`` or ``Blocks.packed_ice``.

## Version Behaviour Checklist
Every item below comes from one thing: the server uses the rules of the target version and the client behaves like 1.8.

| 1.8 behaviour that differs | What the target version expects | Fix |
| --- | --- | --- |
| A stop, a start and a hit move less than 0.03, so the position is not sent | every position change is sent | ``MovementFix.shouldReportPosition`` in ``onUpdateWalkingPlayer`` |
| The input packet of 1.21.2+ is built from the position delta, not from the keys | the real keys | ``PacketFix.sendPlayerInput`` in ``onUpdateWalkingPlayer`` |
| The use stays open on the server while you attack | the use ends before the attack | ``PacketFix.releaseUseItem`` in ``clickMouse``, and ``MovementRewrite.travel`` for the speed |
| An attack or a swing during a use | no use is open during an attack or a swing | ``PacketFix.fixUseItemBeforeAttack`` in ``sendPacket`` |
| The swing comes before the attack, or no swing is sent | attack, then swing | ``AttackOrder.sendFixedAttack`` |
| Your code sends the use packet itself, so the release never runs | the use ends before the attack | ``PacketFix`` tracks the use on the packet path |
| 1.8 keeps the sprint one tick after a hit on a wall, for example a stair or a slab while you hold jump | no sprint in the tick after the hit | ``MovementRewrite.travel`` stops the sprint at the end of the move |
| 1.8 hits the expanded hitbox and its ray reaches 4.5, so it attacks up to 3.1 away | attack range of 3.0 to the real hitbox | ``AttackOrder.cancelAttackOutOfReach`` in ``sendPacket`` |
| The full input is sent while a use is open | input of 0.2 | ``MovementRewrite.travel`` scales it to 0.2 |
| Your code sends the use and the release after the move | the move of the tick uses the block state of that tick | ``PacketFix.startMovementTick``, ``PacketFix.holdForMovement`` and ``PacketFix.finishMovementTick`` |
| The interaction vector of the expanded 1.8 hitbox, up to 0.4 and -0.1 to 1.9 | 0.3 or less, and 0 to 1.8 | ``AttackOrder.interactVector`` in ``isPlayerRightClickingOnEntity`` |
| 20 movement packets between two positions | 19 or fewer | ``MovementFix.positionUpdateTicks`` |

If the difference stays, read the offset that the server reports. A value near 0.001 to 0.01 is a small math difference in ``MovementRewrite``. A value near 0.3 to 0.5 is one missing tick, so a packet order problem.

### Login Fixes for 26.4+
26.4 encrypts the login with X25519 and AES/CFB8. The ``cn.ghostkokoro.viafix`` classes and the ``SessionKeys26_4`` copy in this repository do that job.

**Class: NetworkManager.java** <br>
**Function: p_initChannel(Channel)** <br>
Add this line right above ``p_initChannel_1_.pipeline().addLast(new MCPVLBPipeline(user));``, after ``new ProtocolPipelineImpl(user);``:
```java
ViaMCP.INSTANCE.ensure264Providers();
```
The project classes must load before the ``SessionKeys26_4`` copy inside ``ViaVersion-*.jar``, or Java 8 fails with ``XDH KeyFactory not available``.

## Sending raw packets (e.g 1.9 interactions)
You can send raw packets with ViaMCP, you can use the following code to send raw packets:
```java
final PacketWrapper blockPlace = PacketWrapper.create(ServerboundPackets1_9.PLAYER_BLOCK_PLACEMENT, null); // Replace null with your stored UserConnection, see NetworkManager tutorial above
blockPlace.write(Type.POSITION1_8, new Position(0, 0, 0)); // Replace with the block position
blockPlace.write(Type.VAR_INT, 0); // Replace with the block face, see https://wiki.vg/index.php?title=Protocol&oldid=7617#Player_Digging
blockPlace.write(Type.VAR_INT, 0); // Replace with the hand, 0 for main hand, 1 for off hand
blockPlace.write(Type.UNSIGNED_BYTE, (short) 0); // The x pos of the crosshair, from 0 to 15 increasing from west to east
blockPlace.write(Type.UNSIGNED_BYTE, (short) 0); // The y pos of the crosshair, from 0 to 15 increasing from bottom to top
blockPlace.write(Type.UNSIGNED_BYTE, (short) 0); // The z pos of the crosshair, from 0 to 15 increasing from north to south

try {
    blockPlace.sendToServer(Protocol1_9To1_8.class); // Protocol class names are: server -> client version
} catch (Exception e) {
    // Packet sending failed
    throw new RuntimeException(e);
}
```

## Exporting Without JAR Files
This should fix most peoples issues with dependencies (usually NoClassDefFoundError or ClassNotFoundException)

- First export your client normally
- Open your client .jar file with an archive program (winrar or 7zip for example)
- Also open all libraries with the selected archive program (ViaVersion, ViaBackwards, ViaRewind and SnakeYaml)
- From ViaVersion, ViaBackwards and ViaRewind drag and drop ``assets``, ``com`` and ``us`` folders to your client .jar
- Then save and close, now your client should be working correctly ;)
