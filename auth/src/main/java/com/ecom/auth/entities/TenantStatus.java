package com.ecom.auth.entities;

/**
 * PENDING -> PROVISIONING -> ACTIVE
 *                 |
 *                 +-> PROVISIONING_FAILED -> (approve again) -> PROVISIONING
 * ACTIVE <-> SUSPENDED
 */
public enum TenantStatus {
    PENDING,
    PROVISIONING,
    PROVISIONING_FAILED,
    ACTIVE,
    SUSPENDED
}
