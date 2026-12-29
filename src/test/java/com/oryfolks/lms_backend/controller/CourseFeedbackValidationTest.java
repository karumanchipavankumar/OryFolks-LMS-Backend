package com.oryfolks.lms_backend.controller;

import com.oryfolks.lms_backend.DTO.CourseRatingRequestDTO;
import com.oryfolks.lms_backend.entity.Course;
import com.oryfolks.lms_backend.entity.CourseRating;
import com.oryfolks.lms_backend.entity.User;
import com.oryfolks.lms_backend.exception.GlobalExceptionHandler;
import com.oryfolks.lms_backend.repository.CourseRatingRepository;
import com.oryfolks.lms_backend.repository.CourseRepository;
import com.oryfolks.lms_backend.repository.UserRepository;
import com.oryfolks.lms_backend.service.CourseFeedbackServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class CourseFeedbackValidationTest {

    @Mock
    private CourseRatingRepository courseRatingRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private UserRepository userRepository;

    private CourseFeedbackServiceImpl service;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        service = new CourseFeedbackServiceImpl(courseRatingRepository, courseRepository, userRepository);
        CourseFeedbackController controller = new CourseFeedbackController(service);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void rejectsRatingBelowMinimum_0_5() throws Exception {
        mockMvc.perform(post("/employee/course-feedback/submit/10")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":1,\"rating\":0.5,\"review\":\"too low\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Rating must be between 1 and 5"))
                .andExpect(jsonPath("$.errors.rating").value("Rating must be between 1 and 5"));

        verify(courseRatingRepository, never()).save(any());
    }

    @Test
    void rejectsRatingAboveMaximum_5_5() throws Exception {
        mockMvc.perform(post("/employee/course-feedback/submit/10")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":1,\"rating\":5.5,\"review\":\"too high\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Rating must be between 1 and 5"))
                .andExpect(jsonPath("$.errors.rating").value("Rating must be between 1 and 5"));

        verify(courseRatingRepository, never()).save(any());
    }

    @Test
    void serviceRejectsOutOfRangeRatingsWithIllegalArgumentException() {
        CourseRatingRequestDTO low = new CourseRatingRequestDTO(1L, 0.5, "low");
        CourseRatingRequestDTO high = new CourseRatingRequestDTO(1L, 5.5, "high");

        IllegalArgumentException lowEx = assertThrows(IllegalArgumentException.class,
                () -> service.submitRating(10L, low));
        assertEquals("Rating must be between 1 and 5", lowEx.getMessage());

        IllegalArgumentException highEx = assertThrows(IllegalArgumentException.class,
                () -> service.submitRating(10L, high));
        assertEquals("Rating must be between 1 and 5", highEx.getMessage());

        verify(courseRatingRepository, never()).save(any());
    }

    @Test
    void acceptsValidRating4_0AndRejectsDuplicateWhileKeepingFirstRatingUnchanged() throws Exception {
        Course course = new Course();
        course.setId(1L);
        User user = new User();
        user.setId(10L);

        AtomicReference<CourseRating> storedRating = new AtomicReference<>();

        when(courseRatingRepository.existsByCourse_IdAndUser_Id(1L, 10L))
                .thenAnswer(inv -> storedRating.get() != null);
        when(courseRepository.findById(1L)).thenReturn(Optional.of(course));
        when(userRepository.findById(10L)).thenReturn(Optional.of(user));
        when(courseRatingRepository.save(any(CourseRating.class))).thenAnswer(inv -> {
            CourseRating saved = inv.getArgument(0);
            storedRating.set(saved);
            return saved;
        });

        // Submit valid 4.0 rating
        mockMvc.perform(post("/employee/course-feedback/submit/10")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":1,\"rating\":4.0,\"review\":\"good\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string("Course rating submitted successfully"));

        assertNotNull(storedRating.get());
        assertEquals(4.0, storedRating.get().getRating());

        // Submit second valid rating for same course
        mockMvc.perform(post("/employee/course-feedback/submit/10")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"courseId\":1,\"rating\":2.0,\"review\":\"second\"}"))
                .andExpect(status().isOk())
                .andExpect(content().string("You have already rated this course"));

        // First valid rating remains unchanged
        assertEquals(4.0, storedRating.get().getRating());
        verify(courseRatingRepository, times(1)).save(any());
    }
}
