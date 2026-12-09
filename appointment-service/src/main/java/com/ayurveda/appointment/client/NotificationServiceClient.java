package com.ayurveda.appointment.client;

import com.ayurveda.appointment.dto.request.CreateNotificationRequest;
import com.ayurveda.appointment.dto.response.NotificationResponse;
import com.ayurveda.common.ApiResponse;
import jakarta.validation.Valid;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;

@FeignClient(name = "notification-service", url = "${services.notification.url}")
public interface NotificationServiceClient {

    @PostMapping("/api/v1/notifications")
    void createNotification(@Valid @RequestBody CreateNotificationRequest request);
}
