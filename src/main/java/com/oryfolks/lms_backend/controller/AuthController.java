package com.oryfolks.lms_backend.controller;

import jakarta.validation.Valid;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import com.oryfolks.lms_backend.DTO.LoginRequest;
import com.oryfolks.lms_backend.DTO.ForgotPasswordRequest;
import com.oryfolks.lms_backend.DTO.ResetPasswordRequest;
import com.oryfolks.lms_backend.service.UserService;

import java.util.Map;

@CrossOrigin(originPatterns = "*", allowedHeaders = "*", allowCredentials = "true")
@RestController
@RequestMapping("/auth")
public class AuthController {

    @Autowired
    private UserService userService;

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody @Valid LoginRequest request) {

        String token = userService.login(
                request.getUsername(),
                request.getPassword());

        return ResponseEntity.ok(Map.of("token", token));
    }

    @Autowired
    private com.oryfolks.lms_backend.service.MicrosoftAuthService microsoftAuthService;

    @PostMapping("/microsoft-login")
    public ResponseEntity<?> microsoftLogin(@RequestBody Map<String, String> body) {
        try {
            String token = microsoftAuthService.authenticateWithMicrosoft(body.get("idToken"));
            return ResponseEntity.ok(Map.of("token", token));
        } catch (Exception e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/forgot-password")
    public ResponseEntity<?> forgotPassword(@RequestBody @Valid ForgotPasswordRequest request) {
        try {
            userService.createPasswordResetTokenForUser(request.getEmail());
            return ResponseEntity.ok(Map.of("message", "If an account with that email exists, a reset link has been sent."));
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        }
    }

    @PostMapping("/reset-password")
    public ResponseEntity<?> resetPassword(@RequestBody @Valid ResetPasswordRequest request) {
        try {
            userService.validateAndResetPassword(request.getToken(), request.getNewPassword());
            return ResponseEntity.ok(Map.of("message", "Password successfully reset"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
