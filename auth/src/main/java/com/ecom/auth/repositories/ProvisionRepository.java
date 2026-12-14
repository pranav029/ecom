package com.ecom.auth.repositories;

import com.ecom.auth.entities.Provision;
import com.ecom.auth.entities.ProvisionState;
import com.ecom.core.events.provisioning.ServiceType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProvisionRepository extends JpaRepository<Provision, String> {
    List<Provision> findByTenantId(String tenantId);

    Optional<Provision> findByTenantIdAndServiceType(String tenantId, ServiceType serviceType);

    @Query("select distinct p.tenantId from Provision p where p.state = :state and p.updatedAt < :cutoff")
    List<String> findTenantIdsInStateSince(@Param("state") ProvisionState state, @Param("cutoff") LocalDateTime cutoff);
}
