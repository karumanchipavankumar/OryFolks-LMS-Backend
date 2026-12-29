package com.oryfolks.lms_backend.event;

import com.oryfolks.lms_backend.service.NotificationService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
public class NotificationEventListener {

    @Autowired
    private NotificationService notificationService;

    @Autowired
    private com.oryfolks.lms_backend.repository.UserRepository userRepository;

    @Async
    @EventListener
    public void handleNotificationEvent(NotificationEvent event) {
        System.out.println("NotificationEventListener: Delivering direct notification: recipientId=" + event.getRecipientId() + ", type=" + event.getType() + ", title=" + event.getTitle());
        notificationService.createNotification(
                event.getRecipientId(),
                event.getType(),
                event.getTitle(),
                event.getMessage(),
                event.getRelatedEntityId()
        );
    }

    @Async
    @EventListener
    public void handleManagerNotificationEvent(ManagerNotificationEvent event) {
        System.out.println("NotificationEventListener: Received ManagerNotificationEvent: type=" + event.getType() + ", title=" + event.getTitle());
        java.util.List<com.oryfolks.lms_backend.entity.User> managers = userRepository.findAllManagers();
        System.out.println("NotificationEventListener: Found " + (managers != null ? managers.size() : 0) + " manager(s) to notify.");
        deliverToUniqueRecipients(managers, event.getType(), event.getTitle(), event.getMessage(), event.getRelatedEntityId());
    }

    @Async
    @EventListener
    public void handleAdminNotificationEvent(AdminNotificationEvent event) {
        System.out.println("NotificationEventListener: Received AdminNotificationEvent: type=" + event.getType() + ", title=" + event.getTitle());
        java.util.List<com.oryfolks.lms_backend.entity.User> admins = userRepository.findAllAdmins();
        System.out.println("NotificationEventListener: Found " + (admins != null ? admins.size() : 0) + " admin(s) to notify.");
        deliverToUniqueRecipients(admins, event.getType(), event.getTitle(), event.getMessage(), event.getRelatedEntityId());
    }

    private void deliverToUniqueRecipients(
            java.util.List<com.oryfolks.lms_backend.entity.User> recipients,
            com.oryfolks.lms_backend.entity.NotificationType type,
            String title,
            String message,
            Long relatedEntityId) {
        if (recipients == null) {
            return;
        }
        java.util.Set<Long> seenRecipientIds = new java.util.HashSet<>();
        for (com.oryfolks.lms_backend.entity.User recipient : recipients) {
            if (recipient == null || recipient.getId() == null || !seenRecipientIds.add(recipient.getId())) {
                continue;
            }
            notificationService.createNotification(
                    recipient.getId(),
                    type,
                    title,
                    message,
                    relatedEntityId
            );
        }
    }
}
