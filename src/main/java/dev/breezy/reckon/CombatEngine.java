package dev.breezy.reckon;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Experimental combat proxies fed by vanilla damage events. It only sees attacks the server chose to broadcast.
 * Reach catches blatant range; multi-target catches bursts where at least one victim is beyond vanilla sweep range.
 */
public final class CombatEngine {
	public static final double REACH_LIMIT = 5.0;
	public static final double SWEEP_RADIUS = 4.0;
	public static final int MULTI_WINDOW_TICKS = 5;
	public static final int FLAG_COOLDOWN_TICKS = 100;

	private final Map<Integer, AttackerState> attackers = new HashMap<>();

	public void reset() {
		attackers.clear();
	}

	public List<Finding> onHit(long tick, int attackerId, int victimId, double distance) {
		if (attackerId < 0 || victimId < 0 || attackerId == victimId || !Double.isFinite(distance) || distance < 0.0) {
			return List.of();
		}

		AttackerState state = attackers.computeIfAbsent(attackerId, id -> new AttackerState());
		state.hits.addLast(new Hit(tick, victimId, distance));
		while (!state.hits.isEmpty() && state.hits.peekFirst().tick() < tick - MULTI_WINDOW_TICKS) {
			state.hits.removeFirst();
		}

		List<Finding> findings = new ArrayList<>(2);
		if (distance > REACH_LIMIT) {
			report(findings, state, CheckType.REACH, tick, distance, REACH_LIMIT,
					String.format(Locale.ROOT, "reach %.1f blocks (limit %.1f)", distance, REACH_LIMIT));
		}

		Set<Integer> victims = new HashSet<>();
		boolean hasFarVictim = false;
		long oldestTick = tick;
		for (Hit hit : state.hits) {
			if (hit.tick() < tick - MULTI_WINDOW_TICKS) {
				continue;
			}
			victims.add(hit.victimId());
			hasFarVictim |= hit.distance() > SWEEP_RADIUS;
			oldestTick = Math.min(oldestTick, hit.tick());
		}

		if (victims.size() >= 2 && hasFarVictim) {
			report(findings, state, CheckType.MULTI_TARGET, tick, victims.size(), 2.0,
					String.format(Locale.ROOT, "%d targets in %.2fs (sweep range %.1f)", victims.size(),
							(tick - oldestTick) / 20.0, SWEEP_RADIUS));
		}

		return findings;
	}

	private static void report(List<Finding> findings, AttackerState state, CheckType check, long tick,
			double observed, double threshold, String detail) {
		if (tick < state.cooldownUntil.getOrDefault(check, Long.MIN_VALUE)) {
			return;
		}
		findings.add(new Finding(check, observed, threshold, detail));
		state.cooldownUntil.put(check, tick + FLAG_COOLDOWN_TICKS);
	}

	private record Hit(long tick, int victimId, double distance) {
	}

	private static final class AttackerState {
		private final ArrayDeque<Hit> hits = new ArrayDeque<>();
		private final Map<CheckType, Long> cooldownUntil = new EnumMap<>(CheckType.class);
	}
}
