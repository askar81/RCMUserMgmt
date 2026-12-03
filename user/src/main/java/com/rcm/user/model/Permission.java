package com.rcm.user.model;

/** A single grantable capability. The catalog is defined in code by {@link com.rcm.user.service.PermissionCatalog}. */
public record Permission(String id, String label, String description, String category) {
}
