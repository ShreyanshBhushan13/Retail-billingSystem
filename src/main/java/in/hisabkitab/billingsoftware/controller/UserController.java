package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.entity.AuditLogEntity;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import in.hisabkitab.billingsoftware.io.UserResponse;
import in.hisabkitab.billingsoftware.io.SignUpRequest;
import in.hisabkitab.billingsoftware.service.AuditLogService;
import in.hisabkitab.billingsoftware.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/admin")
public class UserController {
    private final UserService userService;
    private final AuditLogService auditLogService;

    @GetMapping("/users")
    public List<UserResponse> readUsers() {
        return userService.readUsers();
    }

    @GetMapping("/cashier-logins")
    public List<AuditLogEntity> getRecentCashierLogins() {
        return auditLogService.getRecentCashierLogins();
    }

    @PostMapping("/users")
    public ResponseEntity<UserResponse> createCashier(@RequestBody SignUpRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(userService.createCashier(request));
    }

    @PatchMapping("/users/{id}/role")
    public UserResponse updateUserRole(@PathVariable String id, @RequestBody Map<String, String> body) {
        return userService.updateUserRole(id, body.get("role"));
    }

    @PatchMapping("/users/{id}/access")
    public UserResponse updateUserAccess(@PathVariable String id, @RequestBody Map<String, Boolean> body) {
        return userService.updateUserAccess(id, Boolean.TRUE.equals(body.get("approved")));
    }

    @PatchMapping("/users/{id}/password")
    public UserResponse resetUserPassword(@PathVariable String id, @RequestBody Map<String, String> body) {
        if (body == null) throw new BusinessException("Temporary password is required");
        return userService.resetUserPassword(id, body.get("password"));
    }

    @DeleteMapping("/users/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUser(@PathVariable String id) {
        userService.deleteUser(id);
    }
}
