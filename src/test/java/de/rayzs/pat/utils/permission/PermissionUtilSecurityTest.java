package de.rayzs.pat.utils.permission;

import de.rayzs.pat.api.storage.Storage;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionUtilSecurityTest {

    @BeforeAll
    static void enableLuckPermsMode() {
        Storage.setPermissionPlugin(PermissionPlugin.LUCKPERMS);
    }

    @Test
    void explicitGrantIsAuthoritative() {
        final UUID uuid = UUID.randomUUID();
        PermissionUtil.setPermission(uuid, "proantitab.bypass", true);

        assertTrue(PermissionUtil.hasPermission(uuid, "bypass", false));
        assertFalse(PermissionUtil.hasPermission(uuid, "other", false));
    }

    @Test
    void negationAfterGrantDeniesImmediately() {
        final UUID uuid = UUID.randomUUID();
        PermissionUtil.setPermission(uuid, "proantitab.bypass", true);
        PermissionUtil.setPermission(uuid, "-proantitab.bypass", true);

        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));
    }

    @Test
    void negationBeforeGrantBlocksLaterGrant() {
        final UUID uuid = UUID.randomUUID();
        PermissionUtil.setPermission(uuid, "-proantitab.bypass", true);
        PermissionUtil.setPermission(uuid, "proantitab.bypass", true);

        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));
    }

    @Test
    void negatedSpecificPermissionOverridesWildcardGrant() {
        final UUID uuid = UUID.randomUUID();
        PermissionUtil.setPermission(uuid, "*", true);
        assertTrue(PermissionUtil.hasPermission(uuid, "bypass", false));

        PermissionUtil.setPermission(uuid, "-proantitab.bypass", true);

        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));
    }

    @Test
    void negatedWildcardDeniesNamespace() {
        final UUID uuid = UUID.randomUUID();
        PermissionUtil.setPermission(uuid, "proantitab.*", true);
        PermissionUtil.setPermission(uuid, "-proantitab.*", true);

        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));
    }

    @Test
    void operatorBypassRemainsAuthoritative() {
        assertTrue(PermissionUtil.hasPermission(UUID.randomUUID(), "bypass", true));
    }

    @Test
    void resetRemovesCachedPermissionsAndFailsClosed() {
        final UUID uuid = UUID.randomUUID();
        PermissionUtil.setPermission(uuid, "proantitab.bypass", true);
        assertTrue(PermissionUtil.hasPermission(uuid, "bypass", false));

        PermissionUtil.resetPermissions(uuid);

        assertNull(PermissionUtil.getPermissions(uuid));
        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));
    }

    @Test
    void staleReloadResultCannotReintroduceDecreasedPermission() {
        final UUID uuid = UUID.randomUUID();
        final long staleVersion = PermissionUtil.beginPermissionReload(uuid);
        final long decreaseVersion = PermissionUtil.beginPermissionReload(uuid);
        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));

        final Map<String, Boolean> staleGrant = new LinkedHashMap<>();
        staleGrant.put("proantitab.bypass", true);
        assertFalse(PermissionUtil.applyPermissions(uuid, staleVersion, staleGrant));
        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));

        assertTrue(PermissionUtil.applyPermissions(uuid, decreaseVersion, new LinkedHashMap<>()));
        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));
    }

    @Test
    void olderReloadVersionIsRejectedAfterNewerInvalidation() {
        final UUID uuid = UUID.randomUUID();
        final long oldVersion = PermissionUtil.beginPermissionReload(uuid);
        final long newVersion = PermissionUtil.beginPermissionReload(uuid);

        final Map<String, Boolean> grant = new LinkedHashMap<>();
        grant.put("proantitab.bypass", true);

        assertFalse(PermissionUtil.applyPermissions(uuid, oldVersion, grant));
        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));
        assertTrue(PermissionUtil.applyPermissions(uuid, newVersion, grant));
        assertTrue(PermissionUtil.hasPermission(uuid, "bypass", false));
    }

    @Test
    void permissionSnapshotAppliesWildcardAndNegationAuthoritatively() {
        final UUID uuid = UUID.randomUUID();
        final long version = PermissionUtil.beginPermissionReload(uuid);
        final Map<String, Boolean> permissions = new LinkedHashMap<>();
        permissions.put("*", true);
        permissions.put("-proantitab.bypass", true);

        assertTrue(PermissionUtil.applyPermissions(uuid, version, permissions));
        assertFalse(PermissionUtil.hasPermission(uuid, "bypass", false));
    }
}
