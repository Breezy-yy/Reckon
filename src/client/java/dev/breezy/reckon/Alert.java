package dev.breezy.reckon;

import java.util.UUID;

public record Alert(
		long tick,
		UUID playerId,
		String playerName,
		CheckType check,
		String detail,
		double x,
		double y,
		double z,
		String dimension) {
}
