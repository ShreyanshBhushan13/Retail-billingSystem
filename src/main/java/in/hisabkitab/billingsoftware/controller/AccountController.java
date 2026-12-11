package in.hisabkitab.billingsoftware.controller;

import in.hisabkitab.billingsoftware.service.UserService;
import in.hisabkitab.billingsoftware.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequiredArgsConstructor
@RequestMapping("/account")
public class AccountController {
    private final UserService userService;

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
