package com.ecom.auth.services;

import com.ecom.auth.common.mappers.MapperUtil;
import com.ecom.auth.dto.request.RegisterTenantRequest;
import com.ecom.auth.dto.request.TenantUpdateRequestDto;
import com.ecom.auth.dto.response.TenantResponseDto;
import com.ecom.auth.entities.Tenant;
import com.ecom.auth.entities.TenantStatus;
import com.ecom.auth.provisioning.TenantProvisioningSaga;
import com.ecom.auth.repositories.TenantRepository;
import com.ecom.core.exception.BusinessException;
import com.ecom.core.exception.RequestException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

@RequiredArgsConstructor
@Service
public class TenantService {
    private final TenantRepository tenantRepository;
    private final TenantProvisioningSaga provisioningSaga;

    public void registerTenant(RegisterTenantRequest request) {
        Tenant tenant = MapperUtil.toTenant(request);

        checkIfTenantNameAndCodeAlreadyExists(tenant.getCompanyName(), tenant.getCompanyCode());

        tenantRepository.save(tenant);
    }

    /**
     * PENDING or PROVISIONING_FAILED: starts (or retries) provisioning in every service. The tenant becomes
     * ACTIVE asynchronously, once all services have confirmed. SUSPENDED: reactivates the tenant.
     */
    @Transactional
    public void approveTenant(String tenantId) {
        Tenant tenant = tenantRepository.findByIdForUpdate(tenantId)
                .orElseThrow(() -> new RequestException("Tenant not found", HttpStatus.NOT_FOUND));

        switch (tenant.getStatus()) {
            case ACTIVE -> throw new BusinessException("Tenant is already active");
            case PROVISIONING -> throw new BusinessException("Tenant provisioning already in progress");
            case SUSPENDED -> {
                tenant.setStatus(TenantStatus.ACTIVE);
                tenantRepository.save(tenant);
            }
            case PENDING, PROVISIONING_FAILED -> provisioningSaga.start(tenant);
        }
    }

    public TenantResponseDto update(String tenantId, TenantUpdateRequestDto tenant) {
        Tenant existingTenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new RequestException("Tenant not found"));

        checkIfTenantNameAndCodeAlreadyExists(tenant.getCompanyName(), tenant.getCompanyCode());

        existingTenant.setCompanyName(tenant.getCompanyName());
        existingTenant.setCompanyCode(tenant.getCompanyCode());

        return MapperUtil.toResponseDto(tenantRepository.save(existingTenant));
    }

    public List<Tenant> findAll() {
        return tenantRepository.findAll();
    }

    public Optional<Tenant> findById(String id) {
        return tenantRepository.findById(id);
    }

    public void deleteById(String id) {
        tenantRepository.deleteById(id);
    }

    private void checkIfTenantNameAndCodeAlreadyExists(String companyName, String companyCode) {
        Optional<Tenant> tenantByName = tenantRepository.findByCompanyName(companyName);
        Optional<Tenant> tenantByCode = tenantRepository.findByCompanyCode(companyCode);

        if (tenantByName.isPresent())
            throw new BusinessException("Tenant with the same company name already exists");

        if (tenantByCode.isPresent())
            throw new BusinessException("Tenant with the same company code already exists");
    }
}
