package com.ecom.core.events.provisioning;

/**
 * The tenant-aware services that hold per-tenant data and must be provisioned
 * before a tenant can become active.
 */
public enum ServiceType {
    PRODUCT,
    INVENTORY,
    ORDER
}
