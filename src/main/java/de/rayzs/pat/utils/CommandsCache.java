package de.rayzs.pat.utils;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import de.rayzs.pat.api.event.PATEventHandler;
import de.rayzs.pat.api.storage.Storage;
import de.rayzs.pat.plugin.system.subargument.SubArgument;
import de.rayzs.pat.utils.group.Group;
import de.rayzs.pat.utils.permission.PermissionUtil;
import de.rayzs.pat.utils.sender.CommandSender;

public class CommandsCache {

    private volatile CommandSnapshot snapshot = null;
    private final AtomicLong versionSequence = new AtomicLong();
    private final ConcurrentHashMap<String, Boolean> blockedTabCache = new ConcurrentHashMap<>();

    public void handleCommands(List<String> commands) {
        handleCommands(commands, null);
    }

    public void handleCommands(List<String> commands, String server) {
        final CommandSnapshot current = snapshot;
        if (current != null && current.commands().equals(commands)) {
            return;
        }

        snapshot = new CommandSnapshot(versionSequence.incrementAndGet(), commands);
        blockedTabCache.clear();
    }

    private boolean isBlockedTabCached(final String command, final String serverName) {
        final String key = (serverName == null ? "" : serverName) + '\u0000' + command;
        final Boolean cached = blockedTabCache.get(key);
        if (cached != null) {
            return cached;
        }

        final boolean blocked = Storage.Blacklist.isBlockedTab(command, serverName);
        blockedTabCache.put(key, blocked);
        return blocked;
    }

    public HashSet<String> getPlayerCommands(
            final Collection<String> unfilteredCommands,
            final CommandSender sender,
            final List<Group> groups,
            final boolean isOperator
    ) {
        return getPlayerCommands(unfilteredCommands, sender, groups, null, isOperator);
    }

    public HashSet<String> getPlayerCommands(
            final Collection<String> unfilteredCommands,
            final CommandSender sender,
            final List<Group> groups,
            final String serverName,
            final boolean isOperator
    ) {
        final CommandSnapshot current = snapshot;
        if (current == null) {
            return new HashSet<>();
        }

        final HashSet<String> playerCommands = new HashSet<>(unfilteredCommands);

        if (!PermissionUtil.hasBypassPermission(sender, isOperator)) {
            boolean hasNamespaceBypass = Storage.ConfigSections.Settings.BLOCK_NAMESPACE_COMMANDS.doesBypass(sender, isOperator);
            final boolean allowGroupOverruling = Storage.ConfigSections.Settings.ALLOW_GROUP_OVERRULING.ENABLED;

            playerCommands.removeIf(command -> {
                if (!hasNamespaceBypass && Storage.ConfigSections.Settings.BLOCK_NAMESPACE_COMMANDS.isCommand(command)) {
                    return true;
                }

                if (!allowGroupOverruling && !isBlockedTabCached(command, serverName)) {
                    return false;
                }

                return !Storage.Blacklist.canPlayerAccessTab(sender, groups, command, serverName, isOperator);
            });

        }

        final HashSet<String> serverCommands = Storage.Blacklist.Collector.collectAllServerCommands(serverName);

        SubArgument.get().getUpdateArgumentsHandler().updatePlayerArguments(
                sender,
                serverCommands,
                serverCommands,
                Storage.Blacklist.Collector.collectAllPlayerGroupCommands(sender, serverName)
        );

        PATEventHandler.callUpdatePlayerCommandsEvents(
                sender,
                playerCommands,
                serverName != null
        );

        final HashSet<String> formattedCommands = new HashSet<>();
        for (String command : playerCommands) {
            command = StringUtils.getFirstArg(command);

            Storage.Blacklist.BlockType type = Storage.Blacklist.BlockTypeFetcher.getType(command);
            if (type == null || type == Storage.Blacklist.BlockType.BOTH) {
                formattedCommands.add(command);
                continue;
            }

            formattedCommands.add(Storage.Blacklist.BlockTypeFetcher.modify(command, type));
        }

        return formattedCommands;

    }

    public boolean isFilterListAvailable() {
        return this.snapshot != null;
    }

    public void reset() {
        snapshot = null;
        blockedTabCache.clear();
    }

    public boolean isOutdated(final List<String> commands) {
        final CommandSnapshot current = snapshot;
        return current == null || !current.commands().equals(commands);
    }

    public long getSnapshotVersion() {
        final CommandSnapshot current = snapshot;
        return current == null ? 0L : current.version();
    }

    public List<String> getSnapshotCommands() {
        final CommandSnapshot current = snapshot;
        return current == null ? List.of() : current.commands();
    }
}
