package com.oryfolks.lms_backend.service;

import com.oryfolks.lms_backend.entity.User;
import com.oryfolks.lms_backend.entity.UserProfile;
import com.oryfolks.lms_backend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.Map;

@Service
public class ProctoringSyncService {

    @Value("${proctoring.sync.url}")
    private String syncUrl;

    @Value("${proctoring.sync.api-key}")
    private String syncApiKey;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RestTemplate restTemplate;

    @Async
    public void syncUserToProctoring(User user, UserProfile profile) {
        if (user == null || !"EMPLOYEE".equals(user.getRole())) {
            return; // Only sync EMPLOYEE roles as per requirement
        }

        Long userId = user.getId();
        String username = user.getUsername();
        String role = user.getRole();
        String oid = user.getMicrosoftOid();
        String email = user.getMicrosoftEmail();
        String fullName = (profile != null && profile.getFirstName() != null) ? profile.getFirstName() : "";
        if (profile != null && profile.getLastName() != null && !profile.getLastName().trim().isEmpty()) {
            fullName += " " + profile.getLastName().trim();
        }

        String syncStatus = "FAILED";
        String syncError = null;

        try {
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("X-Internal-Sync-Key", syncApiKey);

            Map<String, String> body = new HashMap<>();
            body.put("username", username);
            body.put("fullName", fullName);
            body.put("role", role);
            if (oid != null) body.put("microsoftOid", oid);
            if (email != null) body.put("microsoftEmail", email);

            HttpEntity<Map<String, String>> request = new HttpEntity<>(body, headers);

            ResponseEntity<String> response = restTemplate.postForEntity(syncUrl, request, String.class);

            if (response.getStatusCode().is2xxSuccessful()) {
                syncStatus = "SYNCED";
                syncError = null;
            } else {
                syncStatus = "FAILED";
                syncError = "API returned " + response.getStatusCode();
            }

        } catch (Exception e) {
            syncStatus = "FAILED";
            String errorMsg = e.getMessage();
            if (errorMsg != null && errorMsg.length() > 990) {
                errorMsg = errorMsg.substring(0, 990);
            }
            syncError = errorMsg;
            System.err.println("ProctoringSyncService: Background sync failed for " + username + ": " + errorMsg);
        }

        if (userId != null) {
            final String finalStatus = syncStatus;
            final String finalError = syncError;
            try {
                userRepository.findById(userId).ifPresent(u -> {
                    u.setProctoringSyncStatus(finalStatus);
                    u.setProctoringSyncError(finalError);
                    userRepository.save(u);
                });
            } catch (Exception ex) {
                System.err.println("ProctoringSyncService: Could not update sync status for userId " + userId + ": " + ex.getMessage());
            }
        }
    }
}
