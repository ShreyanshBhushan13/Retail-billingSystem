package in.hisabkitab.billingsoftware.io;

import lombok.AllArgsConstructor;
import lombok.Getter;

@Getter
@AllArgsConstructor
public class GoogleAuthResponse {
    private AuthResponse auth;
    private String recoveryCode;
}
