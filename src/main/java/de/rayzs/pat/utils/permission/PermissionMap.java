package de.rayzs.pat.utils.permission;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

public class PermissionMap {

    private final UUID uuid;
    private final ConcurrentHashMap<String, Boolean> permissionMap = new ConcurrentHashMap<>();

    public PermissionMap(UUID uuid) {
        this.uuid = uuid;
    }

    public synchronized void remove(String permission) {
        permissionMap.remove(permission);
    }

    public Map<String, Boolean> getPermissionMap() {
        return permissionMap;
    }

    public Set<String> getHashedPermissions() {
        return permissionMap.keySet().stream().filter(permissionMap::get).collect(Collectors.toSet());
    }

    public synchronized void clear() {
        permissionMap.clear();
    }

    public synchronized void setState(String permission, boolean permitted) {
        permissionMap.put(permission, permitted);
    }

    public synchronized void setStateIfEmpty(String permission, boolean permitted) {
        permissionMap.putIfAbsent(permission, permitted);
    }

    public boolean isPermitted(String permission) {
        return getPermissionState(permission) == PermissionState.PERMITTED;
    }

    public PermissionState getPermissionState(String permission) {
        if (!hasPermissionState(permission)) {
            return PermissionState.EMPTY;
        }

        return permissionMap.get(permission)
                ? PermissionState.PERMITTED
                : PermissionState.DENIED;
    }

    public boolean hasPermissionState(String permission) {
        return permissionMap.containsKey(permission);
    }

    public UUID getUUID() {
        return uuid;
    }

    enum PermissionState { PERMITTED, DENIED, EMPTY }
}
