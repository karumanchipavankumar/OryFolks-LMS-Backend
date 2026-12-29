package com.oryfolks.lms_backend.entity;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
@Table(name = "lms_users")
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true, nullable = false)
    private String username;

    @Column()
    private String password;

    // ADMIN, MANAGER, EMPLOYEE
    @Column()
    private String role;

    @Column()
    private boolean viewedByManager = true; // Default true for existing users

    @org.hibernate.annotations.CreationTimestamp
    @Column(updatable = false)
    private java.time.LocalDateTime createdAt;

    @OneToOne(mappedBy = "user", cascade = CascadeType.ALL)
    private UserProfile profile;

    @Column(unique = true)
    private String microsoftOid;

    @Column()
    private String microsoftEmail;
    
    @Column(name = "proctoring_sync_status")
    private String proctoringSyncStatus; // e.g., PENDING, SYNCED, FAILED

    @Column(name = "proctoring_sync_error", length = 1000)
    private String proctoringSyncError;
    
    // getters & setters
}
