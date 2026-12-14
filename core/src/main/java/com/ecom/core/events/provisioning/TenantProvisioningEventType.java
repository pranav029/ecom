package com.ecom.core.events.provisioning;

public enum TenantProvisioningEventType {
    /** A tenant was approved; every service must create the tenant's storage. */
    TENANT_PROVISIONING_REQUESTED,
    /** Compensation: provisioning failed somewhere, so every service must remove what it created. */
    TENANT_DEPROVISIONING_REQUESTED
}
