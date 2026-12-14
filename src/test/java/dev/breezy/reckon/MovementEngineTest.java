package dev.breezy.reckon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class MovementEngineTest {
	private static MovementSample sample(long tick, double x, double y, double z,
			boolean speedEligible, double speedLimit,
			boolean hoverEligible, boolean waterWalkEligible, boolean clipEligible) {
		return new MovementSample(tick, x, y, z, speedEligible, speedLimit, hoverEligible, waterWalkEligible, clipEligible);
	}

	private static MovementSample normal(long tick, double x) {
		return sample(tick, x, 64.0, 0.0, true, MovementEngine.SPEED_BASE_BPS, false, false, false);
	}

	private static MovementSample hover(long tick, double x, double y) {
		return sample(tick, x, y, 0.0, false, MovementEngine.SPEED_BASE_BPS, true, false, false);
	}

	private static MovementSample water(long tick, double x, double y) {
		return sample(tick, x, y, 0.0, false, MovementEngine.SPEED_BASE_BPS, false, true, false);
	}

	private static MovementSample clip(long tick, boolean inside) {
		return sample(tick, 0.0, 64.0, 0.0, false, MovementEngine.SPEED_BASE_BPS, false, false, inside);
	}

	private static List<Finding> ofType(List<Finding> findings, CheckType type) {
		return findings.stream().filter(finding -> finding.check() == type).toList();
	}

	@Test
	void normalSprintAndSprintJumpingDoNotFlag() {
		MovementEngine engine = new MovementEngine();
		List<Finding> findings = new ArrayList<>();

		for (int tick = 0; tick < 80; tick++) {
			findings.addAll(engine.add(normal(tick, tick * 0.28)));
		}
		for (int tick = 80; tick < 160; tick++) {
			findings.addAll(engine.add(normal(tick, 80 * 0.28 + (tick - 80) * 0.355)));
		}

		assertTrue(findings.isEmpty(), () -> "unexpected findings: " + findings);
	}

	@Test
	void sustainedSpeedFlagsAndHonorsCooldown() {
		MovementEngine engine = new MovementEngine();
		List<Long> flagTicks = new ArrayList<>();
		List<Finding> found = new ArrayList<>();

		for (int tick = 0; tick <= 150; tick++) {
			for (Finding finding : engine.add(normal(tick, tick * 0.6))) {
				if (finding.check() == CheckType.SPEED) {
					flagTicks.add((long) tick);
					found.add(finding);
				}
			}
		}

		assertEquals(List.of(39L, 139L), flagTicks);
		assertEquals(12.0, found.getFirst().observed(), 0.0001);
		assertEquals(9.0, found.getFirst().threshold(), 0.0001);
		assertTrue(found.getFirst().detail().contains("12.0 b/s"));
	}

	@Test
	void oneIneligibleSampleSuppressesTheWholeSpeedWindow() {
		MovementEngine engine = new MovementEngine();
		List<Long> flagTicks = new ArrayList<>();

		for (int tick = 0; tick <= 61; tick++) {
			MovementSample entry = tick == 20
					? sample(tick, tick * 0.6, 64.0, 0.0, false, 9.0, false, false, false)
					: normal(tick, tick * 0.6);
			for (Finding finding : engine.add(entry)) {
				if (finding.check() == CheckType.SPEED) {
					flagTicks.add((long) tick);
				}
			}
		}

		assertEquals(List.of(60L), flagTicks);
	}

	@Test
	void speedUsesTheStrictestLimitInTheWindow() {
		MovementEngine engine = new MovementEngine();
		List<Finding> findings = new ArrayList<>();

		for (int tick = 0; tick <= 39; tick++) {
			findings.addAll(engine.add(sample(tick, tick * 0.6, 64.0, 0.0, true, 12.6, false, false, false)));
		}
		assertTrue(findings.isEmpty());

		findings.addAll(engine.add(sample(40, 40 * 0.6, 64.0, 0.0, true, 9.0, false, false, false)));
		assertEquals(1, ofType(findings, CheckType.SPEED).size());
	}

	@Test
	void tickGapResetsHistoryAndCooldown() {
		MovementEngine engine = new MovementEngine();
		List<Long> flagTicks = new ArrayList<>();

		for (int tick = 0; tick <= 40; tick++) {
			collect(engine.add(normal(tick, tick * 0.6)), CheckType.SPEED, tick, flagTicks);
		}
		assertEquals(List.of(39L), flagTicks);

		collect(engine.add(normal(42, 42 * 0.6)), CheckType.SPEED, 42, flagTicks);
		assertEquals(List.of(39L), flagTicks);

		for (int tick = 43; tick <= 81; tick++) {
			collect(engine.add(normal(tick, tick * 0.6)), CheckType.SPEED, tick, flagTicks);
		}
		assertEquals(List.of(39L, 81L), flagTicks);
	}

	@Test
	void hoverNeedsFortyConsecutiveUnsupportedTicks() {
		MovementEngine engine = new MovementEngine();
		List<Finding> findings = new ArrayList<>();

		for (int tick = 0; tick < 39; tick++) {
			findings.addAll(engine.add(hover(tick, tick * 0.1, 80.0)));
		}
		assertTrue(ofType(findings, CheckType.HOVER).isEmpty());

		findings.addAll(engine.add(hover(39, 3.9, 80.0)));
		List<Finding> hover = ofType(findings, CheckType.HOVER);
		assertEquals(1, hover.size());
		assertEquals(2.0, hover.getFirst().observed(), 0.0001);
		assertTrue(hover.getFirst().detail().contains("2.0s"));
	}

	@Test
	void hoverResetsOnSupportAndIgnoresVerticalDrift() {
		MovementEngine engine = new MovementEngine();
		List<Finding> findings = new ArrayList<>();

		for (int tick = 0; tick < 39; tick++) {
			findings.addAll(engine.add(hover(tick, tick * 0.1, 80.0)));
		}
		findings.addAll(engine.add(normal(39, 3.9)));
		for (int tick = 40; tick < 79; tick++) {
			findings.addAll(engine.add(hover(tick, tick * 0.1, 80.0)));
		}
		assertTrue(ofType(findings, CheckType.HOVER).isEmpty());
		findings.addAll(engine.add(hover(79, 7.9, 80.0)));
		assertEquals(1, ofType(findings, CheckType.HOVER).size());

		MovementEngine drifting = new MovementEngine();
		for (int tick = 0; tick < 60; tick++) {
			drifting.add(hover(tick, 0.0, 80.0 + tick * 0.01));
		}
		List<Finding> driftFindings = new ArrayList<>();
		for (int tick = 60; tick < 70; tick++) {
			driftFindings.addAll(drifting.add(hover(tick, 0.0, 80.0 + tick * 0.01)));
		}
		assertTrue(ofType(driftFindings, CheckType.HOVER).isEmpty());
	}

	@Test
	void jesusNeedsMovementAndStableFeet() {
		MovementEngine engine = new MovementEngine();
		List<Finding> findings = new ArrayList<>();

		for (int tick = 0; tick < 29; tick++) {
			findings.addAll(engine.add(water(tick, tick * 0.25, 63.0)));
		}
		assertTrue(ofType(findings, CheckType.WATER_WALK).isEmpty());
		findings.addAll(engine.add(water(29, 29 * 0.25, 63.0)));
		List<Finding> jesus = ofType(findings, CheckType.WATER_WALK);
		assertEquals(1, jesus.size());
		assertEquals(5.0, jesus.getFirst().observed(), 0.0001);
		assertEquals(MovementEngine.WATER_MIN_BPS, jesus.getFirst().threshold(), 0.0001);
		assertTrue(jesus.getFirst().detail().contains("1.5s"));
		assertTrue(jesus.getFirst().detail().contains("5.0 b/s"));

		MovementEngine still = new MovementEngine();
		for (int tick = 0; tick < 50; tick++) {
			assertTrue(ofType(still.add(water(tick, 0.0, 63.0)), CheckType.WATER_WALK).isEmpty());
		}

		MovementEngine slow = new MovementEngine();
		for (int tick = 0; tick < 80; tick++) {
			assertTrue(ofType(slow.add(water(tick, tick * 0.15, 63.0)), CheckType.WATER_WALK).isEmpty());
		}

		MovementEngine bobbing = new MovementEngine();
		for (int tick = 0; tick < 50; tick++) {
			assertTrue(ofType(bobbing.add(water(tick, tick * 0.25, 63.0 + tick * 0.03)), CheckType.WATER_WALK).isEmpty());
		}
	}

	@Test
	void clipNeedsTenConsecutiveTicks() {
		MovementEngine engine = new MovementEngine();
		List<Finding> findings = new ArrayList<>();

		for (int tick = 0; tick < 9; tick++) {
			findings.addAll(engine.add(clip(tick, true)));
		}
		assertTrue(ofType(findings, CheckType.CLIP).isEmpty());
		findings.addAll(engine.add(clip(9, true)));
		assertEquals(1, ofType(findings, CheckType.CLIP).size());
		assertEquals(0.5, ofType(findings, CheckType.CLIP).getFirst().observed(), 0.0001);

		MovementEngine interrupted = new MovementEngine();
		List<Finding> second = new ArrayList<>();
		for (int tick = 0; tick < 9; tick++) {
			second.addAll(interrupted.add(clip(tick, true)));
		}
		second.addAll(interrupted.add(clip(9, false)));
		for (int tick = 10; tick < 19; tick++) {
			second.addAll(interrupted.add(clip(tick, true)));
		}
		assertTrue(ofType(second, CheckType.CLIP).isEmpty());
		second.addAll(interrupted.add(clip(19, true)));
		assertEquals(1, ofType(second, CheckType.CLIP).size());
	}

	@Test
	void resetClearsCounters() {
		MovementEngine engine = new MovementEngine();
		for (int tick = 0; tick < 39; tick++) {
			engine.add(hover(tick, 0.0, 80.0));
		}
		engine.reset();
		List<Finding> findings = new ArrayList<>();
		for (int tick = 0; tick < 39; tick++) {
			findings.addAll(engine.add(hover(tick, 0.0, 80.0)));
		}
		assertFalse(findings.stream().anyMatch(finding -> finding.check() == CheckType.HOVER));
	}

	private static void collect(List<Finding> findings, CheckType type, long tick, List<Long> flagTicks) {
		for (Finding finding : findings) {
			if (finding.check() == type) {
				flagTicks.add(tick);
			}
		}
	}
}
