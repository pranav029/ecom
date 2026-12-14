package com.ecom.provision.controllers;

import com.ecom.core.dto.ApiResponse;
import com.ecom.provision.dto.ProvisionRequest;
import com.ecom.provision.service.ProvisionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

/**
 * Operational endpoint that provisions or repairs one tenant in this service only, outside the saga.
 * Registered only when {@code provision.api.enabled=true}. It must be restricted to platform admins
 * once security is in place.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/api/${provision.api.identifier:tenant}/provision")
public class ProvisionController {
    private final ProvisionService provisionService;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<Void> provisionTenant(@RequestBody ProvisionRequest request) {
        provisionService.provisionTenant(request.tenantId());
        return ApiResponse.success("Tenant provisioned successfully", null);
    }
}
