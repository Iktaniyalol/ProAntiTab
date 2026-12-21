package de.rayzs.pat.plugin.system.subargument;

import de.rayzs.pat.plugin.system.subargument.argument.Arguments;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

public final class ArgumentCache {

    private record Entry(
            Set<String> commands,
            Set<String> serverCommands,
            Set<String> groupCommands,
            boolean turn,
            boolean proxy,
            Arguments arguments
    ) {

        boolean matches(
                final Set<String> commands,
                final Set<String> serverCommands,
                final Set<String> groupCommands,
                final boolean turn,
                final boolean proxy
        ) {
            return this.turn == turn
                    && this.proxy == proxy
                    && this.commands.equals(commands)
                    && this.serverCommands.equals(serverCommands)
                    && this.groupCommands.equals(groupCommands);
        }
    }

    private final ConcurrentHashMap<UUID, Entry> entries = new ConcurrentHashMap<>();

    public Arguments get(final UUID uuid) {
        if (uuid == null) {
            return null;
        }

        final Entry entry = entries.get(uuid);
        return entry == null ? null : entry.arguments();
    }

    public Arguments getOrBuild(
            final UUID uuid,
            final Set<String> commands,
            final Set<String> serverCommands,
            final Set<String> groupCommands,
            final boolean turn,
            final boolean proxy,
            final Supplier<Arguments> builder
    ) {
        final Set<String> commandsSnapshot = Set.copyOf(commands);
        final Set<String> serverCommandsSnapshot = Set.copyOf(serverCommands);
        final Set<String> groupCommandsSnapshot = Set.copyOf(groupCommands);
        final AtomicReference<Arguments> result = new AtomicReference<>();

        entries.compute(uuid, (key, existing) -> {
            if (existing != null && existing.matches(
                    commandsSnapshot,
                    serverCommandsSnapshot,
                    groupCommandsSnapshot,
                    turn,
                    proxy
            )) {
                result.set(existing.arguments());
                return existing;
            }

            final Arguments built = builder.get();
            result.set(built);
            return new Entry(
                    commandsSnapshot,
                    serverCommandsSnapshot,
                    groupCommandsSnapshot,
                    turn,
                    proxy,
                    built
            );
        });

        return result.get();
    }

    public void remove(final UUID uuid) {
        if (uuid != null) {
            entries.remove(uuid);
        }
    }

    public void clear() {
        entries.clear();
    }

    public int size() {
        return entries.size();
    }
}
