package in.smitapriya.billingsoftware.service.impl;

import in.smitapriya.billingsoftware.entity.UserEntity;
import in.smitapriya.billingsoftware.exception.BusinessException;
import in.smitapriya.billingsoftware.exception.ResourceNotFoundException;
import in.smitapriya.billingsoftware.io.UserRequest;
import in.smitapriya.billingsoftware.io.UserResponse;
import in.smitapriya.billingsoftware.repository.UserRepository;
import in.smitapriya.billingsoftware.service.AuditLogService;
import in.smitapriya.billingsoftware.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

@RequiredArgsConstructor
@Service
public class UserServiceImpl implements UserService {
    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuditLogService auditLogService;

    @Override
    public UserResponse createUser(UserRequest request) {
        if (request.getEmail() == null || request.getEmail().isBlank()) {
            throw new BusinessException("Email is required");
        }
        if (request.getPassword() == null || request.getPassword().isBlank()) {
            throw new BusinessException("Password is required");
        }
        String email = request.getEmail().trim().toLowerCase();
        if (userRepository.findByEmail(email).isPresent()) {
            throw new BusinessException("User already exists with email: " + email);
        }

        UserEntity newUser = convertToEntity(request, email);
        newUser = userRepository.save(newUser);
        auditLogService.log("CREATE_USER", "USER", newUser.getUserId(),
                "Created user " + newUser.getEmail() + " role=" + newUser.getRole());
        return convertToResponse(newUser);
    }

    private String normalizeRole(String role) {
        String r = (role != null && !role.isBlank()) ? role.trim().toUpperCase() : "ROLE_USER";
        if (!r.startsWith("ROLE_")) {
            r = "ROLE_" + r;
        }
        if (!"ROLE_ADMIN".equals(r) && !"ROLE_USER".equals(r)) {
            throw new BusinessException("Role must be ROLE_USER or ROLE_ADMIN");
        }
        return r;
    }

    private UserEntity convertToEntity(UserRequest request, String email) {
        return UserEntity.builder()
                .userId(UUID.randomUUID().toString())
                .email(email)
                .password(passwordEncoder.encode(request.getPassword()))
                .role(normalizeRole(request.getRole()))
                .name(request.getName() != null ? request.getName().trim() : email)
                .build();
    }

    private UserResponse convertToResponse(UserEntity newUser) {
        return UserResponse.builder()
                .name(newUser.getName())
                .email(newUser.getEmail())
                .userId(newUser.getUserId())
                .createdAt(newUser.getCreatedAt())
                .updatedAt(newUser.getUpdatedAt())
                .role(newUser.getRole())
                .build();
    }

    @Override
    public String getUserRole(String email) {
        UserEntity existingUser = userRepository.findByEmail(email)
                .orElseThrow(() -> new UsernameNotFoundException("User not found for the email: " + email));
        return existingUser.getRole();
    }

    @Override
    public List<UserResponse> readUsers() {
        return userRepository.findAll()
                .stream()
                .map(this::convertToResponse)
                .collect(Collectors.toList());
    }

    @Override
    public UserResponse updateUserRole(String id, String role) {
        UserEntity existingUser = userRepository.findByUserId(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
        String normalized = normalizeRole(role);
        existingUser.setRole(normalized);
        existingUser = userRepository.save(existingUser);
        auditLogService.log("UPDATE_USER_ROLE", "USER", id,
                "Updated role for " + existingUser.getEmail() + " to " + normalized);
        return convertToResponse(existingUser);
    }

    @Override
    public void deleteUser(String id) {
        UserEntity existingUser = userRepository.findByUserId(id)
                .orElseThrow(() -> new ResourceNotFoundException("User not found: " + id));
        userRepository.delete(existingUser);
        auditLogService.log("DELETE_USER", "USER", id,
                "Deleted user " + existingUser.getEmail());
    }
}
