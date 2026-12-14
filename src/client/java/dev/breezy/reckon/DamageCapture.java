package dev.breezy.reckon;

import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;

/**
 * Receives vanilla damage events on the network thread and hands them to the client tick.
 * The packet is not sent by the server for every damage source, so combat findings stay experimental.
 */
public final class DamageCapture {
	private static final Queue<CapturedDamage> QUEUE = new ConcurrentLinkedQueue<>();
	private static volatile long currentTick;

	private DamageCapture() {
	}

	public static void setTick(long tick) {
		currentTick = tick;
	}

	public static void capture(ClientboundDamageEventPacket packet) {
		QUEUE.add(new CapturedDamage(currentTick, packet));
	}

	public static List<CapturedDamage> drain() {
		List<CapturedDamage> drained = new ArrayList<>();
		CapturedDamage captured;
		while ((captured = QUEUE.poll()) != null) {
			drained.add(captured);
		}
		return drained;
	}

	public static void clear() {
		QUEUE.clear();
	}

	public record CapturedDamage(long tick, ClientboundDamageEventPacket packet) {
	}
}
