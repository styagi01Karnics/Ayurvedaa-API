package com.ayurveda.common.tenant;

import java.util.UUID;

/**
 * Request-scoped tenant identity for hospital schema routing.
 * Cleared in a filter {@code finally} block after each request.
 */
public final class TenantContext {

    private static final ThreadLocal<UUID> TENANT_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> TENANT_CODE = new ThreadLocal<>();
    private static final ThreadLocal<String> SCHEMA_NAME = new ThreadLocal<>();
    private static final ThreadLocal<String> HOSPITAL_NAME = new ThreadLocal<>();
    private static final ThreadLocal<UUID> USER_ID = new ThreadLocal<>();
    private static final ThreadLocal<String> ROLE = new ThreadLocal<>();
    private static final ThreadLocal<String> USER_CODE = new ThreadLocal<>();
    private static final ThreadLocal<String> AUTHORIZATION_HEADER = new ThreadLocal<>();

    private TenantContext() {
    }

    public static void set(
            UUID tenantId,
            String tenantCode,
            String schemaName,
            UUID userId,
            String role,
            String authorizationHeader) {

        set(tenantId, tenantCode, schemaName, null,
                userId, role, authorizationHeader);
    }

    public static void set(
            UUID tenantId,
            String tenantCode,
            String schemaName,
            String hospitalName,
            UUID userId,
            String role,
            String authorizationHeader) {

        TENANT_ID.set(tenantId);
        TENANT_CODE.set(tenantCode);
        SCHEMA_NAME.set(schemaName);
        HOSPITAL_NAME.set(hospitalName);
        USER_ID.set(userId);
        ROLE.set(role);
        AUTHORIZATION_HEADER.set(authorizationHeader);
    }

    public static void set(
            UUID tenantId,
            String tenantCode,
            String schemaName,
            String hospitalName) {

        set(tenantId, tenantCode, schemaName, hospitalName,
                null, null, null);
    }

    public static void set(UUID tenantId, String tenantCode, String schemaName) {
        set(tenantId, tenantCode, schemaName, null);
    }

    public static UUID getTenantId() {
        return TENANT_ID.get();
    }

    public static String getTenantCode() {
        return TENANT_CODE.get();
    }

    public static String getSchemaName() {
        return SCHEMA_NAME.get();
    }

    public static String getHospitalName() {
        return HOSPITAL_NAME.get();
    }

    public static UUID getUserId() {
        return USER_ID.get();
    }

    public static String getRole() {
        return ROLE.get();
    }

    public static void setUserCode(String userCode) {
        USER_CODE.set(userCode);
    }

    public static String getUserCode() {
        return USER_CODE.get();
    }

    public static String getAuthorizationHeader() {
        return AUTHORIZATION_HEADER.get();
    }

    public static void clear() {
        TENANT_ID.remove();
        TENANT_CODE.remove();
        SCHEMA_NAME.remove();
        HOSPITAL_NAME.remove();
        USER_ID.remove();
        ROLE.remove();
        USER_CODE.remove();
        AUTHORIZATION_HEADER.remove();
    }

}
