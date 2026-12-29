package com.oryfolks.lms_backend.service;

import com.auth0.jwk.JwkProvider;
import com.auth0.jwk.JwkProviderBuilder;
import com.auth0.jwk.Jwk;
import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.auth0.jwt.interfaces.DecodedJWT;
import com.oryfolks.lms_backend.entity.User;
import com.oryfolks.lms_backend.repository.UserRepository;
import com.oryfolks.lms_backend.config.JwtUtil;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.net.URL;
import java.security.interfaces.RSAPublicKey;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

@Service
public class MicrosoftAuthService {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private com.oryfolks.lms_backend.repository.UserProfileRepository userProfileRepository;

    @Autowired
    private JwtUtil jwtUtil;

    // Default tenant common endpoint for JWKS
    private static final String JWKS_URL = "https://login.microsoftonline.com/common/discovery/v2.0/keys";

    public String authenticateWithMicrosoft(String idToken) throws Exception {
        // 1. Fetch Microsoft JWKS
        JwkProvider provider = new JwkProviderBuilder(new URL(JWKS_URL))
                .cached(10, 24, TimeUnit.HOURS)
                .build();

        // 2. Decode the token to get the key id
        DecodedJWT decodedJWT = JWT.decode(idToken);
        Jwk jwk = provider.get(decodedJWT.getKeyId());

        // 3. Verify the token signature
        Algorithm algorithm = Algorithm.RSA256((RSAPublicKey) jwk.getPublicKey(), null);
        algorithm.verify(decodedJWT);

        // 4. Extract oid and email
        String oid = decodedJWT.getClaim("oid").asString();
        String email = decodedJWT.getClaim("preferred_username").asString();
        if (email == null) {
            email = decodedJWT.getClaim("email").asString();
        }

        if (oid == null) {
            throw new RuntimeException("Invalid Microsoft token: missing oid");
        }

        // 5. Look up user by oid
        Optional<User> userOpt = userRepository.findByMicrosoftOid(oid);
        User user;

        if (userOpt.isPresent()) {
            user = userOpt.get();
        } else {
            // 6. If not found by OID, try to auto-map by email
            com.oryfolks.lms_backend.entity.UserProfile profile = userProfileRepository.findByEmail(email)
                    .orElseThrow(() -> new RuntimeException("Your Microsoft account is not registered with the LMS. Please contact the administrator."));
            
            user = profile.getUser();
            user.setMicrosoftOid(oid);
            user.setMicrosoftEmail(email);
            userRepository.save(user);
        }

        // Generate existing LMS JWT token
        return jwtUtil.generateToken(user.getId(), user.getUsername(), user.getRole());
    }
}
