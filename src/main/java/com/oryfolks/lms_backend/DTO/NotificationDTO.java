package com.oryfolks.lms_backend.DTO;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.oryfolks.lms_backend.entity.NotificationType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.ZonedDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class NotificationDTO {
    private Long id;
    private Long recipientId;
    private NotificationType type;
    private String title;
    private String message;
    private Long relatedEntityId;
    private boolean isRead;
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd'T'HH:mm:ssXXX", timezone = "Asia/Kolkata")
    private ZonedDateTime createdAt;
}
