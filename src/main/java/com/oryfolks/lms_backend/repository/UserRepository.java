package com.oryfolks.lms_backend.repository;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.oryfolks.lms_backend.entity.User;

@Repository
public interface UserRepository extends JpaRepository<User, Long> {
    Optional<User> findByUsername(String username);
    boolean existsByUsernameIgnoreCase(String username);
    Optional<User> findByMicrosoftOid(String microsoftOid);
    Optional<User> findByMicrosoftEmail(String microsoftEmail);

    @Query("SELECT u FROM User u WHERE " +
           "LOWER(TRIM(u.username)) = LOWER(TRIM(:identifier)) OR " +
           "LOWER(TRIM(u.microsoftEmail)) = LOWER(TRIM(:identifier)) OR " +
           "(u.profile IS NOT NULL AND LOWER(TRIM(u.profile.email)) = LOWER(TRIM(:identifier)))")
    Optional<User> findByIdentifier(@Param("identifier") String identifier);

    @Query("SELECT u FROM User u WHERE UPPER(TRIM(u.role)) LIKE '%ADMIN%'")
    List<User> findAllAdmins();

    @Query("SELECT u FROM User u WHERE UPPER(TRIM(u.role)) LIKE '%MANAGER%'")
    List<User> findAllManagers();

    @Query("SELECT u FROM User u WHERE UPPER(TRIM(u.role)) LIKE '%EMPLOYEE%'")
    List<User> findAllEmployees();

    @Query("SELECT u FROM User u WHERE " +
           "UPPER(TRIM(u.role)) = UPPER(TRIM(:role)) OR " +
           "UPPER(TRIM(u.role)) = CONCAT('ROLE_', UPPER(TRIM(:role))) OR " +
           "CONCAT('ROLE_', UPPER(TRIM(u.role))) = UPPER(TRIM(:role)) OR " +
           "UPPER(TRIM(u.role)) LIKE CONCAT('%', UPPER(TRIM(:role)), '%')")
    List<User> findByRole(@Param("role") String role);

    @Query("SELECT COUNT(u) FROM User u WHERE " +
           "UPPER(TRIM(u.role)) = UPPER(TRIM(:role)) OR " +
           "UPPER(TRIM(u.role)) = CONCAT('ROLE_', UPPER(TRIM(:role))) OR " +
           "CONCAT('ROLE_', UPPER(TRIM(u.role))) = UPPER(TRIM(:role)) OR " +
           "UPPER(TRIM(u.role)) LIKE CONCAT('%', UPPER(TRIM(:role)), '%')")
    long countByRole(@Param("role") String role);

    @Query("SELECT COUNT(u) FROM User u WHERE NOT (" +
           "UPPER(TRIM(u.role)) = UPPER(TRIM(:role)) OR " +
           "UPPER(TRIM(u.role)) = CONCAT('ROLE_', UPPER(TRIM(:role))) OR " +
           "CONCAT('ROLE_', UPPER(TRIM(u.role))) = UPPER(TRIM(:role)) OR " +
           "UPPER(TRIM(u.role)) LIKE CONCAT('%', UPPER(TRIM(:role)), '%'))")
    long countByRoleNot(@Param("role") String role);
}
