package de.rayzs.pat.utils;

import de.rayzs.pat.utils.sender.CommandSender;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandCacheSnapshotTest {

    @Test
    void snapshotCopiesInputAndIsImmutable() {
        final List<String> input = new ArrayList<>(List.of("help", "spawn"));
        final CommandsCache cache = new CommandsCache();

        cache.handleCommands(input);

        input.add("injected");

        assertEquals(List.of("help", "spawn"), cache.getSnapshotCommands());
        assertThrows(UnsupportedOperationException.class, () -> cache.getSnapshotCommands().add("other"));
        final CommandSnapshot snapshot = new CommandSnapshot(7L, input);
        input.add("later");
        assertEquals(List.of("help", "spawn", "injected"), snapshot.commands());
        assertThrows(UnsupportedOperationException.class, () -> snapshot.commands().clear());
    }

    @Test
    void unchangedCommandsReuseSnapshotVersion() {
        final CommandsCache cache = new CommandsCache();
        cache.handleCommands(List.of("help", "spawn"));
        final long version = cache.getSnapshotVersion();

        cache.handleCommands(List.of("help", "spawn"));

        assertEquals(version, cache.getSnapshotVersion());
        assertTrue(cache.isFilterListAvailable());
        assertFalse(cache.isOutdated(List.of("help", "spawn")));
    }

    @Test
    void changedCommandsInvalidateSnapshotVersion() {
        final CommandsCache cache = new CommandsCache();
        cache.handleCommands(List.of("help"));
        final long first = cache.getSnapshotVersion();

        cache.handleCommands(List.of("help", "spawn"));
        final long second = cache.getSnapshotVersion();

        assertTrue(second > first);
        assertTrue(cache.isOutdated(List.of("help")));
        assertFalse(cache.isOutdated(List.of("help", "spawn")));
    }

    @Test
    void resetClearsSnapshotAndForcesRebuild() {
        final CommandsCache cache = new CommandsCache();
        cache.handleCommands(List.of("help"));
        cache.reset();

        assertEquals(0L, cache.getSnapshotVersion());
        assertTrue(cache.getSnapshotCommands().isEmpty());
        assertFalse(cache.isFilterListAvailable());
        assertTrue(cache.isOutdated(List.of("help")));

        cache.handleCommands(List.of("help"));
        assertTrue(cache.getSnapshotVersion() > 0L);
    }

    @Test
    void nullSnapshotFailsClosedWithEmptyFilteredCommands() {
        final CommandsCache cache = new CommandsCache();
        final List<String> commands = List.of("help", "spawn");

        final HashSet<String> result = cache.getPlayerCommands(commands, (CommandSender) null, List.of(), false);

        assertTrue(result.isEmpty());
        result.add("other");
        assertTrue(result.contains("other"));
        assertEquals(2, commands.size());
    }
}
