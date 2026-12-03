package com.ayurveda.auth.service.impl;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.ayurveda.auth.client.DoctorServiceClient;
import com.ayurveda.auth.config.ResetPasswordProperties;
import com.ayurveda.auth.constant.AuthMessages;
import com.ayurveda.auth.dto.request.ChangePasswordRequest;
import com.ayurveda.auth.dto.request.ForgotPasswordRequest;
import com.ayurveda.auth.dto.request.LoginRequest;
import com.ayurveda.auth.dto.request.RegisterUserRequest;
import com.ayurveda.auth.dto.request.ResetPasswordRequest;
import com.ayurveda.auth.dto.request.UpdateProfileRequest;
import com.ayurveda.auth.dto.request.UpdateTenantLogoRequest;
import com.ayurveda.auth.dto.request.UpdateUserRequest;
import com.ayurveda.auth.dto.request.UpdateUserStatusRequest;
import com.ayurveda.auth.dto.response.AuthTokenResponse;
import com.ayurveda.auth.dto.response.ForgotPasswordResponse;
import com.ayurveda.auth.dto.response.PagedResponse;
import com.ayurveda.auth.dto.response.TenantResponse;
import com.ayurveda.auth.dto.response.TokenValidationResponse;
import com.ayurveda.auth.dto.response.UserResponse;
import com.ayurveda.auth.entity.AuthUser;
import com.ayurveda.auth.entity.PasswordResetToken;
import com.ayurveda.auth.entity.Tenant;
import com.ayurveda.auth.entity.TenantRole;
import com.ayurveda.auth.enums.Profession;
import com.ayurveda.auth.enums.TenantStatus;
import com.ayurveda.auth.enums.UserRole;
import com.ayurveda.auth.enums.UserStatus;
import com.ayurveda.auth.mapper.AuthMapper;
import com.ayurveda.auth.repository.AuthUserRepository;
import com.ayurveda.auth.repository.PasswordResetTokenRepository;
import com.ayurveda.auth.repository.TenantRepository;
import com.ayurveda.auth.repository.TenantRoleRepository;
import com.ayurveda.auth.security.AuthPrincipal;
import com.ayurveda.auth.security.JwtService;
import com.ayurveda.common.tenant.TenantContext;
import com.ayurveda.auth.service.AuthService;
import com.ayurveda.auth.service.PageAccessService;
import com.ayurveda.auth.service.TenantBootstrapService;
import com.ayurveda.common.ApiResponse;
import com.ayurveda.common.activity.ActivityActionType;
import com.ayurveda.common.activity.ActivityLogPublisher;
import com.ayurveda.common.constant.AppConstants;
import com.ayurveda.common.exception.BadRequestException;
import com.ayurveda.common.exception.DuplicateResourceException;
import com.ayurveda.common.exception.ForbiddenException;
import com.ayurveda.common.exception.ResourceNotFoundException;
import com.ayurveda.common.exception.UnauthorizedException;
import com.ayurveda.common.notification.EmailNotificationPublisher;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AuthServiceImpl implements AuthService {

    private static final String PNG_DATA_URL_PREFIX = "data:image/png;base64,";
    /** 5MB file encodes to about 6.7MB as base64, so allow 7MB of text. */
    private static final int MAX_TENANT_LOGO_DATA_URL_LENGTH = 7 * 1024 * 1024;

    private final TenantRepository tenantRepository;
    private final AuthUserRepository authUserRepository;
    private final PasswordResetTokenRepository passwordResetTokenRepository;
    private final TenantRoleRepository tenantRoleRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthMapper authMapper;
    private final PageAccessService pageAccessService;
    private final TenantBootstrapService tenantBootstrapService;
    private final ActivityLogPublisher activityLogPublisher;
    private final EmailNotificationPublisher emailNotificationPublisher;
    private final ResetPasswordProperties resetPasswordProperties;
    private final DoctorServiceClient doctorServiceClient;

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<AuthTokenResponse> login(LoginRequest request) {
        String loginId = request.getUsernameOrEmail().trim();
        boolean hasTenant = request.getTenantCode() != null && !request.getTenantCode().isBlank();

        AuthUser user;
        Tenant tenant;

        if (hasTenant) {
            tenant = resolveHospitalTenant(request.getTenantCode());
            user = resolveUserForTenant(tenant.getId(), loginId)
                    .orElseThrow(() -> new UnauthorizedException(AuthMessages.USER_NOT_FOUND_FOR_TENANT));

            if (user.getRole() == UserRole.SUPER_ADMIN) {
                throw new BadRequestException(AuthMessages.TENANT_NOT_ALLOWED_FOR_SUPER_ADMIN_LOGIN);
            }
        } else {
            Optional<AuthUser> superAdmin = resolveSuperAdminByEmail(loginId);
            if (superAdmin.isPresent()) {
                user = superAdmin.get();
                tenant = user.getTenant();
                if (!Boolean.TRUE.equals(tenant.getPlatform())) {
                    throw new ForbiddenException(AuthMessages.SUPER_ADMIN_LOGIN_ONLY_WITHOUT_TENANT);
                }
            } else {
                user = resolveTenantUserByEmailAndPassword(loginId, request.getPassword());
                tenant = user.getTenant();
            }
        }

        if (Boolean.TRUE.equals(tenant.getDeleted()) || tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new ForbiddenException(AuthMessages.TENANT_NOT_ACTIVE);
        }

        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenException(AuthMessages.USER_ACCOUNT_NOT_ACTIVE_WITH_STATUS + user.getStatus());
        }

        if (!passwordMatches(request.getPassword(), user.getPasswordHash())) {
            throw new UnauthorizedException(AuthMessages.INVALID_CREDENTIALS);
        }

        List<String> pageCodes = pageAccessService.resolvePageCodes(user);
        String token = jwtService.generateToken(user, pageCodes);

        AuthTokenResponse response = AuthTokenResponse.builder()
                .accessToken(token)
                .tokenType("Bearer")
                .expiresInMs(jwtService.getExpirationMs())
                .user(authMapper.toUserResponse(user, pageCodes))
                .tenant(authMapper.toTenantResponse(tenant))
                .build();

        log.info("User {} logged in for tenant {}", user.getEmail(), tenant.getTenantCode());

        return ApiResponse.success(AuthMessages.LOGIN_SUCCESSFUL, response);
    }

    @Override
    public ApiResponse<ForgotPasswordResponse> forgotPassword(ForgotPasswordRequest request) {
        String loginId = request.getUsernameOrEmail().trim();
        boolean hasTenant = request.getTenantCode() != null && !request.getTenantCode().isBlank();

        Optional<AuthUser> userOpt;
        if (hasTenant) {
            Tenant tenant = resolveHospitalTenant(request.getTenantCode());
            userOpt = resolveUserForTenant(tenant.getId(), loginId)
                    .filter(u -> u.getRole() != UserRole.SUPER_ADMIN);
        } else {
            Optional<AuthUser> superAdmin = resolveSuperAdminByEmail(loginId);
            if (superAdmin.isPresent()) {
                userOpt = superAdmin;
            } else {
                List<AuthUser> tenantUsers = authUserRepository
                        .findAllByEmailIgnoreCaseAndDeletedFalse(loginId.toLowerCase()).stream()
                        .filter(u -> u.getRole() != UserRole.SUPER_ADMIN)
                        .filter(u -> u.getTenant() != null && !Boolean.TRUE.equals(u.getTenant().getPlatform()))
                        .filter(u -> !Boolean.TRUE.equals(u.getTenant().getDeleted())
                                && u.getTenant().getStatus() == TenantStatus.ACTIVE)
                        .toList();
                userOpt = tenantUsers.size() == 1 ? Optional.of(tenantUsers.get(0)) : Optional.empty();
            }
        }

        if (userOpt.isEmpty()) {
            return ApiResponse.success(
                    AuthMessages.PASSWORD_RESET_TOKEN_IF_ACCOUNT_EXISTS,
                    ForgotPasswordResponse.builder()
                            .message(AuthMessages.PASSWORD_RESET_TOKEN_IF_ACCOUNT_EXISTS)
                            .build());
        }

        AuthUser user = userOpt.get();
        IssuedResetToken issued = issueResetToken(user);
        String rawToken = issued.rawToken();
        int expiryMinutes = issued.expiryMinutes();
        LocalDateTime expiresAt = issued.expiresAt();

        String resetLink = buildResetLink(rawToken);
        String emailBody = """
                Hello %s,

                We received a request to reset your Ayurvedaa password.
                Open this link to set a new password (valid for %d minutes):

                %s

                If you did not request this, you can ignore this email.
                """.formatted(user.getFullName(), expiryMinutes, resetLink);

        emailNotificationPublisher.sendEmail(
                user.getEmail(),
                "Ayurvedaa password reset",
                emailBody);

        log.info("Password reset email requested for user {}", user.getEmail());

        ForgotPasswordResponse.ForgotPasswordResponseBuilder responseBuilder = ForgotPasswordResponse.builder()
                .message(AuthMessages.PASSWORD_RESET_EMAIL_SENT)
                .expiresAt(expiresAt);

        if (resetPasswordProperties.isExposeToken()) {
            responseBuilder.resetToken(rawToken);
        }

        return ApiResponse.success(AuthMessages.PASSWORD_RESET_EMAIL_SENT, responseBuilder.build());
    }

    @Override
    public ApiResponse<Void> resetPassword(ResetPasswordRequest request) {
        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new BadRequestException(AuthMessages.NEW_PASSWORD_CONFIRM_MISMATCH);
        }

        PasswordResetToken resetToken = passwordResetTokenRepository
                .findByTokenHashAndUsedFalseAndDeletedFalse(hashToken(request.getToken()))
                .orElseThrow(() -> new BadRequestException(AuthMessages.INVALID_OR_EXPIRED_RESET_TOKEN));

        if (resetToken.getExpiresAt().isBefore(LocalDateTime.now())) {
            throw new BadRequestException(AuthMessages.INVALID_OR_EXPIRED_RESET_TOKEN);
        }

        AuthUser user = resetToken.getUser();
        if (Boolean.TRUE.equals(user.getDeleted()) || user.getStatus() != UserStatus.ACTIVE) {
            throw new ForbiddenException(AuthMessages.USER_ACCOUNT_NOT_ACTIVE);
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        authUserRepository.save(user);

        resetToken.setUsed(true);
        passwordResetTokenRepository.save(resetToken);
        passwordResetTokenRepository.invalidateActiveTokensForUser(user.getId());

        log.info("Password reset completed for user {}", user.getEmail());

        return ApiResponse.success(AuthMessages.PASSWORD_RESET_SUCCESSFUL, null);
    }

    @Override
    public ApiResponse<UserResponse> registerUser(RegisterUserRequest request) {
        AuthPrincipal principal = currentPrincipal();
        requireTenantAdmin(principal);

        Tenant tenant = tenantRepository.findById(principal.getTenantId())
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.TENANT_NOT_FOUND));

        if (Boolean.TRUE.equals(tenant.getDeleted()) || tenant.getStatus() != TenantStatus.ACTIVE) {
            throw new ForbiddenException(AuthMessages.TENANT_NOT_AVAILABLE_FOR_REGISTRATION);
        }
        if (Boolean.TRUE.equals(tenant.getPlatform())) {
            throw new BadRequestException(AuthMessages.CANNOT_ASSIGN_ROLE_ON_PLATFORM_TENANT);
        }

        String email = request.getEmail().trim().toLowerCase();

        if (authUserRepository.existsByTenantIdAndEmailIgnoreCaseAndDeletedFalse(tenant.getId(), email)) {
            throw new DuplicateResourceException(AuthMessages.USER_EXISTS_FOR_TENANT_EMAIL + email);
        }

        String userCode = request.getUserCode().trim();
        if (authUserRepository.existsByTenantIdAndUserCodeIgnoreCase(tenant.getId(), userCode)) {
            throw new DuplicateResourceException(AuthMessages.USER_CODE_ALREADY_EXISTS + userCode);
        }

        if (request.getProfession() == Profession.DOCTOR && request.getDoctorId() == null) {
            throw new BadRequestException(AuthMessages.DOCTOR_ID_REQUIRED_FOR_DOCTOR_USER);
        }

        TenantRole tenantRole = tenantRoleRepository
                .findByIdAndTenantIdAndDeletedFalse(request.getTenantRoleId(), tenant.getId())
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.TENANT_ROLE_NOT_FOUND));

        UserRole role = userRoleFromTenantRole(tenantRole);

        boolean hasPassword = StringUtils.hasText(request.getPassword());
        if (!hasPassword && role != UserRole.DOCTOR) {
            throw new BadRequestException(AuthMessages.PASSWORD_REQUIRED_FOR_USER);
        }

        AuthUser user = AuthUser.builder()
                .tenant(tenant)
                .email(email)
                .fullName(request.getFullName().trim())
                .mobileNumber(request.getMobileNumber().trim())
                .userCode(userCode)
                .profession(request.getProfession())
                .passwordHash(hasPassword ? passwordEncoder.encode(request.getPassword()) : null)
                .role(role)
                .tenantRole(tenantRole)
                .status(UserStatus.ACTIVE)
                .build();

        AuthUser saved = authUserRepository.saveAndFlush(user);
        if (request.getProfession() == Profession.DOCTOR) {
            doctorServiceClient.assignUserCodeToDoctor(request.getDoctorId(), saved.getUserCode());
        }
        List<String> pageCodes = pageAccessService.resolvePageCodes(saved);

        log.info("Registered user {} with role {} for tenant {}", email, role, tenant.getTenantCode());

        activityLogPublisher.record(
                "Settings",
                ActivityActionType.CREATED,
                "User " + email,
                null,
                role.name(),
                principal.getUserId(),
                principal.getEmail(),
                principal.getRole());

        return ApiResponse.success(
                AuthMessages.USER_REGISTERED_SUCCESSFULLY,
                authMapper.toUserResponse(saved, pageCodes));
    }

    @Override
    public ApiResponse<UserResponse> updateUser(UUID userId, UpdateUserRequest request) {
        AuthPrincipal principal = currentPrincipal();
        requireTenantAdmin(principal);

        AuthUser user = requireTenantUser(userId, principal.getTenantId());
        if (user.getRole() == UserRole.SUPER_ADMIN) {
            throw new BadRequestException(AuthMessages.CANNOT_MODIFY_SUPER_ADMIN);
        }

        if (StringUtils.hasText(request.getFullName())) {
            user.setFullName(request.getFullName().trim());
        }

        if (StringUtils.hasText(request.getUserCode())
                && !request.getUserCode().trim().equals(user.getUserCode())) {
            throw new BadRequestException(AuthMessages.USER_CODE_NOT_EDITABLE);
        }

        if (request.getProfession() != null) {
            user.setProfession(request.getProfession());
        }

        if (StringUtils.hasText(request.getEmail())) {
            String email = request.getEmail().trim().toLowerCase();
            if (!email.equalsIgnoreCase(user.getEmail())
                    && authUserRepository.existsByTenantIdAndEmailIgnoreCaseAndDeletedFalse(
                            principal.getTenantId(), email)) {
                throw new DuplicateResourceException(AuthMessages.USER_EXISTS_FOR_TENANT_EMAIL + email);
            }
            user.setEmail(email);
        }

        if (request.getRole() != null) {
            if (request.getRole() == UserRole.SUPER_ADMIN) {
                throw new BadRequestException(AuthMessages.CANNOT_CREATE_SUPER_ADMIN_VIA_TENANT_REGISTRATION);
            }
            user.setRole(request.getRole());
        }

        if (request.getTenantRoleId() != null || request.getRole() != null) {
            UserRole effectiveRole = user.getRole();
            TenantRole tenantRole = resolveTenantRoleForUser(
                    principal.getTenantId(), effectiveRole, request.getTenantRoleId());
            user.setTenantRole(tenantRole);
        }

        if (request.getStatus() != null) {
            user.setStatus(request.getStatus());
        }

        AuthUser saved = authUserRepository.save(user);
        List<String> pageCodes = pageAccessService.resolvePageCodes(saved);

        activityLogPublisher.record(
                "Settings",
                ActivityActionType.UPDATED,
                "User " + saved.getEmail(),
                null,
                saved.getRole().name(),
                principal.getUserId(),
                principal.getEmail(),
                principal.getRole());

        return ApiResponse.success(
                AuthMessages.USER_UPDATED_SUCCESSFULLY, authMapper.toUserResponse(saved, pageCodes));
    }

    @Override
    public ApiResponse<UserResponse> updateUserStatus(UUID userId, UpdateUserStatusRequest request) {
        AuthPrincipal principal = currentPrincipal();
        requireTenantAdmin(principal);

        AuthUser user = requireTenantUser(userId, principal.getTenantId());
        if (user.getRole() == UserRole.SUPER_ADMIN) {
            throw new BadRequestException(AuthMessages.CANNOT_MODIFY_SUPER_ADMIN);
        }

        user.setStatus(request.getStatus());
        AuthUser saved = authUserRepository.save(user);

        activityLogPublisher.record(
                "Settings",
                ActivityActionType.UPDATED,
                "User status " + saved.getEmail(),
                null,
                request.getStatus().name(),
                principal.getUserId(),
                principal.getEmail(),
                principal.getRole());

        return ApiResponse.success(
                AuthMessages.USER_STATUS_UPDATED_SUCCESSFULLY,
                authMapper.toUserResponse(saved, pageAccessService.resolvePageCodes(saved)));
    }

    @Override
    public ApiResponse<Void> deleteUser(UUID userId) {
        AuthPrincipal principal = currentPrincipal();
        requireTenantAdmin(principal);

        if (principal.getUserId().equals(userId)) {
            throw new BadRequestException(AuthMessages.CANNOT_DELETE_SELF);
        }

        AuthUser user = requireTenantUser(userId, principal.getTenantId());
        if (user.getRole() == UserRole.SUPER_ADMIN) {
            throw new BadRequestException(AuthMessages.CANNOT_MODIFY_SUPER_ADMIN);
        }

        user.setDeleted(true);
        user.setStatus(UserStatus.INACTIVE);
        authUserRepository.save(user);
        passwordResetTokenRepository.invalidateActiveTokensForUser(user.getId());

        activityLogPublisher.record(
                "Settings",
                ActivityActionType.DELETED,
                "User " + user.getEmail(),
                null,
                user.getRole().name(),
                principal.getUserId(),
                principal.getEmail(),
                principal.getRole());

        return ApiResponse.success(AuthMessages.USER_DELETED_SUCCESSFULLY, null);
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<UserResponse> getUserById(UUID userId) {
        AuthPrincipal principal = currentPrincipal();
        requireTenantAdmin(principal);

        AuthUser user = requireTenantUser(userId, principal.getTenantId());
        return ApiResponse.success(
                authMapper.toUserResponse(user, pageAccessService.resolvePageCodes(user)));
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<UserResponse> getCurrentUser() {
        AuthPrincipal principal = currentPrincipal();
        AuthUser user = authUserRepository.findByIdAndDeletedFalse(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.USER_NOT_FOUND));

        return ApiResponse.success(
                authMapper.toUserResponse(user, pageAccessService.resolvePageCodes(user)));
    }

    @Override
    public ApiResponse<UserResponse> updateProfile(UpdateProfileRequest request) {
        AuthPrincipal principal = currentPrincipal();
        AuthUser user = authUserRepository.findByIdAndDeletedFalse(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.USER_NOT_FOUND));

        if (StringUtils.hasText(request.getFullName())) {
            user.setFullName(request.getFullName().trim());
        }
        if(user.getRole() == UserRole.ADMIN && StringUtils.hasText(request.getPhotoUrl())){
            user.getTenant().setPhotoUrl(request.getPhotoUrl());
        }
        tenantRepository.save(user.getTenant());
        AuthUser saved = authUserRepository.save(user);
        return ApiResponse.success(
                AuthMessages.PROFILE_UPDATED_SUCCESSFULLY,
                authMapper.toUserResponse(saved, pageAccessService.resolvePageCodes(saved)));
    }

    @Override
    public ApiResponse<Void> changePassword(ChangePasswordRequest request) {
        if (!request.getNewPassword().equals(request.getConfirmPassword())) {
            throw new BadRequestException(AuthMessages.NEW_PASSWORD_CONFIRM_MISMATCH);
        }

        AuthPrincipal principal = currentPrincipal();
        AuthUser user = authUserRepository.findByIdAndDeletedFalse(principal.getUserId())
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.USER_NOT_FOUND));

        if (!passwordMatches(request.getCurrentPassword(), user.getPasswordHash())) {
            throw new BadRequestException(AuthMessages.CURRENT_PASSWORD_INCORRECT);
        }

        user.setPasswordHash(passwordEncoder.encode(request.getNewPassword()));
        authUserRepository.save(user);
        passwordResetTokenRepository.invalidateActiveTokensForUser(user.getId());

        log.info("Password changed for user {}", user.getEmail());
        return ApiResponse.success(AuthMessages.PASSWORD_CHANGED_SUCCESSFULLY, null);
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<List<UserResponse>> getUsersForCurrentTenant() {
        AuthPrincipal principal = currentPrincipal();
        requireTenantAdmin(principal);

        List<UserResponse> users = authUserRepository
                .findByTenantIdAndDeletedFalseOrderByCreatedAtDesc(principal.getTenantId())
                .stream()
                .map(user -> authMapper.toUserResponse(user, pageAccessService.resolvePageCodes(user)))
                .toList();

        log.info("Fetched {} users for tenant {}", users.size(), principal.getTenantCode());

        return ApiResponse.success(users);
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<UserResponse>> getUsersForCurrentTenantPaged(int page, int size) {
        AuthPrincipal principal = currentPrincipal();
        requireTenantAdmin(principal);

        int safePage = Math.max(page, 0);
        int safeSize = size <= 0 ? 20 : Math.min(size, 100);

        Page<AuthUser> result = authUserRepository.findByTenantIdAndDeletedFalse(
                principal.getTenantId(),
                PageRequest.of(safePage, safeSize, Sort.by(Sort.Direction.DESC, "createdAt")));

        List<UserResponse> content = result.getContent().stream()
                .map(user -> authMapper.toUserResponse(user, pageAccessService.resolvePageCodes(user)))
                .toList();

        PagedResponse<UserResponse> paged = PagedResponse.<UserResponse>builder()
                .content(content)
                .page(result.getNumber())
                .size(result.getSize())
                .totalElements(result.getTotalElements())
                .totalPages(result.getTotalPages())
                .build();

        return ApiResponse.success(paged);
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<TenantResponse> getCurrentTenant() {
        AuthPrincipal principal = currentPrincipal();
        Tenant tenant = tenantRepository.findById(principal.getTenantId())
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.TENANT_NOT_FOUND));

        if (Boolean.TRUE.equals(tenant.getDeleted())) {
            throw new ResourceNotFoundException(AuthMessages.TENANT_NOT_FOUND);
        }

        return ApiResponse.success(authMapper.toTenantResponse(tenant));
    }

    @Override
    @Transactional
    public ApiResponse<TenantResponse> updateCurrentTenantLogo(UpdateTenantLogoRequest request) {
        AuthPrincipal principal = currentPrincipal();
        requireTenantAdmin(principal);

        Tenant tenant = tenantRepository.findById(principal.getTenantId())
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.TENANT_NOT_FOUND));
        if (Boolean.TRUE.equals(tenant.getDeleted())) {
            throw new ResourceNotFoundException(AuthMessages.TENANT_NOT_FOUND);
        }

        String logo = request.getLogoUrl().trim();
        if (!logo.startsWith(PNG_DATA_URL_PREFIX)) {
            throw new BadRequestException(AuthMessages.TENANT_LOGO_MUST_BE_PNG);
        }
        if (logo.length() > MAX_TENANT_LOGO_DATA_URL_LENGTH) {
            throw new BadRequestException(AuthMessages.TENANT_LOGO_TOO_LARGE);
        }

        tenant.setLogoUrl(logo);
        Tenant saved = tenantRepository.save(tenant);
        return ApiResponse.success(
                AuthMessages.TENANT_LOGO_UPDATED_SUCCESSFULLY,
                authMapper.toTenantResponse(saved));
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<TokenValidationResponse> validateToken(String authorizationHeader) {
        if (authorizationHeader == null || !authorizationHeader.startsWith("Bearer ")) {
            return ApiResponse.success(TokenValidationResponse.builder().valid(false).build());
        }

        try {
            AuthPrincipal principal = jwtService.parseToken(authorizationHeader.substring(7));
            TokenValidationResponse response = TokenValidationResponse.builder()
                    .valid(true)
                    .userId(principal.getUserId())
                    .tenantId(principal.getTenantId())
                    .tenantCode(principal.getTenantCode())
                    .schemaName(principal.getSchemaName())
                    .email(principal.getEmail())
                    .role(principal.getRole())
                    .tenantRoleId(principal.getTenantRoleId())
                    .pageCodes(principal.getPageCodes())
                    .build();
            return ApiResponse.success(response);
        } catch (Exception ex) {
            log.info("Token validation failed: {}", ex.getMessage());
            return ApiResponse.success(TokenValidationResponse.builder().valid(false).build());
        }
    }

    private String buildResetLink(String rawToken) {
        String base = resetPasswordProperties.getResetLinkBaseUrl();
        if (!StringUtils.hasText(base)) {
            base = "http://localhost:3000/reset-password";
        }
        String separator = base.contains("?") ? "&" : "?";
        return base + separator + "token=" + rawToken;
    }

    private record IssuedResetToken(String rawToken, LocalDateTime expiresAt, int expiryMinutes) {
    }

    private IssuedResetToken issueResetToken(AuthUser user) {
        passwordResetTokenRepository.invalidateActiveTokensForUser(user.getId());

        String rawToken = UUID.randomUUID().toString().replace("-", "")
                + UUID.randomUUID().toString().replace("-", "");
        int expiryMinutes = Math.max(1, resetPasswordProperties.getExpiryMinutes());
        LocalDateTime expiresAt = LocalDateTime.now().plusMinutes(expiryMinutes);

        PasswordResetToken resetToken = PasswordResetToken.builder()
                .user(user)
                .tokenHash(hashToken(rawToken))
                .expiresAt(expiresAt)
                .used(false)
                .build();

        passwordResetTokenRepository.save(resetToken);
        return new IssuedResetToken(rawToken, expiresAt, expiryMinutes);
    }

    private Optional<AuthUser> resolveSuperAdminByEmail(String emailOrLogin) {
        String loginId = emailOrLogin.toLowerCase();
        return authUserRepository.findByRoleAndEmailIgnoreCaseAndDeletedFalse(
                UserRole.SUPER_ADMIN, loginId);
    }

    private Optional<AuthUser> resolveUserForTenant(UUID tenantId, String emailOrUserCode) {
        String loginId = emailOrUserCode.toLowerCase();
        Optional<AuthUser> byEmail = authUserRepository.findByTenantIdAndEmailIgnoreCaseAndDeletedFalse(tenantId, loginId);
        if (byEmail.isPresent()) {
            return byEmail;
        }
        return authUserRepository.findByTenantIdAndUserCodeIgnoreCaseAndDeletedFalse(tenantId, emailOrUserCode);
    }

    /**
     * Login without tenantCode: the clinic is derived from the email. Only accounts whose
     * password matches are considered; an active clinic is preferred when the same email
     * exists in several clinics. Multiple active matches are rejected as ambiguous.
     */
    private AuthUser resolveTenantUserByEmailAndPassword(String loginId, String password) {
        List<AuthUser> candidates = authUserRepository.findAllByEmailIgnoreCaseAndDeletedFalse(loginId).stream()
                .filter(u -> u.getRole() != UserRole.SUPER_ADMIN)
                .filter(u -> u.getTenant() != null && !Boolean.TRUE.equals(u.getTenant().getPlatform()))
                .filter(u -> passwordMatches(password, u.getPasswordHash()))
                .toList();

        if (candidates.isEmpty()) {
            throw new UnauthorizedException(AuthMessages.INVALID_CREDENTIALS);
        }

        List<AuthUser> active = candidates.stream()
                .filter(u -> !Boolean.TRUE.equals(u.getTenant().getDeleted())
                        && u.getTenant().getStatus() == TenantStatus.ACTIVE)
                .toList();

        if (active.size() > 1) {
            throw new BadRequestException(AuthMessages.TENANT_AMBIGUOUS_FOR_EMAIL);
        }
        if (active.size() == 1) {
            return active.get(0);
        }
        if (candidates.size() > 1) {
            throw new BadRequestException(AuthMessages.TENANT_AMBIGUOUS_FOR_EMAIL);
        }
        return candidates.get(0);
    }

    private AuthUser requireTenantUser(UUID userId, UUID tenantId) {
        return authUserRepository.findByIdAndTenantIdAndDeletedFalse(userId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.USER_NOT_FOUND));
    }

    private TenantRole resolveTenantRoleForRegistration(Tenant tenant, UUID tenantRoleId) {
        if (tenantRoleId == null) {
            throw new BadRequestException(AuthMessages.TENANT_ROLE_REQUIRED_FOR_NON_ADMIN);
        }
        return tenantRoleRepository
                .findByIdAndTenantIdAndDeletedFalse(tenantRoleId, tenant.getId())
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.TENANT_ROLE_NOT_FOUND));
    }

    /**
     * Maps the tenant role code to the base system role. Custom tenant roles without a matching
     * system role fall back to RECEPTIONIST; their access is governed by the tenant role's pages.
     * SUPER_ADMIN is never assignable.
     */
    private UserRole userRoleFromTenantRole(TenantRole tenantRole) {
        String code = tenantRole.getRoleCode();
        if (TenantBootstrapService.HOSPITAL_ADMIN_ROLE_CODE.equalsIgnoreCase(code)) {
            return UserRole.ADMIN;
        }
        return Arrays.stream(UserRole.values())
                .filter(r -> r != UserRole.SUPER_ADMIN && r.name().equalsIgnoreCase(code))
                .findFirst()
                .orElse(UserRole.RECEPTIONIST);
    }

    private TenantRole resolveTenantRoleForUser(UUID tenantId, UserRole role, UUID tenantRoleId) {
        Tenant tenant = tenantRepository.findById(tenantId)
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.TENANT_NOT_FOUND));

        if (role == UserRole.ADMIN) {
            if (tenantRoleId != null) {
                return tenantRoleRepository
                        .findByIdAndTenantIdAndDeletedFalse(tenantRoleId, tenantId)
                        .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.TENANT_ROLE_NOT_FOUND));
            }
            return tenantRoleRepository
                    .findByTenantIdAndRoleCodeIgnoreCaseAndDeletedFalse(
                            tenantId, TenantBootstrapService.HOSPITAL_ADMIN_ROLE_CODE)
                    .orElseGet(() -> tenantBootstrapService.ensureHospitalAdminRole(tenant));
        }

        if (tenantRoleId == null) {
            throw new BadRequestException(AuthMessages.TENANT_ROLE_REQUIRED_FOR_NON_ADMIN);
        }
        return tenantRoleRepository
                .findByIdAndTenantIdAndDeletedFalse(tenantRoleId, tenantId)
                .orElseThrow(() -> new ResourceNotFoundException(AuthMessages.TENANT_ROLE_NOT_FOUND));
    }

    private Tenant resolveHospitalTenant(String tenantCode) {
        if (tenantCode == null || tenantCode.isBlank()) {
            throw new BadRequestException(AuthMessages.TENANT_REQUIRED_FOR_HOSPITAL_LOGIN);
        }
        String code = tenantCode.trim().toUpperCase();
        Tenant tenant = tenantRepository.findByTenantCodeIgnoreCaseAndDeletedFalse(code)
                .orElseThrow(() -> new ResourceNotFoundException(
                        AuthMessages.TENANT_NOT_FOUND_WITH_CODE + code));
        if (Boolean.TRUE.equals(tenant.getPlatform())) {
            throw new BadRequestException(AuthMessages.HOSPITAL_LOGIN_CANNOT_USE_PLATFORM_TENANT);
        }
        return tenant;
    }

    /** Users created without a password (doctors) have a null hash and cannot log in until they set one. */
    private boolean passwordMatches(String rawPassword, String passwordHash) {
        return passwordHash != null && passwordEncoder.matches(rawPassword, passwordHash);
    }

    private String hashToken(String rawToken) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashed = digest.digest(rawToken.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashed);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }

    private AuthPrincipal currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !(authentication.getPrincipal() instanceof AuthPrincipal principal)) {
            throw new UnauthorizedException(AppConstants.AUTHENTICATION_REQUIRED);
        }
        if (TenantContext.getTenantId() == null) {
            TenantContext.set(
                    principal.getTenantId(), principal.getTenantCode(), principal.getSchemaName());
        }
        return principal;
    }

    private void requireTenantAdmin(AuthPrincipal principal) {
        if (!UserRole.ADMIN.name().equals(principal.getRole())
                && !UserRole.SUPER_ADMIN.name().equals(principal.getRole())) {
            throw new ForbiddenException(AuthMessages.ONLY_ADMIN_ALLOWED);
        }
    }

}
