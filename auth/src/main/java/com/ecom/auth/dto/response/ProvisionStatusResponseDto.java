package com.ecom.auth.dto.response;

import com.ecom.auth.entities.Provision;
import com.ecom.auth.entities.ProvisionState;
import com.ecom.core.events.provisioning.ServiceType;

import java.time.LocalDateTime;

public record ProvisionStatusResponseDto(
        ServiceType service,
        ProvisionState state,
        String provisioningId,
        String failureReason,
        LocalDateTime updatedAt
) {
    public static ProvisionStatusResponseDto from(Provision provision) {
        return new ProvisionStatusResponseDto(provision.getServiceType(), provision.getState(),
                provision.getProvisioningId(), provision.getFailureReason(), provision.getUpdatedAt());
    }
}
