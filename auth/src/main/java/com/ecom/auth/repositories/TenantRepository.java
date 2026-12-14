package com.ecom.auth.repositories;

import com.ecom.auth.entities.Tenant;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface TenantRepository extends JpaRepository<Tenant, String> {
    Optional<Tenant> findByCompanyName(String companyName);

    Optional<Tenant> findByCompanyCode(String companyCode);

    /**
     * Loads the tenant with a row lock ({@code SELECT ... FOR UPDATE}). Every change to provisioning state goes
     * through this lock, so approvals, status replies and the timeout job never interleave for one tenant.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select t from Tenant t where t.id = :id")
    Optional<Tenant> findByIdForUpdate(@Param("id") String id);
}
