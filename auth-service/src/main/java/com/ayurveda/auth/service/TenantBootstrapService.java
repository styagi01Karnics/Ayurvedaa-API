package com.ayurveda.auth.service;

import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ayurveda.auth.entity.Tenant;
import com.ayurveda.auth.entity.TenantRole;
import com.ayurveda.auth.entity.TenantRolePage;
import com.ayurveda.auth.entity.UiPage;
import com.ayurveda.auth.repository.TenantRolePageRepository;
import com.ayurveda.auth.repository.TenantRoleRepository;
import com.ayurveda.auth.repository.UiPageRepository;
import com.ayurveda.common.tenant.RoleCodes;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
public class TenantBootstrapService {

    public static final String LEGACY_HOSPITAL_ADMIN_ROLE_CODE = "HOSPITAL_ADMIN";

    private final TenantRoleRepository tenantRoleRepository;
    private final TenantRolePageRepository tenantRolePageRepository;
    private final UiPageRepository uiPageRepository;

    @Transactional
    public TenantRole ensureAdminRole(Tenant hospital) {
        seedDefaultRoleTemplates(hospital);
        return tenantRoleRepository
                .findByTenantIdAndRoleCodeIgnoreCaseAndDeletedFalse(hospital.getId(), RoleCodes.ADMIN)
                .orElseThrow();
    }

    /** Seeds the two predefined tenant roles, ADMIN (all pages) and DOCTOR, when missing. */
    @Transactional
    public void seedDefaultRoleTemplates(Tenant hospital) {
        renameLegacyAdminRole(hospital);

        List<UiPage> allPages = uiPageRepository.findAllByDeletedFalseOrderBySortOrderAsc();

        ensureRole(
                hospital,
                RoleCodes.ADMIN,
                "Admin",
                "Full access to all hospital UI pages",
                true,
                allPages.stream().map(UiPage::getPageCode).toList());

        ensureRole(
                hospital,
                RoleCodes.DOCTOR,
                "Doctor",
                "Clinical modules for doctors",
                true,
                List.of("DASHBOARD", "PATIENTS", "DOCTORS", "APPOINTMENTS", "TREATMENTS"));
    }

    /** Older tenants seeded the admin role as HOSPITAL_ADMIN; keep the same row and rename its code to ADMIN. */
    private void renameLegacyAdminRole(Tenant hospital) {
        if (tenantRoleRepository.existsByTenantIdAndRoleCodeIgnoreCaseAndDeletedFalse(
                hospital.getId(), RoleCodes.ADMIN)) {
            return;
        }
        tenantRoleRepository
                .findByTenantIdAndRoleCodeIgnoreCaseAndDeletedFalse(hospital.getId(), LEGACY_HOSPITAL_ADMIN_ROLE_CODE)
                .ifPresent(role -> {
                    role.setRoleCode(RoleCodes.ADMIN);
                    tenantRoleRepository.save(role);
                    log.info("Renamed legacy role {} to {} for hospital {}",
                            LEGACY_HOSPITAL_ADMIN_ROLE_CODE, RoleCodes.ADMIN, hospital.getTenantCode());
                });
    }

    private void ensureRole(
            Tenant hospital,
            String roleCode,
            String roleName,
            String description,
            boolean systemRole,
            List<String> pageCodes) {

        if (tenantRoleRepository.existsByTenantIdAndRoleCodeIgnoreCaseAndDeletedFalse(
                hospital.getId(), roleCode)) {
            return;
        }

        TenantRole role = TenantRole.builder()
                .tenant(hospital)
                .roleCode(roleCode)
                .roleName(roleName)
                .description(description)
                .systemRole(systemRole)
                .active(true)
                .build();
        TenantRole saved = tenantRoleRepository.save(role);

        List<UiPage> pages = uiPageRepository.findAllByPageCodeInAndDeletedFalse(pageCodes);
        // If PRESCRIPTIONS page not in catalog, skip missing codes quietly
        for (UiPage page : pages) {
            tenantRolePageRepository.save(TenantRolePage.builder()
                    .tenantRole(saved)
                    .uiPage(page)
                    .build());
        }
        log.info("Seeded role {} for hospital {}", roleCode, hospital.getTenantCode());
    }

}
