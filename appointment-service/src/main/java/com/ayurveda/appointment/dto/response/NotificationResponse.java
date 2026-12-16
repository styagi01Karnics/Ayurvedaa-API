package com.ayurveda.appointment.dto.response;

import com.ayurveda.appointment.enums.NotificationPriority;
import com.ayurveda.appointment.enums.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NotificationResponse {

    private UUID id;
    private UUID recipientUserId;
    private String recipientUserCode;
    private String recipientUserName;
    private String recipientRole;
    private String title;
    private String message;
    private NotificationType type;
    private NotificationPriority priority;
    private UUID referenceId;
    private String referenceType;
    private Boolean read;
    private LocalDateTime readAt;
    private LocalDateTime createdAt;

}
