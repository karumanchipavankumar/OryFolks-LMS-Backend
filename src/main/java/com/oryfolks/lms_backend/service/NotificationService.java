package com.oryfolks.lms_backend.service;

import com.oryfolks.lms_backend.DTO.NotificationDTO;
import com.oryfolks.lms_backend.entity.Notification;
import com.oryfolks.lms_backend.entity.NotificationType;
import com.oryfolks.lms_backend.repository.NotificationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Collectors;

@Service
@Transactional
public class NotificationService {

    static final int RETENTION_DAYS = 15;
    static final java.time.ZoneId IST_ZONE = java.time.ZoneId.of("Asia/Kolkata");

    @Autowired
    private NotificationRepository notificationRepository;

    @Autowired(required = false)
    private PlatformTransactionManager transactionManager;

    private <T> T executeInNewTransaction(Supplier<T> action) {
        if (transactionManager == null) {
            return action.get();
        }
        TransactionTemplate tt = new TransactionTemplate(transactionManager);
        tt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return tt.execute(status -> action.get());
    }

    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public synchronized void createNotification(Long recipientId, NotificationType type, String title, String message, Long relatedEntityId) {
        if (recipientId == null) {
            return;
        }

        executeInNewTransaction(() -> {
            // Deduplication: prevent duplicate in-app notifications recorded for the same event
            java.time.LocalDateTime threshold = java.time.LocalDateTime.now(java.time.ZoneOffset.UTC).minusSeconds(60);
            if (relatedEntityId != null) {
                boolean isDuplicate = (type == NotificationType.DEADLINE_MISSED)
                        ? notificationRepository.existsRecentNotificationWithMessage(recipientId, type, relatedEntityId, message, threshold)
                        : notificationRepository.existsRecentNotification(recipientId, type, relatedEntityId, threshold);
                if (isDuplicate) {
                    System.out.println("NotificationService: Suppressing duplicate notification for recipientId=" + recipientId + ", type=" + type + ", relatedEntityId=" + relatedEntityId);
                    return null;
                }
            } else {
                if (notificationRepository.existsRecentNotificationWithoutEntity(recipientId, type, title, threshold)) {
                    System.out.println("NotificationService: Suppressing duplicate notification for recipientId=" + recipientId + ", type=" + type + ", title=" + title);
                    return null;
                }
            }

            Notification notification = new Notification();
            notification.setRecipientId(recipientId);
            notification.setType(type);
            notification.setTitle(title);
            notification.setMessage(message);
            notification.setRelatedEntityId(relatedEntityId);
            notification.setRead(false);
            notification.setCreatedAt(java.time.LocalDateTime.now(java.time.ZoneOffset.UTC));
            notificationRepository.save(notification);
            return null;
        });
    }

    public List<NotificationDTO> getLatestNotifications(Long recipientId) {
        return notificationRepository.findTop10ByRecipientIdOrderByCreatedAtDescIdDesc(recipientId)
                .stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    public Page<NotificationDTO> getAllNotifications(Long recipientId, Pageable pageable) {
        return notificationRepository.findByRecipientIdOrderByCreatedAtDescIdDesc(recipientId, pageable)
                .map(this::mapToDTO);
    }

    public long getUnreadCount(Long recipientId) {
        return notificationRepository.countByRecipientIdAndIsReadFalse(recipientId);
    }

    public void markAsRead(Long notificationId, Long recipientId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new RuntimeException("Notification not found"));
        
        if (!notification.getRecipientId().equals(recipientId)) {
            throw new RuntimeException("Unauthorized");
        }
        
        notification.setRead(true);
        notificationRepository.save(notification);
    }

    public void markAllAsRead(Long recipientId) {
        List<Notification> unreadNotifications = notificationRepository.findByRecipientIdAndIsReadFalse(recipientId);
        for (Notification n : unreadNotifications) {
            n.setRead(true);
        }
        notificationRepository.saveAll(unreadNotifications);
    }

    public void deleteNotification(Long notificationId, Long recipientId) {
        Notification notification = notificationRepository.findById(notificationId)
                .orElseThrow(() -> new RuntimeException("Notification not found"));
        
        if (!notification.getRecipientId().equals(recipientId)) {
            throw new RuntimeException("Unauthorized");
        }
        
        notificationRepository.delete(notification);
    }

    public void deleteAllNotifications(Long recipientId) {
        notificationRepository.deleteByRecipientId(recipientId);
    }

    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0 0 * * *", zone = "Asia/Kolkata") // Run at midnight IST every day
    public void autoDeleteOldNotifications() {
        java.time.LocalDate todayIst = java.time.LocalDate.now(IST_ZONE);
        notificationRepository.deleteByCreatedAtBefore(computeRetentionCutoffUtc(todayIst));
    }

    /**
     * Retains notifications for {@link #RETENTION_DAYS} calendar days in IST and deletes
     * everything created before {@code runDateIst.minusDays(RETENTION_DAYS - 1)} at 00:00 IST
     * (so a notification from day N - 15 is deleted when the day N midnight job runs).
     */
    java.time.LocalDateTime computeRetentionCutoffUtc(java.time.LocalDate runDateIst) {
        return runDateIst.minusDays(RETENTION_DAYS - 1)
                .atStartOfDay(IST_ZONE)
                .withZoneSameInstant(java.time.ZoneOffset.UTC)
                .toLocalDateTime();
    }

    @Autowired
    private com.oryfolks.lms_backend.repository.EmployeeCourseRepository employeeCourseRepository;

    @Autowired
    private com.oryfolks.lms_backend.repository.CourseRepository courseRepository;

    @Autowired
    private com.oryfolks.lms_backend.repository.UserRepository userRepository;

    @Autowired
    private org.springframework.context.ApplicationEventPublisher eventPublisher;

    @org.springframework.scheduling.annotation.Scheduled(cron = "0 0 1 * * *", zone = "Asia/Kolkata") // Run at 1 AM IST every day
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public void checkMissedDeadlines() {
        java.time.LocalDate today = java.time.LocalDate.now(IST_ZONE);
        List<com.oryfolks.lms_backend.entity.EmployeeCourse> courses = employeeCourseRepository.findAll();
        Set<String> notifiedEmployeeCourses = new HashSet<>();

        for (com.oryfolks.lms_backend.entity.EmployeeCourse ec : courses) {
            if (ec.getDeadline() != null && ec.getDeadline().isBefore(today) && !"COMPLETED".equals(ec.getStatus()) && !ec.isReminderSent()) {
                boolean claimed = Boolean.TRUE.equals(executeInNewTransaction(
                        () -> employeeCourseRepository.markReminderSentIfPending(ec.getId()) > 0));
                if (!claimed) {
                    continue;
                }

                String pairKey = ec.getEmployeeId() + ":" + ec.getCourseId();
                if (!notifiedEmployeeCourses.add(pairKey)) {
                    continue;
                }

                com.oryfolks.lms_backend.entity.Course course = courseRepository.findById(ec.getCourseId()).orElse(null);
                String courseTitle = course != null ? course.getTitle() : "a course";

                com.oryfolks.lms_backend.entity.User employee = userRepository.findById(ec.getEmployeeId()).orElse(null);
                String empName = employee != null ? employee.getUsername() : "An employee";

                eventPublisher.publishEvent(new com.oryfolks.lms_backend.event.ManagerNotificationEvent(
                        this,
                        NotificationType.DEADLINE_MISSED,
                        "Course Deadline Missed",
                        empName + " has missed the deadline for '" + courseTitle + "'",
                        ec.getCourseId()
                ));
            }
        }
    }

    private NotificationDTO mapToDTO(Notification notification) {
        java.time.LocalDateTime ldt = notification.getCreatedAt();
        java.time.ZonedDateTime zdt = (ldt != null)
                ? ldt.atZone(java.time.ZoneOffset.UTC).withZoneSameInstant(IST_ZONE)
                : java.time.ZonedDateTime.now(IST_ZONE);
        return new NotificationDTO(
                notification.getId(),
                notification.getRecipientId(),
                notification.getType(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getRelatedEntityId(),
                notification.isRead(),
                zdt
        );
    }
}
