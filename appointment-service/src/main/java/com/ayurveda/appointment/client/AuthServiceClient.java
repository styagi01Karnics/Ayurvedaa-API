package com.ayurveda.appointment.client;

import com.ayurveda.appointment.dto.TenantSchemaContext;
import com.ayurveda.common.ApiResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

import java.util.List;

@FeignClient(name = "auth-service", url = "${services.auth.url}")
public interface AuthServiceClient {

    @GetMapping("/api/v1/public/schemas/{accessKey}")
    ResponseEntity<ApiResponse<List<TenantSchemaContext>>> listSchemas(@PathVariable String accessKey);
}
