package de.rayzs.pat.utils.hooks;

import de.rayzs.pat.plugin.PluginLoader;
import de.rayzs.pat.plugin.system.communication.Communicator;
import de.rayzs.pat.plugin.system.subargument.SubArgument;
import de.rayzs.pat.utils.permission.PermissionPlugin;
import de.rayzs.pat.utils.sender.CommandSender;
import net.luckperms.api.context.ImmutableContextSet;
import de.rayzs.pat.utils.permission.PermissionUtil;
import net.luckperms.api.model.PermissionHolder;
import net.luckperms.api.model.group.Group;
import net.luckperms.api.model.user.User;
import de.rayzs.pat.plugin.logger.Logger;
import de.rayzs.pat.api.storage.Storage;
import net.luckperms.api.event.EventBus;
import net.luckperms.api.event.node.*;
import de.rayzs.pat.utils.Reflection;
import net.luckperms.api.node.*;
import net.luckperms.api.*;
import net.luckperms.api.query.QueryOptions;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;

public class LuckPermsHook {

    private static LuckPerms PROVIDER;

    public static void initialize() {
        Logger.info("Successfully hooked into LuckPerms for easier usage.");

        Storage.setPermissionPlugin(PermissionPlugin.LUCKPERMS);
        PROVIDER = LuckPermsProvider.get();
        EventBus eventBus = PROVIDER.getEventBus();

        eventBus.subscribe(
                Storage.getLoader().getPluginObj(),
                NodeAddEvent.class,
                event ->
                        handleNodeChange(event.getTarget(), event.getNode())
        );

        eventBus.subscribe(
                Storage.getLoader().getPluginObj(),
                NodeRemoveEvent.class,
                event ->
                        handleNodeChange(event.getTarget(), event.getNode())
        );

        eventBus.subscribe(
                Storage.getLoader().getPluginObj(),
                NodeClearEvent.class,
                event ->
                        handleNodesChange(event.getTarget(), event.getNodes())
        );

/*      Probably not required anymore, since
        commands and permissions are already reloaded, in case
        the player updates some kind of PAT related permission.

        This here only reload permissions and even updates player commands
        for all unnecessarily since why updating EVERYTHING for just
        one tiny group change or anything, which may not even be related
        to any PAT changes?

        At least, so the thought. Therefore to be on the save side, it's disabled for now.
        This should also save some server memory.

        eventBus.subscribe(
                Storage.getLoader().getPluginObj(),
                PostNetworkSyncEvent.class,
                event -> PermissionUtil.reloadPermissions()
        );
 */
    }

    public static void forcePermissionRecalculation(UUID playerId) {
        if (playerId == null || PROVIDER == null) {
            return;
        }

        final PluginLoader loader = Storage.getLoader();
        if (loader == null) {
            return;
        }

        final long version = PermissionUtil.beginPermissionReload(playerId);
        loader.runSync(() -> startPermissionRecalculation(playerId, version), playerId);
    }

    private static void startPermissionRecalculation(UUID playerId, long version) {
        final PluginLoader loader = Storage.getLoader();
        if (loader == null || loader.getPlayerObjByUUID(playerId) == null) {
            return;
        }

        final CompletableFuture<User> future = PROVIDER.getUserManager().loadUser(playerId);
        if (future == null) {
            return;
        }

        future.whenComplete((user, throwable) -> {
            if (throwable != null || user == null) {
                return;
            }

            final PluginLoader currentLoader = Storage.getLoader();
            if (currentLoader == null) {
                return;
            }

            currentLoader.runSync(() -> applyLoadedPermissions(playerId, version, user), playerId);
        });
    }

    private static void applyLoadedPermissions(UUID playerId, long version, User user) {
        final PluginLoader loader = Storage.getLoader();
        if (loader == null || loader.getPlayerObjByUUID(playerId) == null) {
            return;
        }

        final Map<String, Boolean> permissions = extractPermissions(getPermissions(user, playerId));
        if (!PermissionUtil.applyPermissions(playerId, version, permissions)) {
            return;
        }

        final CommandSender sender = CommandSender.from(playerId);
        if (sender == null) {
            return;
        }

        if (Reflection.isProxyServer()) {
            loader.resetCommandsCache();
            refreshProxyArguments(sender);
        } else {
            loader.updateCommands(sender);
        }
    }

    public static Map<String, Boolean> getPermissions(UUID playerId) {
        final User user = PROVIDER.getUserManager().getUser(playerId);

        if (user == null) {
            return null;
        }

        return getPermissions(user, playerId);
    }

    private static Map<String, Boolean> getPermissions(final User user, final UUID playerId) {
        final ImmutableContextSet.Builder builder = ImmutableContextSet.builder();

        if (Storage.ConfigSections.Settings.UPDATE_GROUPS_PER_SERVER.ENABLED || Storage.ConfigSections.Settings.UPDATE_GROUPS_PER_WORLD.ENABLED) {
            final String contextValue = Storage.getLoader().getPlayerServerName(playerId);

            if (contextValue != null) {
                builder.add("server", contextValue).add("world", contextValue);
            }
        }

        return user.getCachedData().getPermissionData(QueryOptions.contextual(builder.build())).getPermissionMap();
    }

    private static Map<String, Boolean> extractPermissions(final Map<String, Boolean> permissions) {
        final Map<String, Boolean> filtered = new LinkedHashMap<>();
        if (permissions == null) {
            return filtered;
        }

        permissions.forEach((permission, permitted) -> {
            if (permission == null) {
                return;
            }

            if (permission.equals("*")
                    || permission.equals("-*")
                    || permission.startsWith("proantitab.")
                    || permission.startsWith("-proantitab.")) {
                filtered.put(permission, permitted);
            }
        });

        return filtered;
    }

    public static void setPermissions(UUID uuid) {
        setPermissions(uuid, PermissionUtil.getPermissionVersion(uuid));
    }

    public static void setPermissions(UUID uuid, long version) {
        final Map<String, Boolean> permissions = getPermissions(uuid);
        if (permissions == null) {
            return;
        }

        if (!PermissionUtil.applyPermissions(uuid, version, extractPermissions(permissions))) {
            return;
        }

        if (Reflection.isProxyServer()) {
            Storage.getLoader().resetCommandsCache();
        }
    }

    public static boolean hasCachedUser(final UUID uuid) {
        return PROVIDER != null && uuid != null && PROVIDER.getUserManager().getUser(uuid) != null;
    }

    private static void refreshProxyArguments(final CommandSender sender) {
        final String serverName = sender.getServerName();
        if (serverName == null) {
            return;
        }

        final HashSet<String> serverCommands = Storage.Blacklist.Collector.collectAllServerCommands(serverName);
        final HashSet<String> groupCommands = Storage.Blacklist.Collector.collectAllPlayerGroupCommands(sender, serverName);
        final HashSet<String> playerCommands = new HashSet<>(serverCommands);
        playerCommands.addAll(groupCommands);

        final SubArgument subArgument = SubArgument.get();
        if (subArgument != null) {
            subArgument.getUpdateArgumentsHandler().updatePlayerArguments(sender, playerCommands, serverCommands, groupCommands);
        }
    }

    private static void handleNodesChange(PermissionHolder holder, Set<Node> nodes) {
        for (Node node : nodes) {
            if (node.getType() != NodeType.PERMISSION) {
                continue;
            }

            if (isRelevantPermission(node)) {
                handleAfterNodeChange(holder);
                break;
            }
        }
    }

    private static void handleNodeChange(PermissionHolder holder, Node node) {
        if (node.getType() != NodeType.PERMISSION && node.getType() != NodeType.INHERITANCE) {
            return;
        }

        if (!isRelevantPermission(node)) {
            return;
        }

        handleAfterNodeChange(holder);
    }

    private static void handleAfterNodeChange(PermissionHolder holder) {
        final PluginLoader loader = Storage.getLoader();
        if (loader == null) {
            handleAfterNodeChangeNow(holder);
            return;
        }

        final UUID playerId = holder instanceof User user ? user.getUniqueId() : null;
        loader.runSync(() -> handleAfterNodeChangeNow(holder), playerId);
    }

    private static void handleAfterNodeChangeNow(PermissionHolder holder) {
        final boolean forwardChanges = Storage.ConfigSections.Settings.HANDLE_THROUGH_PROXY.ENABLED && Storage.ConfigSections.Settings.FORWARD_LUCK_PERMS_CHANGES_SECTION.ENABLED;


        if (! (holder instanceof User user)) {

            if (holder instanceof Group group) {

                if (!Reflection.isProxyServer() && forwardChanges) {
                    final Set<UUID> playerIds = Storage.getLoader().getPlayerIds().stream().filter(id -> {
                        final User user = PROVIDER.getUserManager().getUser(id);

                        return user != null && user.getCachedData().getPermissionData().checkPermission("group." + group.getName()).asBoolean();
                    }).collect(Collectors.toSet());

                    Communicator.Backend2Proxy.sendGroupPermissionChangesPacket(playerIds);
                    return;
                }

                Storage.getLoader().getPlayerIds().forEach(id -> {
                    final User user = PROVIDER.getUserManager().getUser(id);

                    if (user != null) {
                        final boolean result = user.getCachedData().getPermissionData().checkPermission("group." + group.getName()).asBoolean();
                        if (result) handleAfterNodeChange(user);
                    }
                });
            }

            return;
        }

        final CommandSender sender = CommandSender.from(user.getUniqueId());
        if (sender == null) {
            return;
        }


        PermissionUtil.reloadPermissions(sender);


        if (Reflection.isProxyServer()) {
            final String serverName = sender.getServerName();
            final HashSet<String> serverCommands = Storage.Blacklist.Collector.collectAllServerCommands(serverName);
            final HashSet<String> groupCommands = Storage.Blacklist.Collector.collectAllPlayerGroupCommands(sender, serverName);

            final HashSet<String> playerCommands = new HashSet<>(serverCommands);
            playerCommands.addAll(groupCommands);

            final SubArgument subArgument = SubArgument.get();
            if (subArgument != null) {
                subArgument.getUpdateArgumentsHandler().updatePlayerArguments(sender, playerCommands, serverCommands, groupCommands);
            }
            Communicator.Proxy2Backend.sendUpdateCommand(user.getUniqueId(), serverName);

        } else {
            if (forwardChanges) {
                Communicator.Backend2Proxy.sendPlayerPermissionChangesPacket(sender.getUniqueId());
            }

            Storage.getLoader().updateCommands(sender);
        }
    }

    private static boolean isRelevantPermission(Node node) {
        final String key = node.getKey();

        return key.equals("*")
                || key.equals("-*")
                || key.startsWith("group.")
                || key.startsWith("-group.")
                || key.startsWith("proantitab.")
                || key.startsWith("-proantitab.");
    }
}
