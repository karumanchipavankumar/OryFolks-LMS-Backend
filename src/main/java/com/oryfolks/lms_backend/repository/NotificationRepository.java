package com.oryfolks.lms_backend.repository;

import com.oryfolks.lms_backend.entity.Notification;
import com.oryfolks.lms_backend.entity.NotificationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {
    
    List<Notification> findTop10ByRecipientIdOrderByCreatedAtDesc(Long recipientId);

    List<Notification> findTop10ByRecipientIdOrderByCreatedAtDescIdDesc(Long recipientId);

    Page<Notification> findByRecipientIdOrderByCreatedAtDesc(Long recipientId, Pageable pageable);

    Page<Notification> findByRecipientIdOrderByCreatedAtDescIdDesc(Long recipientId, Pageable pageable);
    
    long countByRecipientIdAndIsReadFalse(Long recipientId);
    
    List<Notification> findByRecipientIdAndIsReadFalse(Long recipientId);

    void deleteByRecipientId(Long recipientId);

    void deleteByCreatedAtBefore(java.time.LocalDateTime expiryDate);

    @Query("SELECT COUNT(n) > 0 FROM Notification n WHERE n.recipientId = :recipientId AND n.type = :type AND n.relatedEntityId = :relatedEntityId AND n.message = :message AND n.createdAt >= :since")
    boolean existsRecentNotificationWithMessage(
            @Param("recipientId") Long recipientId,
            @Param("type") NotificationType type,
            @Param("relatedEntityId") Long relatedEntityId,
            @Param("message") String message,
            @Param("since") LocalDateTime since
    );

    @Query("SELECT COUNT(n) > 0 FROM Notification n WHERE n.recipientId = :recipientId AND n.type = :type AND n.relatedEntityId = :relatedEntityId AND n.createdAt >= :since")
    boolean existsRecentNotification(
            @Param("recipientId") Long recipientId,
            @Param("type") NotificationType type,
            @Param("relatedEntityId") Long relatedEntityId,
            @Param("since") LocalDateTime since
    );

    @Query("SELECT COUNT(n) > 0 FROM Notification n WHERE n.recipientId = :recipientId AND n.type = :type AND n.title = :title AND n.createdAt >= :since")
    boolean existsRecentNotificationWithoutEntity(
            @Param("recipientId") Long recipientId,
            @Param("type") NotificationType type,
            @Param("title") String title,
            @Param("since") LocalDateTime since
    );
}
