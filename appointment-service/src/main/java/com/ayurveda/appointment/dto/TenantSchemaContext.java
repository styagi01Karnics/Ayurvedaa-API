package com.ayurveda.appointment.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.UUID;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class TenantSchemaContext {
    private UUID id;
    private String tenantCode;
    private String schemaName;
}
