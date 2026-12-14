package com.ecom.provision.exception;

import com.ecom.core.dto.ApiResponse;
import com.ecom.provision.controllers.ProvisionController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.List;

@RestControllerAdvice(assignableTypes = ProvisionController.class)
public class ProvisionExceptionHandler {

    @ExceptionHandler(TenantProvisioningException.class)
    public ResponseEntity<ApiResponse<Void>> handleProvisionException(TenantProvisioningException e) {
        return ApiResponse.failureResponseEntity("Tenant provisioning failed", List.of(e.getMessage()),
                HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiResponse<Void>> handleInvalidTenant(IllegalArgumentException e) {
        return ApiResponse.failureResponseEntity("Invalid request", List.of(e.getMessage()), HttpStatus.BAD_REQUEST);
    }
}
