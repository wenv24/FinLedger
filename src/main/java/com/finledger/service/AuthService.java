package com.finledger.service;

import com.finledger.domain.Role;
import com.finledger.domain.User;
import com.finledger.dto.AuthResponse;
import com.finledger.dto.LoginRequest;
import com.finledger.dto.RegisterRequest;
import com.finledger.dto.UserResponse;
import com.finledger.exception.ConflictException;
import com.finledger.exception.UnauthorizedException;
import com.finledger.repository.UserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Locale;
import java.util.UUID;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final boolean demoLoginEnabled;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            AuthenticationManager authenticationManager,
            @Value("${app.demo-login.enabled:false}") boolean demoLoginEnabled
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.authenticationManager = authenticationManager;
        this.demoLoginEnabled = demoLoginEnabled;
    }

    @Transactional
    public AuthResponse register(RegisterRequest request) {
        String email = normalizeAccount(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("该邮箱已注册");
        }
        User user = new User(
                email,
                passwordEncoder.encode(request.password()),
                request.fullName().trim(),
                Role.USER
        );
        User saved = userRepository.save(user);
        return issueToken(saved);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        String account = normalizeAccount(request.email());
        if (demoLoginEnabled) {
            User user = userRepository.findByEmail(account)
                    .orElseGet(() -> createDemoUser(account));
            return issueToken(user);
        }

        try {
            authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(account, request.password())
            );
        } catch (AuthenticationException ex) {
            throw new UnauthorizedException("邮箱或密码错误");
        }
        User user = userRepository.findByEmail(account)
                .orElseThrow(() -> new UnauthorizedException("邮箱或密码错误"));
        return issueToken(user);
    }

    private User createDemoUser(String account) {
        String fullName = account.contains("@")
                ? account.substring(0, account.indexOf("@"))
                : account;
        if (fullName.isBlank()) {
            fullName = "演示用户";
        }
        if (fullName.length() > 100) {
            fullName = fullName.substring(0, 100);
        }
        try {
            return userRepository.save(new User(
                    account,
                    passwordEncoder.encode(UUID.randomUUID().toString()),
                    fullName,
                    Role.USER
            ));
        } catch (DataIntegrityViolationException ex) {
            return userRepository.findByEmail(account).orElseThrow(() -> ex);
        }
    }

    private AuthResponse issueToken(User user) {
        String token = jwtService.generateToken(user);
        UserResponse userResponse = new UserResponse(
                user.getId(),
                user.getEmail(),
                user.getFullName(),
                user.getRole().name()
        );
        return new AuthResponse(token, "Bearer", jwtService.getExpiresInSeconds(), userResponse);
    }

    private String normalizeAccount(String account) {
        return account.trim().toLowerCase(Locale.ROOT);
    }
}
