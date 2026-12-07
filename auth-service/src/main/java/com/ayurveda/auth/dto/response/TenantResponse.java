package com.ayurveda.auth.dto.response;

import java.time.LocalDateTime;
import java.util.UUID;

import com.ayurveda.auth.enums.HospitalMailProvider;
import com.ayurveda.auth.enums.TenantStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TenantResponse {

    private UUID id;
    private String tenantCode;
    private String name;
    private String clinicType;
    private String state;
    private String stateCode;
    private String city;
    private String pinCode;
    private String addressLine1;
    private String addressLine2;
    private String registrationNumberGst;
    private String logoUrl;
    /** Hospital primary contact full name. */
    private String fullName;
    private String mobileNumber;
    private String email;
    /** Hospital mailbox used to email patients (not admin login). */
    private String mailEmail;
    private HospitalMailProvider mailProvider;
    /** Masked SMTP password. */
    private String mailPasswordMasked;
    /** Primary contact / admin photo URL. */
    private String photoUrl;
    private String schemaName;
    private Boolean platform;
    private TenantStatus status;
    private String provisionMessage;
    private LocalDateTime createdAt;

}
