package in.hisabkitab.billingsoftware.service.impl;

import in.hisabkitab.billingsoftware.entity.UserEntity;
import in.hisabkitab.billingsoftware.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.util.Collections;

@Service
@RequiredArgsConstructor
public class AppUserDetailsService implements UserDetailsService {
    private final UserRepository userRepository;
    @Override
    public UserDetails loadUserByUsername(String loginId) throws UsernameNotFoundException {
        UserEntity existingUser = userRepository.findByEmailIgnoreCase(loginId)
                .or(() -> userRepository.findByUserId(loginId))
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
        boolean enabled = Boolean.TRUE.equals(existingUser.getAccessApproved())
                && existingUser.getPassword() != null;
        return User.withUsername(existingUser.getEmail())
                .password(existingUser.getPassword() == null ? "" : existingUser.getPassword())
                .authorities(Collections.singleton(new SimpleGrantedAuthority(existingUser.getRole())))
                .disabled(!enabled)
                .build();
    }

    public String loadStoreId(String loginId) {
        return userRepository.findByEmailIgnoreCase(loginId)
                .or(() -> userRepository.findByUserId(loginId))
                .map(UserEntity::getStoreId)
                .filter(id -> id != null && !id.isBlank())
                .orElse("store-default");
    }

    public int loadAuthVersion(String loginId) {
        return userRepository.findByEmailIgnoreCase(loginId)
                .or(() -> userRepository.findByUserId(loginId))
                .map(UserEntity::getAuthVersion)
                .orElse(0);
    }
}
