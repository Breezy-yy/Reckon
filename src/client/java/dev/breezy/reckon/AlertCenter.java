package dev.breezy.reckon;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps the recent flags for the HUD and appends every accepted flag to logs/reckon.log.
 * Flags never leave the machine.
 */
public final class AlertCenter {
	private static final Logger LOGGER = LoggerFactory.getLogger("reckon");
	private static final int MAX_STORED = 20;
	private static final DateTimeFormatter TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

	private final ArrayDeque<Alert> recent = new ArrayDeque<>();
	private final Path logFile;
	private boolean logFailed;

	public AlertCenter() {
		this.logFile = FabricLoader.getInstance().getGameDir().resolve("logs").resolve("reckon.log");
	}

	public synchronized void add(Alert alert) {
		recent.addLast(alert);
		while (recent.size() > MAX_STORED) {
			recent.removeFirst();
		}
		appendToLog(alert);
	}

	public synchronized List<Alert> visible(long nowTick, int windowTicks, int max) {
		List<Alert> visible = new ArrayList<>(max);
		var iterator = recent.descendingIterator();
		while (iterator.hasNext() && visible.size() < max) {
			Alert alert = iterator.next();
			long age = nowTick - alert.tick();
			if (age >= 0 && age <= windowTicks) {
				visible.add(alert);
			}
		}
		return visible;
	}

	public synchronized void clear() {
		recent.clear();
	}

	private void appendToLog(Alert alert) {
		if (logFailed) {
			return;
		}
		String line = String.format(Locale.ROOT, "%s %s %s [%s] %s at %.1f, %.1f, %.1f (%s)%n",
				TIMESTAMP.format(ZonedDateTime.now()), alert.check().tag(), alert.playerName(), alert.check().label(),
				alert.detail(), alert.x(), alert.y(), alert.z(), alert.dimension());
		try {
			Files.createDirectories(logFile.getParent());
			Files.writeString(logFile, line, StandardCharsets.UTF_8, StandardOpenOption.CREATE, StandardOpenOption.APPEND);
		} catch (IOException exception) {
			logFailed = true;
			LOGGER.warn("Could not write {}", logFile, exception);
		}
	}
}
