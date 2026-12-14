package com.ecom.auth.entities;

/** State of one service's part in a tenant provisioning attempt. */
public enum ProvisionState {
    PENDING,
    COMPLETED,
    FAILED,
    /** Another service failed; this one was asked to remove what it created. */
    ROLLING_BACK,
    ROLLED_BACK,
    ROLLBACK_FAILED
}
