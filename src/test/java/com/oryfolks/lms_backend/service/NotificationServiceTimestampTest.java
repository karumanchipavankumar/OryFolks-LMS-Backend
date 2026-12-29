package com.oryfolks.lms_backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import com.oryfolks.lms_backend.DTO.NotificationDTO;
import com.oryfolks.lms_backend.entity.Course;
import com.oryfolks.lms_backend.entity.EmployeeCourse;
import com.oryfolks.lms_backend.entity.Notification;
import com.oryfolks.lms_backend.entity.NotificationType;
import com.oryfolks.lms_backend.entity.User;
import com.oryfolks.lms_backend.event.ManagerNotificationEvent;
import com.oryfolks.lms_backend.event.NotificationEventListener;
import com.oryfolks.lms_backend.repository.CourseRepository;
import com.oryfolks.lms_backend.repository.EmployeeCourseRepository;
import com.oryfolks.lms_backend.repository.NotificationRepository;
import com.oryfolks.lms_backend.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
public class NotificationServiceTimestampTest {

    @Mock
    private NotificationRepository notificationRepository;

    @Mock
    private EmployeeCourseRepository employeeCourseRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ApplicationEventPublisher eventPublisher;

    @InjectMocks
    private NotificationService notificationService;

    @Test
    void mapToDTOConvertsUtcDatabaseTimestampToIstWithCorrectOffset() throws Exception {
        // DB row created at 17:25:45 IST is stored in UTC as 11:55:45
        Notification n = new Notification();
        n.setId(784L);
        n.setRecipientId(24L);
        n.setType(NotificationType.COURSE_ASSIGNMENT_CONFIRMATION);
        n.setTitle("Course Assignment Confirmation");
        n.setMessage("Assigned course");
        n.setRead(false);
        n.setCreatedAt(LocalDateTime.of(2026, 12, 8, 11, 55, 45));

        when(notificationRepository.findTop10ByRecipientIdOrderByCreatedAtDescIdDesc(24L))
                .thenReturn(List.of(n));

        List<NotificationDTO> result = notificationService.getLatestNotifications(24L);
        assertEquals(1, result.size());

        NotificationDTO dto = result.get(0);
        assertEquals(ZoneId.of("Asia/Kolkata"), dto.getCreatedAt().getZone());
        assertEquals(17, dto.getCreatedAt().getHour());
        assertEquals(25, dto.getCreatedAt().getMinute());
        assertEquals(45, dto.getCreatedAt().getSecond());

        ObjectMapper mapper = new ObjectMapper().registerModule(new JavaTimeModule());
        String json = mapper.writeValueAsString(dto);
        assertTrue(json.contains("\"createdAt\":\"2026-12-08T17:25:45+05:30\""),
                "Expected IST +05:30 JSON timestamp, got: " + json);
    }

    @Test
    void createNotificationStoresUtcTimestampRegardlessOfJvmTimezone() {
        when(notificationRepository.existsRecentNotification(any(), any(), any(), any())).thenReturn(false);

        Instant before = Instant.now().minusSeconds(2);
        notificationService.createNotification(
                24L,
                NotificationType.ENROLLMENT_REQUEST_RECEIVED,
                "Enrollment Request",
                "Employee requested enrollment",
                101L
        );
        Instant after = Instant.now().plusSeconds(2);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());

        LocalDateTime savedLdt = captor.getValue().getCreatedAt();
        assertNotNull(savedLdt);
        Instant interpretedAsUtc = savedLdt.toInstant(ZoneOffset.UTC);
        assertFalse(interpretedAsUtc.isBefore(before), "Saved timestamp should represent UTC instant >= before");
        assertFalse(interpretedAsUtc.isAfter(after), "Saved timestamp should represent UTC instant <= after");
    }

    @Test
    void retentionCutoffOnDec11DeletesAllNov26NotificationsAndKeepsNov27() {
        LocalDate dec11 = LocalDate.of(2026, 12, 11);
        LocalDateTime cutoffDec11Utc = notificationService.computeRetentionCutoffUtc(dec11);

        // Cutoff for 11 Dec midnight IST is 27 Nov 00:00:00 IST = 26 Nov 18:30:00 UTC
        assertEquals(LocalDateTime.of(2026, 11, 26, 18, 30, 0), cutoffDec11Utc);

        // Notification created on 26 Nov at 05:30:00 IST (= 26 Nov 00:00:00 UTC) -> deleted on 11 Dec
        LocalDateTime nov26MorningUtc = ZonedDateTime.of(2026, 11, 26, 5, 30, 0, 0, ZoneId.of("Asia/Kolkata"))
                .withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        assertTrue(nov26MorningUtc.isBefore(cutoffDec11Utc));

        // Notification created on 26 Nov at 23:59:59 IST (= 26 Nov 18:29:59 UTC) -> deleted on 11 Dec
        LocalDateTime nov26EndOfDayUtc = ZonedDateTime.of(2026, 11, 26, 23, 59, 59, 0, ZoneId.of("Asia/Kolkata"))
                .withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        assertTrue(nov26EndOfDayUtc.isBefore(cutoffDec11Utc));

        // Notification created on 27 Nov at 00:00:00 IST (= 26 Nov 18:30:00 UTC) -> retained on 11 Dec, deleted on 12 Dec
        LocalDateTime nov27StartOfDayUtc = ZonedDateTime.of(2026, 11, 27, 0, 0, 0, 0, ZoneId.of("Asia/Kolkata"))
                .withZoneSameInstant(ZoneOffset.UTC).toLocalDateTime();
        assertFalse(nov27StartOfDayUtc.isBefore(cutoffDec11Utc));

        LocalDateTime cutoffDec12Utc = notificationService.computeRetentionCutoffUtc(LocalDate.of(2026, 12, 12));
        assertTrue(nov27StartOfDayUtc.isBefore(cutoffDec12Utc));
    }

    @Test
    void autoDeleteOldNotificationsInvokesRepositoryWithCutoffBeforeStartOfDayMinus14() {
        notificationService.autoDeleteOldNotifications();

        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(notificationRepository).deleteByCreatedAtBefore(captor.capture());

        LocalDateTime expected = notificationService.computeRetentionCutoffUtc(LocalDate.now(ZoneId.of("Asia/Kolkata")));
        assertEquals(expected, captor.getValue());
    }

    @Test
    void checkMissedDeadlinesClaimsAtomicallyAndSkipsAlreadyClaimedOrDuplicatePairs() {
        EmployeeCourse ec1 = new EmployeeCourse();
        ec1.setId(76L);
        ec1.setEmployeeId(16L);
        ec1.setCourseId(42L);
        ec1.setStatus("NOT_STARTED");
        ec1.setReminderSent(false);
        ec1.setDeadline(LocalDate.now(NotificationService.IST_ZONE).minusDays(1));

        EmployeeCourse ecAlreadyClaimed = new EmployeeCourse();
        ecAlreadyClaimed.setId(77L);
        ecAlreadyClaimed.setEmployeeId(17L);
        ecAlreadyClaimed.setCourseId(42L);
        ecAlreadyClaimed.setStatus("NOT_STARTED");
        ecAlreadyClaimed.setReminderSent(false);
        ecAlreadyClaimed.setDeadline(LocalDate.now(NotificationService.IST_ZONE).minusDays(1));

        Course course = new Course();
        course.setId(42L);
        course.setTitle("Phishing Awareness Training");

        User emp = new User();
        emp.setId(16L);
        emp.setUsername("m.sathveeka");

        when(employeeCourseRepository.findAll()).thenReturn(List.of(ec1, ecAlreadyClaimed));
        when(employeeCourseRepository.markReminderSentIfPending(76L)).thenReturn(1);
        when(employeeCourseRepository.markReminderSentIfPending(77L)).thenReturn(0); // Claimed by another instance
        when(courseRepository.findById(42L)).thenReturn(Optional.of(course));
        when(userRepository.findById(16L)).thenReturn(Optional.of(emp));

        notificationService.checkMissedDeadlines();

        ArgumentCaptor<ManagerNotificationEvent> eventCaptor = ArgumentCaptor.forClass(ManagerNotificationEvent.class);
        verify(eventPublisher, times(1)).publishEvent(eventCaptor.capture());
        assertEquals(NotificationType.DEADLINE_MISSED, eventCaptor.getValue().getType());
        assertEquals("m.sathveeka has missed the deadline for 'Phishing Awareness Training'", eventCaptor.getValue().getMessage());
        assertEquals(42L, eventCaptor.getValue().getRelatedEntityId());
    }

    @Test
    void createNotificationForDeadlineMissedDeduplicatesByMessageAndAllowsDistinctEmployeesOnSameCourse() {
        String msg1 = "m.sathveeka has missed the deadline for 'Phishing Awareness Training'";
        String msg2 = "p.rahulvinay has missed the deadline for 'Phishing Awareness Training'";

        when(notificationRepository.existsRecentNotificationWithMessage(
                eq(24L), eq(NotificationType.DEADLINE_MISSED), eq(42L), eq(msg1), any()))
                .thenReturn(true);
        when(notificationRepository.existsRecentNotificationWithMessage(
                eq(24L), eq(NotificationType.DEADLINE_MISSED), eq(42L), eq(msg2), any()))
                .thenReturn(false);

        notificationService.createNotification(24L, NotificationType.DEADLINE_MISSED, "Course Deadline Missed", msg1, 42L);
        notificationService.createNotification(24L, NotificationType.DEADLINE_MISSED, "Course Deadline Missed", msg2, 42L);

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository, times(1)).save(captor.capture());
        assertEquals(msg2, captor.getValue().getMessage());
    }

    @Test
    void notificationEventListenerDeduplicatesManagerRecipientsById() {
        User mgr1a = new User();
        mgr1a.setId(24L);
        User mgr1b = new User();
        mgr1b.setId(24L);
        User mgr2 = new User();
        mgr2.setId(36L);

        NotificationService mockNotifSvc = mock(NotificationService.class);
        UserRepository mockUserRepo = mock(UserRepository.class);
        NotificationEventListener listener = new NotificationEventListener();
        ReflectionTestUtils.setField(listener, "notificationService", mockNotifSvc);
        ReflectionTestUtils.setField(listener, "userRepository", mockUserRepo);

        when(mockUserRepo.findAllManagers()).thenReturn(List.of(mgr1a, mgr1b, mgr2));

        listener.handleManagerNotificationEvent(new ManagerNotificationEvent(
                this, NotificationType.DEADLINE_MISSED, "Course Deadline Missed", "msg", 42L));

        verify(mockNotifSvc, times(1)).createNotification(eq(24L), eq(NotificationType.DEADLINE_MISSED), eq("Course Deadline Missed"), eq("msg"), eq(42L));
        verify(mockNotifSvc, times(1)).createNotification(eq(36L), eq(NotificationType.DEADLINE_MISSED), eq("Course Deadline Missed"), eq("msg"), eq(42L));
    }
}
