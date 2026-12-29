package com.oryfolks.lms_backend.controller;

import com.oryfolks.lms_backend.entity.User;
import com.oryfolks.lms_backend.service.ManagerServiceImpl;
import com.oryfolks.lms_backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/manager")
@PreAuthorize("hasAnyAuthority('MANAGER', 'ROLE_MANAGER', 'ADMIN', 'ROLE_ADMIN')")
public class ManagerController {

    @Autowired
    private ManagerServiceImpl managerService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private com.oryfolks.lms_backend.service.CourseService courseService;

    @Autowired
    private com.oryfolks.lms_backend.service.UserService userService;

    @GetMapping("/unread-counts")
    public ResponseEntity<?> getUnreadCounts(Authentication auth) {
        User manager = userRepository.findByIdentifier(auth.getName())
                .orElseThrow(() -> new RuntimeException("Manager not found: " + auth.getName()));
        return ResponseEntity.ok(managerService.getUnreadCounts(manager.getId()));
    }

    @GetMapping("/profile")
    public ResponseEntity<?> getProfile(Authentication auth) {
        return ResponseEntity.ok(userService.getProfile(auth.getName()));
    }

    @PutMapping("/profile")
    public ResponseEntity<?> updateProfile(Authentication auth, @RequestBody com.oryfolks.lms_backend.entity.UserProfile updatedProfile) {
        return ResponseEntity.ok(userService.updateProfile(auth.getName(), updatedProfile));
    }

    @GetMapping("/my-team")
    public ResponseEntity<?> getMyTeam() {
        return ResponseEntity.ok(managerService.getMyTeam());
    }

    @GetMapping("/courses")
    public ResponseEntity<?> getAllCourses() {
        return ResponseEntity.ok(courseService.getAllCourses());
    }

    @PostMapping("/assign-course")
    public ResponseEntity<?> assignCourse(@RequestBody com.oryfolks.lms_backend.DTO.AssignCourseRequest request) {
        managerService.assignCourseToEmployees(request);
        return ResponseEntity.ok().build();
    }

    private Long parseId(Object obj) {
        if (obj == null) return null;
        if (obj instanceof Number) return ((Number) obj).longValue();
        String str = obj.toString().trim();
        if (str.isEmpty()) return null;
        try {
            if (str.contains(".")) {
                return Double.valueOf(str).longValue();
            }
            return Long.valueOf(str);
        } catch (Exception e) {
            return null;
        }
    }

    @PostMapping("/unassign-course")
    public ResponseEntity<?> unassignCourse(@RequestBody(required = false) java.util.Map<String, Object> payload) {
        if (payload == null) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Payload is required"));
        }

        Object cIdObj = payload.get("courseId");
        if (cIdObj == null) cIdObj = payload.get("course_id");
        if (cIdObj == null) cIdObj = payload.get("cId");
        if (cIdObj == null) cIdObj = payload.get("id");
        Long courseId = parseId(cIdObj);

        java.util.List<Long> employeeIds = new java.util.ArrayList<>();
        Object empIdsObj = payload.get("employeeIds");
        if (empIdsObj == null) empIdsObj = payload.get("employee_ids");
        if (empIdsObj == null) empIdsObj = payload.get("empIds");
        if (empIdsObj == null) empIdsObj = payload.get("memberIds");

        if (empIdsObj instanceof java.util.List<?> list) {
            for (Object id : list) {
                Long parsed = parseId(id);
                if (parsed != null && !employeeIds.contains(parsed)) {
                    employeeIds.add(parsed);
                }
            }
        } else if (empIdsObj != null) {
            Long parsed = parseId(empIdsObj);
            if (parsed != null && !employeeIds.contains(parsed)) {
                employeeIds.add(parsed);
            }
        }

        Object empIdObj = payload.get("employeeId");
        if (empIdObj == null) empIdObj = payload.get("employee_id");
        if (empIdObj == null) empIdObj = payload.get("empId");
        if (empIdObj == null) empIdObj = payload.get("memberId");
        if (empIdObj != null) {
            Long singleId = parseId(empIdObj);
            if (singleId != null && !employeeIds.contains(singleId)) {
                employeeIds.add(singleId);
            }
        }

        if (courseId == null || employeeIds.isEmpty()) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Course ID and Employee ID(s) are required"));
        }

        try {
            for (Long empId : employeeIds) {
                managerService.unassignCourse(courseId, empId);
            }
            return ResponseEntity.ok().body(java.util.Map.of("message", "Course unassigned successfully"));
        } catch (Exception e) {
            return ResponseEntity.status(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(java.util.Map.of("error", "Failed to unassign course: " + e.getMessage()));
        }
    }

    @PostMapping("/send-reminder")
    public ResponseEntity<?> sendReminder(@RequestBody(required = false) java.util.Map<String, Object> payload) {
        if (payload == null) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Payload is required"));
        }

        Object cIdObj = payload.get("courseId");
        if (cIdObj == null) cIdObj = payload.get("course_id");
        if (cIdObj == null) cIdObj = payload.get("cId");
        if (cIdObj == null) cIdObj = payload.get("id");
        Long courseId = parseId(cIdObj);

        java.util.List<Long> employeeIds = new java.util.ArrayList<>();
        Object empIdsObj = payload.get("employeeIds");
        if (empIdsObj == null) empIdsObj = payload.get("employee_ids");
        if (empIdsObj == null) empIdsObj = payload.get("empIds");
        if (empIdsObj == null) empIdsObj = payload.get("memberIds");

        if (empIdsObj instanceof java.util.List<?> list) {
            for (Object id : list) {
                Long parsed = parseId(id);
                if (parsed != null && !employeeIds.contains(parsed)) {
                    employeeIds.add(parsed);
                }
            }
        } else if (empIdsObj != null) {
            Long parsed = parseId(empIdsObj);
            if (parsed != null && !employeeIds.contains(parsed)) {
                employeeIds.add(parsed);
            }
        }

        Object empIdObj = payload.get("employeeId");
        if (empIdObj == null) empIdObj = payload.get("employee_id");
        if (empIdObj == null) empIdObj = payload.get("empId");
        if (empIdObj == null) empIdObj = payload.get("memberId");
        if (empIdObj != null) {
            Long singleId = parseId(empIdObj);
            if (singleId != null && !employeeIds.contains(singleId)) {
                employeeIds.add(singleId);
            }
        }

        if (courseId == null || employeeIds.isEmpty()) {
            return ResponseEntity.badRequest().body(java.util.Map.of("error", "Course ID and Employee ID(s) are required"));
        }

        try {
            for (Long empId : employeeIds) {
                managerService.sendAssignmentReminder(courseId, empId);
            }
            return ResponseEntity.ok().body(java.util.Map.of("message", "Reminder sent successfully"));
        } catch (Exception e) {
            return ResponseEntity.status(org.springframework.http.HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(java.util.Map.of("error", "Failed to send reminder: " + e.getMessage()));
        }
    }

    @GetMapping("/enrollments")
    public ResponseEntity<?> getEnrollments(@RequestParam(required = false, defaultValue = "ALL") String status) {
        return ResponseEntity.ok(managerService.getEnrollments(status));
    }

    @PutMapping("/enrollments/{id}/{action}")
    public ResponseEntity<?> processEnrollment(@PathVariable Long id, @PathVariable String action) {
        if ("approve".equalsIgnoreCase(action)) {
            managerService.approveEnrollment(id);
        } else if ("reject".equalsIgnoreCase(action)) {
            managerService.rejectEnrollment(id);
        } else {
            return ResponseEntity.badRequest().body("Invalid action");
        }
        return ResponseEntity.ok().build();
    }

    @PutMapping("/team/mark-all-viewed")
    public ResponseEntity<?> markAllTeamViewed() {
        managerService.markAllTeamAsViewed();
        return ResponseEntity.ok().build();
    }

    @PutMapping("/team/{id}/mark-viewed")
    public ResponseEntity<?> markTeamMemberViewed(@PathVariable Long id) {
        managerService.markTeamMemberAsViewed(id);
        return ResponseEntity.ok().build();
    }

    @PutMapping("/enrollments/mark-all-viewed")
    public ResponseEntity<?> markAllEnrollmentsViewed() {
        managerService.markAllEnrollmentsAsViewed();
        return ResponseEntity.ok().build();
    }
}
