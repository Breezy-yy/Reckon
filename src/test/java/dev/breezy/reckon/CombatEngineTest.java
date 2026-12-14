package dev.breezy.reckon;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class CombatEngineTest {
	private static List<Finding> ofType(List<Finding> findings, CheckType type) {
		return findings.stream().filter(finding -> finding.check() == type).toList();
	}

	@Test
	void blatantReachFlags() {
		CombatEngine engine = new CombatEngine();
		List<Finding> findings = engine.onHit(0, 1, 2, 6.2);

		assertEquals(1, findings.size());
		Finding finding = findings.getFirst();
		assertEquals(CheckType.REACH, finding.check());
		assertEquals(6.2, finding.observed(), 0.0001);
		assertEquals(CombatEngine.REACH_LIMIT, finding.threshold(), 0.0001);
		assertTrue(finding.detail().contains("6.2 blocks"));
	}

	@Test
	void reachWithinLimitAndAtBoundaryIsIgnored() {
		CombatEngine engine = new CombatEngine();
		assertTrue(engine.onHit(0, 1, 2, 3.0).isEmpty());
		assertTrue(engine.onHit(10, 2, 3, 4.99).isEmpty());
		assertTrue(engine.onHit(20, 3, 4, CombatEngine.REACH_LIMIT).isEmpty());
		assertEquals(1, ofType(engine.onHit(30, 4, 5, 5.01), CheckType.REACH).size());
	}

	@Test
	void reachCooldownIsPerAttacker() {
		CombatEngine engine = new CombatEngine();
		List<Long> flagTicks = new ArrayList<>();

		for (int tick = 0; tick <= 130; tick++) {
			flagTicks.addAll(flaggedTicks(engine.onHit(tick, 1, 2, 6.0), CheckType.REACH, tick));
		}
		assertEquals(List.of(0L, 100L), flagTicks);

		assertEquals(1, ofType(engine.onHit(1, 9, 2, 6.0), CheckType.REACH).size());
	}

	@Test
	void closeMultiHitsAreTreatedAsSweep() {
		CombatEngine engine = new CombatEngine();
		List<Finding> findings = new ArrayList<>();
		findings.addAll(engine.onHit(5, 1, 2, 2.0));
		findings.addAll(engine.onHit(5, 1, 3, 2.8));
		findings.addAll(engine.onHit(6, 1, 4, CombatEngine.SWEEP_RADIUS));

		assertTrue(findings.isEmpty(), () -> "unexpected findings: " + findings);
	}

	@Test
	void spreadOutMultiTargetFlagsWithoutReach() {
		CombatEngine engine = new CombatEngine();
		List<Finding> findings = new ArrayList<>();
		findings.addAll(engine.onHit(10, 1, 2, 2.0));
		findings.addAll(engine.onHit(11, 1, 3, 4.4));

		assertTrue(ofType(findings, CheckType.REACH).isEmpty());
		List<Finding> multi = ofType(findings, CheckType.MULTI_TARGET);
		assertEquals(1, multi.size());
		assertEquals(2.0, multi.getFirst().observed(), 0.0001);
		assertTrue(multi.getFirst().detail().contains("2 targets in 0.05s"));

		assertTrue(engine.onHit(12, 1, 4, 4.5).isEmpty(), "burst should be on cooldown");
	}

	@Test
	void differentAttackersDoNotCombine() {
		CombatEngine engine = new CombatEngine();
		List<Finding> findings = new ArrayList<>();
		findings.addAll(engine.onHit(20, 1, 2, 2.0));
		findings.addAll(engine.onHit(21, 2, 3, 4.4));

		assertTrue(findings.isEmpty());
	}

	@Test
	void sameVictimDoesNotCountAsMultiTarget() {
		CombatEngine engine = new CombatEngine();
		List<Finding> findings = new ArrayList<>();
		findings.addAll(engine.onHit(30, 1, 2, 2.0));
		findings.addAll(engine.onHit(31, 1, 2, 2.1));
		findings.addAll(engine.onHit(32, 1, 2, CombatEngine.SWEEP_RADIUS + 0.2));

		assertTrue(ofType(findings, CheckType.MULTI_TARGET).isEmpty());
	}

	@Test
	void hitsOutsideTheWindowDoNotCombine() {
		CombatEngine engine = new CombatEngine();
		List<Finding> findings = new ArrayList<>();
		findings.addAll(engine.onHit(40, 1, 2, 2.0));
		findings.addAll(engine.onHit(46, 1, 3, 4.4));

		assertTrue(ofType(findings, CheckType.MULTI_TARGET).isEmpty());
	}

	@Test
	void invalidHitsAreIgnored() {
		CombatEngine engine = new CombatEngine();
		assertTrue(engine.onHit(0, -1, 2, 9.0).isEmpty());
		assertTrue(engine.onHit(0, 1, -1, 9.0).isEmpty());
		assertTrue(engine.onHit(0, 1, 1, 9.0).isEmpty());
		assertTrue(engine.onHit(0, 1, 2, Double.NaN).isEmpty());
		assertTrue(engine.onHit(0, 1, 2, -1.0).isEmpty());
	}

	@Test
	void resetClearsHistoryAndCooldown() {
		CombatEngine engine = new CombatEngine();
		assertEquals(1, engine.onHit(0, 1, 2, 6.0).size());
		assertTrue(engine.onHit(50, 1, 2, 6.0).isEmpty());
		engine.reset();
		assertEquals(1, engine.onHit(51, 1, 2, 6.0).size());
	}

	private static List<Long> flaggedTicks(List<Finding> findings, CheckType type, long tick) {
		return findings.stream().filter(finding -> finding.check() == type).map(finding -> tick).toList();
	}
}
