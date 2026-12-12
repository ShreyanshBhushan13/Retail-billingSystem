package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.service.UserService;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/account")
public class AccountController {
    private final UserService userService;

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal UserDetails principal) {
        if (principal == null) {
            throw new BusinessException("Authentication required");
        }
        return userService.getMyProfile(principal.getUsername());
    }

    @PostMapping("/profile-image")
    public Map<String, Object> uploadProfileImage(@AuthenticationPrincipal UserDetails principal,
                                                  @RequestPart("file") MultipartFile file) {
        if (principal == null) {
            throw new BusinessException("Authentication required");
        }
        return userService.updateMyProfileImage(principal.getUsername(), file);
    }

    @DeleteMapping("/profile-image")
    public Map<String, Object> removeProfileImage(@AuthenticationPrincipal UserDetails principal) {
        if (principal == null) {
            throw new BusinessException("Authentication required");
        }
        return userService.removeMyProfileImage(principal.getUsername());
    }

    @PutMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@AuthenticationPrincipal UserDetails principal,
                               @RequestBody Map<String, String> body) {
        if (principal == null || body == null) {
            throw new BusinessException("Password change details are required");
        }
        userService.changeOwnPassword(principal.getUsername(), body.get("currentPassword"), body.get("newPassword"));
    }
}
