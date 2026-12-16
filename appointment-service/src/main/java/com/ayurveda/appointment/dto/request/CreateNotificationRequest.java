package com.ayurveda.appointment.dto.request;

import com.ayurveda.appointment.enums.NotificationPriority;
import com.ayurveda.appointment.enums.NotificationType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.UUID;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateNotificationRequest {

    private UUID recipientUserId;

    @Size(max = 50)
    private String recipientUserCode;

    @Size(max = 150)
    private String recipientUserName;

    @Size(max = 50)
    private String recipientRole;

    @NotBlank(message = "Title is required")
    @Size(max = 200)
    private String title;

    @NotBlank(message = "Message is required")
    private String message;

    @NotNull(message = "Notification type is required")
    private NotificationType type;

    private NotificationPriority priority;

    private UUID referenceId;

    @Size(max = 50)
    private String referenceType;

}
