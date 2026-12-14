package dev.breezy.reckon;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Conservative movement checks over one player's recent tick history.
 * Every check needs a sustained pattern before it reports, and none of them take action against a player.
 */
public final class MovementEngine {
	public static final int SPEED_WINDOW_TICKS = 20;
	public static final int SPEED_GRACE_TICKS = 20;
	public static final double SPEED_BASE_BPS = 9.0;
	public static final int HOVER_TICKS = 40;
	public static final int HOVER_LEVEL_WINDOW = 20;
	public static final double HOVER_MAX_DRIFT = 0.08;
	public static final int WATER_TICKS = 30;
	public static final int WATER_WINDOW_TICKS = 20;
	public static final double WATER_MIN_BPS = 4.0;
	public static final int WATER_LEVEL_WINDOW = 15;
	public static final double WATER_MAX_DRIFT = 0.25;
	public static final int CLIP_TICKS = 10;
	public static final int FLAG_COOLDOWN_TICKS = 100;

	private final ArrayDeque<MovementSample> history = new ArrayDeque<>();
	private final Map<CheckType, Long> cooldownUntil = new EnumMap<>(CheckType.class);

	private long lastTick = Long.MIN_VALUE;
	private int speedEligibleTicks;
	private int hoverTicks;
	private int waterTicks;
	private int clipTicks;

	public void reset() {
		history.clear();
		cooldownUntil.clear();
		lastTick = Long.MIN_VALUE;
		speedEligibleTicks = 0;
		hoverTicks = 0;
		waterTicks = 0;
		clipTicks = 0;
	}

	public List<Finding> add(MovementSample sample) {
		if (lastTick != Long.MIN_VALUE && sample.tick() != lastTick + 1) {
			reset();
		}

		lastTick = sample.tick();
		history.addLast(sample);
		while (history.size() > SPEED_WINDOW_TICKS + 1) {
			history.removeFirst();
		}

		List<Finding> findings = new ArrayList<>(2);
		checkSpeed(sample, findings);
		checkHover(sample, findings);
		checkWaterWalk(sample, findings);
		checkClip(sample, findings);
		return findings;
	}

	private void checkSpeed(MovementSample sample, List<Finding> findings) {
		// Grace after an exempt state keeps riptide, elytra landings, ice and knockback out of the window.
		speedEligibleTicks = sample.speedEligible() ? speedEligibleTicks + 1 : 0;
		if (speedEligibleTicks < SPEED_WINDOW_TICKS + SPEED_GRACE_TICKS || history.size() != SPEED_WINDOW_TICKS + 1) {
			return;
		}

		MovementSample first = history.peekFirst();
		if (first.tick() != sample.tick() - SPEED_WINDOW_TICKS) {
			return;
		}

		double minimumLimit = Double.MAX_VALUE;
		for (MovementSample entry : history) {
			if (!entry.speedEligible()) {
				return;
			}
			minimumLimit = Math.min(minimumLimit, entry.speedLimit());
		}

		double blocksPerSecond = horizontalSpeed(first, sample);
		if (blocksPerSecond > minimumLimit) {
			report(findings, CheckType.SPEED, sample.tick(), blocksPerSecond, minimumLimit,
					String.format(Locale.ROOT, "speed %.1f b/s (limit %.1f)", blocksPerSecond, minimumLimit));
		}
	}

	private void checkHover(MovementSample sample, List<Finding> findings) {
		hoverTicks = sample.hoverEligible() ? hoverTicks + 1 : 0;
		if (hoverTicks >= HOVER_TICKS && verticalRange(sample.tick(), HOVER_LEVEL_WINDOW) <= HOVER_MAX_DRIFT) {
			double seconds = hoverTicks / 20.0;
			report(findings, CheckType.HOVER, sample.tick(), seconds, HOVER_TICKS / 20.0,
					String.format(Locale.ROOT, "hovering unsupported for %.1fs", seconds));
		}
	}

	private void checkWaterWalk(MovementSample sample, List<Finding> findings) {
		waterTicks = sample.waterWalkEligible() ? waterTicks + 1 : 0;
		if (waterTicks < WATER_TICKS || history.size() != WATER_WINDOW_TICKS + 1) {
			return;
		}

		MovementSample first = history.peekFirst();
		if (first.tick() != sample.tick() - WATER_WINDOW_TICKS) {
			return;
		}
		for (MovementSample entry : history) {
			if (!entry.waterWalkEligible()) {
				return;
			}
		}

		double blocksPerSecond = horizontalSpeed(first, sample);
		if (blocksPerSecond > WATER_MIN_BPS && verticalRange(sample.tick(), WATER_LEVEL_WINDOW) <= WATER_MAX_DRIFT) {
			double seconds = waterTicks / 20.0;
			report(findings, CheckType.WATER_WALK, sample.tick(), blocksPerSecond, WATER_MIN_BPS,
					String.format(Locale.ROOT, "walking on water for %.1fs (%.1f b/s)", seconds, blocksPerSecond));
		}
	}

	private static double horizontalSpeed(MovementSample first, MovementSample last) {
		double seconds = (last.tick() - first.tick()) / 20.0;
		return Math.hypot(last.x() - first.x(), last.z() - first.z()) / seconds;
	}

	private void checkClip(MovementSample sample, List<Finding> findings) {
		clipTicks = sample.clipEligible() ? clipTicks + 1 : 0;
		if (clipTicks >= CLIP_TICKS) {
			double seconds = clipTicks / 20.0;
			report(findings, CheckType.CLIP, sample.tick(), seconds, CLIP_TICKS / 20.0,
					String.format(Locale.ROOT, "inside solid blocks for %.1fs", seconds));
		}
	}

	private double verticalRange(long currentTick, int windowTicks) {
		double minY = Double.POSITIVE_INFINITY;
		double maxY = Double.NEGATIVE_INFINITY;
		int count = 0;
		for (MovementSample entry : history) {
			if (entry.tick() > currentTick - windowTicks) {
				minY = Math.min(minY, entry.y());
				maxY = Math.max(maxY, entry.y());
				count++;
			}
		}
		return count == windowTicks ? maxY - minY : Double.POSITIVE_INFINITY;
	}

	private void report(List<Finding> findings, CheckType check, long tick, double observed, double threshold, String detail) {
		if (tick < cooldownUntil.getOrDefault(check, Long.MIN_VALUE)) {
			return;
		}
		findings.add(new Finding(check, observed, threshold, detail));
		cooldownUntil.put(check, tick + FLAG_COOLDOWN_TICKS);
	}
}
