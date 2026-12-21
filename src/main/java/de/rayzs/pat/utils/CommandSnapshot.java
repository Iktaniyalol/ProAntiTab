package de.rayzs.pat.utils;

import java.util.List;

public record CommandSnapshot(long version, List<String> commands) {

    public CommandSnapshot {
        commands = List.copyOf(commands);
    }
}
