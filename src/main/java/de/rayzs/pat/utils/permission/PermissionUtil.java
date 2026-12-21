package de.rayzs.pat.utils.permission;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import de.rayzs.pat.api.storage.Storage;
import de.rayzs.pat.utils.Reflection;
import de.rayzs.pat.utils.hooks.GroupManagerHook;
import de.rayzs.pat.utils.group.GroupManager;
import de.rayzs.pat.utils.sender.CommandSender;
import de.rayzs.pat.utils.hooks.LuckPermsHook;

public class PermissionUtil {

    private static final ConcurrentHashMap<UUID, PermissionMap> MAP = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<UUID, Long> VERSIONS = new ConcurrentHashMap<>();
    private static final AtomicLong VERSION_SEQUENCE = new AtomicLong();

    public static void resetPermissions() {
        MAP.clear();
        VERSIONS.clear();
    }

    public static void reloadPermissions() {
        List<UUID> uuids = new ArrayList<>(MAP.keySet());
        uuids.forEach(PermissionUtil::reloadPermissions);
    }

    public static long beginPermissionReload(UUID uuid) {
        if (uuid == null) {
            return 0L;
        }

        final long version = VERSION_SEQUENCE.incrementAndGet();
        VERSIONS.put(uuid, version);
        MAP.remove(uuid);
        return version;
    }

    public static long getPermissionVersion(UUID uuid) {
        if (uuid == null) {
            return 0L;
        }

        final Long version = VERSIONS.get(uuid);
        return version == null ? 0L : version;
    }

    public static void reloadPermissions(UUID uuid) {
        if (uuid == null) {
            return;
        }

        final long version = beginPermissionReload(uuid);
        setPlayerPermissions(uuid, version);
    }

    public static void reloadPermissions(CommandSender sender) {
        if (sender == null) {
            return;
        }

        final long version = beginPermissionReload(sender.getUniqueId());
        setPlayerPermissions(sender, version);
    }

    public static String getPermissionsAsString(UUID uuid) {

        if (Storage.getPermissionPlugin() == PermissionPlugin.NONE) {
            return "No permission plugin detected. Therefore, no permissions have been cached.";
        }

        PermissionMap permissionMap = MAP.get(uuid);

        if (permissionMap == null) {
            return "";
        }

        return Arrays.toString(permissionMap.getHashedPermissions().toArray()).replace("[", "").replace("]", "");
    }

    public static Set<String> getPermissions(UUID uuid) {
        PermissionMap permissionMap = MAP.get(uuid);
        if(permissionMap == null)
            return null;

        return permissionMap.getHashedPermissions();
    }

    public static void setPlayerPermissions(CommandSender sender) {
        setPlayerPermissions(sender, getPermissionVersion(sender.getUniqueId()));
    }

    private static void setPlayerPermissions(CommandSender sender, long version) {
        if (Storage.getPermissionPlugin() == PermissionPlugin.LUCKPERMS) {
            LuckPermsHook.setPermissions(sender.getUniqueId(), version);
        } else if (Storage.getPermissionPlugin() == PermissionPlugin.GROUPMANAGER) {
            GroupManagerHook.setPermissions(sender.getUniqueId());
        } else {
            final boolean isOperator = sender.isOperator();
            GroupManager.getGroups().forEach(group -> group.hasPermission(sender, isOperator));
        }
    }

    public static void setPlayerPermissions(UUID uuid) {
        setPlayerPermissions(uuid, getPermissionVersion(uuid));
    }

    private static void setPlayerPermissions(UUID uuid, long version) {
        if (Storage.getPermissionPlugin() == PermissionPlugin.LUCKPERMS) {
            LuckPermsHook.setPermissions(uuid, version);
        } else if (Storage.getPermissionPlugin() == PermissionPlugin.GROUPMANAGER) {
            GroupManagerHook.setPermissions(uuid);
        } else {
            final CommandSender sender = CommandSender.from(uuid);
            if (sender == null) return;

            final boolean isOperator = sender.isOperator();
            GroupManager.getGroups().forEach(group -> group.hasPermission(uuid, isOperator));
        }
    }

    public static void resetPermissions(UUID uuid) {
        if (uuid == null) {
            return;
        }

        MAP.remove(uuid);
        VERSIONS.remove(uuid);
    }

    public static void setPermission(UUID uuid, String permission, boolean permitted) {
        if (uuid == null || permission == null || permission.isEmpty()) {
            return;
        }

        final PermissionMap permissionMap = MAP.computeIfAbsent(uuid, PermissionMap::new);

        synchronized (permissionMap) {
            applyPermission(permissionMap, permission, permitted);
        }
    }

    private static void applyPermission(PermissionMap permissionMap, String permission, boolean permitted) {
        final boolean isNegatedPermission = permission.charAt(0) == '-';

        if (!isNegatedPermission && permissionMap.isPermitted("-" + permission)) {
            return;
        }

        if (isNegatedPermission) {
            final String nonNegatedPermission = permission.substring(1);

            if (permissionMap.isPermitted(nonNegatedPermission)) {
                permissionMap.setState(nonNegatedPermission, false);
                return;
            }
        }

        permissionMap.setState(permission, permitted);
    }

    public static boolean applyPermissions(UUID uuid, long version, Map<String, Boolean> permissions) {
        if (uuid == null || permissions == null) {
            return false;
        }

        final PermissionMap next = new PermissionMap(uuid);
        permissions.forEach((permission, permitted) -> {
            if (permission == null || permission.isEmpty()) {
                return;
            }

            applyPermission(next, permission, permitted);
        });

        final boolean[] applied = {false};
        MAP.compute(uuid, (key, existing) -> {
            final long currentVersion = getPermissionVersion(uuid);
            if (currentVersion != version) {
                return existing;
            }

            applied[0] = true;
            return next;
        });

        return applied[0];
    }

    public static boolean hasPermission(final Object targetObj, final String permission, final boolean isOperator) {
        if (isOperator) return true;


        PermissionMap permissionMap;
        CommandSender sender = null;
        UUID uuid = null;

        if (targetObj instanceof UUID)
            uuid = (UUID) targetObj;
        else if (targetObj instanceof CommandSender)
            sender = (CommandSender) targetObj;
        else
            sender = CommandSender.from(targetObj);

        // No permission plugin found!
        if (Storage.getPermissionPlugin() == PermissionPlugin.NONE) {

            if (sender == null) {
                try {
                    throw new Exception("Unknown sender!");
                } catch (Exception exception) {
                    exception.printStackTrace();
                }

                return true;
            }

            if (sender.isConsole()) {
                return true;
            }

            return sender.hasPermission("*")
                    || sender.hasPermission("proantitab.*")
                    || sender.hasPermission("proantitab." + permission);
        }

        if (uuid == null) {
            if (sender == null || sender.isConsole())
                return true;

            uuid = sender.getUniqueId();
        }

        permissionMap = MAP.computeIfAbsent(uuid, PermissionMap::new);

        if (sender != null) {

            if (Storage.getPermissionPlugin() != PermissionPlugin.LUCKPERMS) {

                synchronized (permissionMap) {
                    if (!permissionMap.hasPermissionState("*"))
                        permissionMap.setState("*", sender.hasPermission("*"));

                    if (!permissionMap.hasPermissionState("proantitab.*"))
                        permissionMap.setState("proantitab.*", sender.hasPermission("proantitab.*"));

                    if (!permissionMap.hasPermissionState("proantitab." + permission))
                        permissionMap.setState("proantitab." + permission, sender.hasPermission("proantitab." + permission));
                }

            }
        }

        if (permissionMap.isPermitted("-*")
                || permissionMap.isPermitted("-proantitab.*")
                || permissionMap.isPermitted("-proantitab." + permission)) {
            return false;
        }

        return permissionMap.isPermitted("*")
                || permissionMap.isPermitted("proantitab.*")
                || permissionMap.isPermitted("proantitab." + permission);
    }

    public static boolean hasBypassPermission(Object targetObj, final boolean isOperator) {

        if (!Reflection.isProxyServer() && Storage.ConfigSections.Settings.HANDLE_THROUGH_PROXY.ENABLED) {
            return false;
        }

        return hasPermission(targetObj, "bypass", isOperator);
    }

    public static boolean hasBypassPermission(
            final Object targetObj,
            final String command,
            final boolean isOperator
    ) {

        if (!Reflection.isProxyServer() && Storage.ConfigSections.Settings.HANDLE_THROUGH_PROXY.ENABLED) {
            return false;
        }

        if (hasBypassPermission(targetObj, isOperator)) {
            return true;
        }

        if (Storage.getPermissionPlugin() == PermissionPlugin.NONE) {
            return false;
        }

        return hasPermission(targetObj, "bypass." + command, isOperator);
    }

    public static boolean hasPermissionWithResponse(
            final Object targetObj,
            final String command,
            final boolean isOperator
    ) {
        boolean permitted = hasPermission(targetObj, command, isOperator);

        if (!permitted && targetObj instanceof CommandSender) {
            String message = Storage.ConfigSections.Messages.NO_PERMISSION.MESSAGE;
            message = message.replace("%permission%", "proantitab." + command);

            ((CommandSender) targetObj).sendMessage(message);
        }

        
        return permitted;
    }
}
