package dev.breezy.reckon;

/**
 * One client tick of a player, already reduced to the facts the movement checks need.
 * Eligibility flags are decided by the client-side sampler, so the checks stay testable without Minecraft.
 */
public record MovementSample(
		long tick,
		double x,
		double y,
		double z,
		boolean speedEligible,
		double speedLimit,
		boolean hoverEligible,
		boolean waterWalkEligible,
		boolean clipEligible) {
}
