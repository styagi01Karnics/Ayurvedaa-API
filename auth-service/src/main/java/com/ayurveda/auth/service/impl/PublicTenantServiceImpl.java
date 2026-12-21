package com.ayurveda.auth.service.impl;

import java.util.List;

import com.ayurveda.auth.dto.response.TenantResponse;
import com.ayurveda.auth.entity.Tenant;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ayurveda.auth.constant.AuthMessages;
import com.ayurveda.auth.dto.response.PublicTenantLocationResponse;
import com.ayurveda.auth.enums.TenantStatus;
import com.ayurveda.auth.mapper.AuthMapper;
import com.ayurveda.auth.repository.TenantRepository;
import com.ayurveda.auth.service.PublicTenantService;
import com.ayurveda.common.ApiResponse;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PublicTenantServiceImpl implements PublicTenantService {

    private final TenantRepository tenantRepository;
    private final AuthMapper authMapper;

    @Value("${internal.api-key}")
    String internalKey;

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<List<PublicTenantLocationResponse>> listTenantLocations() {
        List<PublicTenantLocationResponse> locations = tenantRepository
                .findAllByPlatformFalseAndStatusAndDeletedFalseOrderByCreatedAtDesc(TenantStatus.ACTIVE)
                .stream()
                .map(authMapper::toPublicTenantLocationResponse)
                .toList();
        return ApiResponse.success(AuthMessages.PUBLIC_TENANT_LOCATIONS_FETCHED, locations);
    }

    @Override
    public ApiResponse<List<TenantResponse>> listSchemas(String accessKey){
        if(!internalKey.equals(accessKey)){
            return null;
        }
        List<TenantResponse> tenatContext = tenantRepository
                .findAllByPlatformFalseAndStatusAndDeletedFalseOrderByCreatedAtDesc(TenantStatus.ACTIVE)
                .stream()
                .map(PublicTenantServiceImpl::toSchemaContext)
                .toList();
        return ApiResponse.success(AuthMessages.TENANT_SCHEMAS_FETCHED, tenatContext);
    }

    private static TenantResponse toSchemaContext(Tenant tenant) {
        TenantResponse response = new TenantResponse();
        response.setId(tenant.getId());
        response.setSchemaName(tenant.getSchemaName());
        response.setTenantCode(tenant.getTenantCode());
        return response;
    }
}
