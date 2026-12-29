package com.oryfolks.lms_backend.service;

import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.oryfolks.lms_backend.entity.User;
import com.oryfolks.lms_backend.repository.UserRepository;

@Service
public class CustomUserDetailsService implements UserDetailsService {

        @Autowired
        private UserRepository userRepository;

        @Override
        public UserDetails loadUserByUsername(String username)
                        throws UsernameNotFoundException {

                User user = userRepository.findByIdentifier(username)
                                .orElseThrow(() -> new UsernameNotFoundException("User not found: " + username));

                String rawRole = user.getRole() != null ? user.getRole().trim().toUpperCase() : "EMPLOYEE";
                String baseRole = rawRole.startsWith("ROLE_") ? rawRole.substring(5) : rawRole;

                java.util.List<org.springframework.security.core.GrantedAuthority> authorities = java.util.List.of(
                        new SimpleGrantedAuthority(baseRole),
                        new SimpleGrantedAuthority("ROLE_" + baseRole)
                );

                return new org.springframework.security.core.userdetails.User(
                                user.getUsername(),
                                user.getPassword() != null && !user.getPassword().isEmpty() ? user.getPassword() : "{noop}",
                                authorities
                );
        }
}
