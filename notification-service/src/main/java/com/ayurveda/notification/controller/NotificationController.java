package com.ayurveda.notification.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.ayurveda.common.ApiResponse;
import com.ayurveda.notification.dto.request.CreateNotificationRequest;
import com.ayurveda.notification.dto.request.RegisterDeviceTokenRequest;
import com.ayurveda.notification.dto.request.SendEmailRequest;
import com.ayurveda.notification.dto.response.EmailSendResponse;
import com.ayurveda.notification.dto.response.NotificationResponse;
import com.ayurveda.notification.dto.response.UnreadCountResponse;
import com.ayurveda.notification.enums.NotificationType;
import com.ayurveda.notification.service.DeviceTokenService;
import com.ayurveda.notification.service.EmailService;
import com.ayurveda.notification.service.NotificationService;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@Tag(name = "Notifications", description = "In-app notification APIs")
@RestController
@RequestMapping("/api/v1/notifications")
@RequiredArgsConstructor
@Validated
public class NotificationController {

    private final NotificationService notificationService;
    private final EmailService emailService;
    private final DeviceTokenService deviceTokenService;

    @Operation(summary = "Send an email (internal / service-to-service)",
            description = "SMTP failures are soft: HTTP 200 with deliveryStatus FAILED/SKIPPED. Never fails business callers.")
    @PostMapping("/email")
    public ResponseEntity<ApiResponse<EmailSendResponse>> sendEmail(
            @Valid @RequestBody SendEmailRequest request) {
        return ResponseEntity.ok(emailService.sendEmail(request));
    }

    @Operation(summary = "Create notification")
    @PostMapping
    public ResponseEntity<ApiResponse<NotificationResponse>> createNotification(
            @Valid @RequestBody CreateNotificationRequest request) {

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(notificationService.createNotification(request));
    }

    @Operation(
            summary = "List notifications for a user",
            description = "Filter by unreadOnly and type (APPOINTMENT, BILLING, MEDICINE, THERAPY, SYSTEM, GENERAL).")
    @GetMapping
    public ResponseEntity<ApiResponse<List<NotificationResponse>>> getNotifications(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) String userCode,
            @RequestParam(required = false) String roleId,
            @RequestParam(required = false) Boolean unreadOnly,
            @RequestParam(required = false) NotificationType type) {

        return ResponseEntity.ok(notificationService.getNotifications(userId, userCode, roleId, unreadOnly, type));
    }

    @Operation(summary = "Unread notification count for a user and/or role")
    @GetMapping("/unread-count")
    public ResponseEntity<ApiResponse<UnreadCountResponse>> getUnreadCount(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) String userCode,
            @RequestParam(required = false) String roleId) {
        return ResponseEntity.ok(notificationService.getUnreadCount(userId, userCode, roleId));
    }

    @Operation(summary = "Get notification by id")
    @GetMapping("/{notificationId}")
    public ResponseEntity<ApiResponse<NotificationResponse>> getNotificationById(
            @PathVariable UUID notificationId) {

        return ResponseEntity.ok(notificationService.getNotificationById(notificationId));
    }

    @Operation(summary = "Mark notification as read")
    @PutMapping("/{notificationId}/read")
    public ResponseEntity<ApiResponse<NotificationResponse>> markAsRead(
            @PathVariable UUID notificationId,
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) String roleId) {

        return ResponseEntity.ok(notificationService.markAsRead(notificationId, userId, roleId));
    }

    @Operation(summary = "Mark all notifications as read for a user and/or role")
    @PutMapping("/read-all")
    public ResponseEntity<ApiResponse<Void>> markAllAsRead(
            @RequestParam(required = false) UUID userId,
            @RequestParam(required = false) String userCode,
            @RequestParam(required = false) String roleId) {
        return ResponseEntity.ok(notificationService.markAllAsRead(userId, userCode, roleId));
    }

    @Operation(summary = "Soft delete notification")
    @DeleteMapping("/{notificationId}")
    public ResponseEntity<ApiResponse<Void>> deleteNotification(@PathVariable UUID notificationId) {
        return ResponseEntity.ok(notificationService.deleteNotification(notificationId));
    }

    @Operation(summary = "Register FCM device token for push notifications",
            description = "Call from the mobile/web client after obtaining an FCM token. Re-registering the same token moves it to the given user.")
    @PostMapping("/device-tokens")
    public ResponseEntity<ApiResponse<Void>> registerDeviceToken(
            @Valid @RequestBody RegisterDeviceTokenRequest request) {
        return ResponseEntity.ok(deviceTokenService.registerDeviceToken(request));
    }

    @Operation(summary = "Remove FCM device token (e.g., on logout)")
    @DeleteMapping("/device-tokens/{token}")
    public ResponseEntity<ApiResponse<Void>> removeDeviceToken(@PathVariable String token) {
        return ResponseEntity.ok(deviceTokenService.removeDeviceToken(token));
    }

}
