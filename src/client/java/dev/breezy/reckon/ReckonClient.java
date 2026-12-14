package dev.breezy.reckon;

import com.mojang.blaze3d.platform.InputConstants;
import dev.breezy.reckon.DamageCapture.CapturedDamage;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.lwjgl.glfw.GLFW;

/**
 * Client-only entry point. Watches players the client can already see, shows recent flags on the HUD,
 * and writes them to logs/reckon.log. Nothing is sent to the server and no player is acted on.
 */
public final class ReckonClient implements ClientModInitializer {
	private static final int HUD_WINDOW_TICKS = 300;
	private static final int HUD_MAX_ALERTS = 5;
	private static final int HUD_X = 6;
	private static final int HUD_Y = 6;

	private final Map<UUID, TrackedPlayer> tracked = new HashMap<>();
	private final CombatEngine combat = new CombatEngine();
	private final AlertCenter alerts = new AlertCenter();

	private KeyMapping toggleHudKey;
	private boolean hudVisible = true;
	private ClientLevel lastLevel;
	private long tick;

	@Override
	public void onInitializeClient() {
		toggleHudKey = KeyBindingHelper.registerKeyBinding(new KeyMapping(
				"key.reckon.toggle_hud",
				InputConstants.Type.KEYSYM,
				GLFW.GLFW_KEY_J,
				KeyMapping.Category.register(Identifier.fromNamespaceAndPath("reckon", "main"))));

		ClientTickEvents.END_CLIENT_TICK.register(this::onEndTick);
		HudElementRegistry.attachElementAfter(
				VanillaHudElements.CHAT,
				Identifier.fromNamespaceAndPath("reckon", "alerts"),
				this::renderHud);
	}

	private void onEndTick(Minecraft client) {
		while (toggleHudKey.consumeClick()) {
			hudVisible = !hudVisible;
		}

		ClientLevel level = client.level;
		Player localPlayer = client.player;
		if (level == null || localPlayer == null) {
			if (lastLevel != null) {
				resetWorldState();
				lastLevel = null;
			}
			return;
		}

		if (level != lastLevel) {
			resetWorldState();
			lastLevel = level;
		}

		tick++;
		DamageCapture.setTick(tick);

		Set<UUID> present = new HashSet<>();
		for (AbstractClientPlayer player : level.players()) {
			present.add(player.getUUID());
			trackPlayer(player, level);
		}
		if (present.add(localPlayer.getUUID())) {
			trackPlayer(localPlayer, level);
		}
		tracked.keySet().removeIf(id -> !present.contains(id));

		List<CapturedDamage> damageEvents = DamageCapture.drain();
		if (!damageEvents.isEmpty()) {
			processDamage(level, damageEvents);
		}
	}

	private void trackPlayer(Player player, ClientLevel level) {
		UUID playerId = player.getUUID();
		TrackedPlayer state = tracked.computeIfAbsent(playerId, id -> new TrackedPlayer());

		if (state.hasLastSample && tick - state.lastTick == 1
				&& SampleFactory.movedTooFar(player.getX() - state.lastX, player.getY() - state.lastY, player.getZ() - state.lastZ)) {
			state.engine.reset();
		}

		state.hasLastSample = true;
		state.lastTick = tick;
		state.lastX = player.getX();
		state.lastY = player.getY();
		state.lastZ = player.getZ();

		MovementSample sample = SampleFactory.sample(player, level, tick);
		for (Finding finding : state.engine.add(sample)) {
			publish(player, finding);
		}
	}

	private void processDamage(ClientLevel level, List<CapturedDamage> events) {
		for (CapturedDamage event : events) {
			ClientboundDamageEventPacket packet = event.packet();
			int attackerId = packet.sourceCauseId();
			if (attackerId < 0 || attackerId != packet.sourceDirectId()) {
				continue;
			}

			String damageType = packet.sourceType().unwrapKey()
					.map(key -> key.identifier().getPath())
					.orElse("");
			if (SampleFactory.isSpearDamageType(damageType)) {
				continue;
			}

			Entity attackerEntity = level.getEntity(attackerId);
			Entity victimEntity = level.getEntity(packet.entityId());
			if (attackerEntity == victimEntity || !(attackerEntity instanceof Player attacker)
					|| !(victimEntity instanceof LivingEntity victim)) {
				continue;
			}
			if (attacker.isRemoved() || attacker.isSpectator() || victim.isRemoved() || SampleFactory.isHoldingSpear(attacker)) {
				continue;
			}

			double distance = Math.sqrt(victim.getBoundingBox().distanceToSqr(attacker.getEyePosition()));
			if (!Double.isFinite(distance)) {
				continue;
			}

			List<Finding> findings = combat.onHit(event.tick(), attackerId, packet.entityId(), distance);
			for (Finding finding : findings) {
				publish(attacker, finding);
			}
		}
	}

	private void publish(Player player, Finding finding) {
		String dimension = lastLevel == null ? "unknown" : lastLevel.dimension().identifier().toString();
		alerts.add(new Alert(tick, player.getUUID(), player.getPlainTextName(), finding.check(), finding.detail(),
				player.getX(), player.getY(), player.getZ(), dimension));
	}

	private void resetWorldState() {
		tracked.clear();
		combat.reset();
		alerts.clear();
		DamageCapture.clear();
		tick = 0;
		DamageCapture.setTick(0);
	}

	private void renderHud(GuiGraphics graphics, DeltaTracker deltaTracker) {
		if (!hudVisible) {
			return;
		}

		Minecraft client = Minecraft.getInstance();
		if (client == null || client.player == null || client.level == null) {
			return;
		}

		Font font = client.font;
		List<Alert> visible = alerts.visible(tick, HUD_WINDOW_TICKS, HUD_MAX_ALERTS);
		if (visible.isEmpty()) {
			String status = "Reckon - watching " + tracked.size() + (tracked.size() == 1 ? " player" : " players");
			graphics.drawString(font, status, HUD_X, HUD_Y, 0xFFB0B0B0, true);
			return;
		}

		graphics.drawString(font, "Reckon", HUD_X, HUD_Y, 0xFFFFFFFF, true);
		int y = HUD_Y + 11;
		for (Alert alert : visible) {
			String line = (alert.check().experimental() ? "[EXP] " : "[!] ") + alert.playerName()
					+ " | " + alert.check().label() + " | " + alert.detail();
			int color = alert.check().experimental() ? 0xFFFFAA00 : 0xFFFFFF55;
			graphics.drawString(font, line, HUD_X, y, color, true);
			y += 10;
		}
	}

	private static final class TrackedPlayer {
		private final MovementEngine engine = new MovementEngine();
		private boolean hasLastSample;
		private long lastTick;
		private double lastX;
		private double lastY;
		private double lastZ;
	}
}
