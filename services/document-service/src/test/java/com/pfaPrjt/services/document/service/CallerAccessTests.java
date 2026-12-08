package com.pfaPrjt.services.document.service;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.pfaPrjt.services.document.entity.Visibility;

class CallerAccessTests {

    private static CallerAccess caller(Set<String> departments, String... perms) {
        return new CallerAccess(UUID.randomUUID(), Set.of(perms), departments);
    }

    @Test
    void publicDocumentsNeedAReadPermission() {
        assertThat(caller(Set.of(), "document:read:public").canRead(Visibility.PUBLIC, null)).isTrue();
        assertThat(caller(Set.of(), "document:read:public").canRead(Visibility.PUBLIC, "info")).isTrue();
        assertThat(caller(Set.of(), "assistant:use").canRead(Visibility.PUBLIC, null)).isFalse();
    }

    @Test
    void restrictedDocumentsNeedTheRestrictedPermissionAndTheDepartment() {
        assertThat(caller(Set.of(), "document:read:public").canRead(Visibility.RESTRICTED, null)).isFalse();
        // Not limited to a department (e.g. Administrateur): sees every department.
        assertThat(caller(Set.of(), "document:read:restricted").canRead(Visibility.RESTRICTED, "info")).isTrue();
        // Limited to scolarite: sees scolarite and documents without a department only.
        CallerAccess scolarite = caller(Set.of("scolarite"), "document:read:restricted");
        assertThat(scolarite.canRead(Visibility.RESTRICTED, "scolarite")).isTrue();
        assertThat(scolarite.canRead(Visibility.RESTRICTED, null)).isTrue();
        assertThat(scolarite.canRead(Visibility.RESTRICTED, "info")).isFalse();
    }

    @Test
    void managementPermissionsFollowTheSameDepartmentRule() {
        CallerAccess info = caller(Set.of("info"), "document:update");
        assertThat(info.can("document:update", "info")).isTrue();
        assertThat(info.can("document:update", "math")).isFalse();
        assertThat(info.can("document:delete", "info")).isFalse();
        // Limited to departments: cannot manage documents without a department...
        assertThat(info.can("document:update", null)).isFalse();
        // ...while a caller not limited to a department can.
        assertThat(caller(Set.of(), "document:update").can("document:update", null)).isTrue();
    }
}
