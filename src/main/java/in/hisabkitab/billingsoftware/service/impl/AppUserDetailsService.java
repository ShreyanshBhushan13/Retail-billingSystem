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
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class AppUserDetailsService implements UserDetailsService {
    private final UserRepository userRepository;

    @Override
    public UserDetails loadUserByUsername(String loginId) throws UsernameNotFoundException {
        UserEntity existingUser = findAnyUser(loginId)
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
        return toUserDetails(existingUser);
    }

    public UserDetails loadUserByUsernameAndStoreId(String loginId, String storeId) throws UsernameNotFoundException {
        UserEntity existingUser = (storeId != null && !storeId.isBlank()
                ? userRepository.findByStoreIdAndEmailIgnoreCase(storeId, loginId)
                : Optional.<UserEntity>empty())
                .or(() -> userRepository.findByUserIdAndStoreId(loginId, storeId))
                .or(() -> findAnyUser(loginId))
                .orElseThrow(() -> new UsernameNotFoundException("Account not found"));
        return toUserDetails(existingUser);
    }

    private Optional<UserEntity> findAnyUser(String loginId) {
        List<UserEntity> list = userRepository.findAllByEmailIgnoreCase(loginId);
        if (!list.isEmpty()) {
            return Optional.of(list.get(0));
        }
        return userRepository.findByUserId(loginId);
    }

    private UserDetails toUserDetails(UserEntity existingUser) {
        boolean enabled = Boolean.TRUE.equals(existingUser.getAccessApproved())
                && existingUser.getPassword() != null;
        return User.withUsername(existingUser.getEmail())
                .password(existingUser.getPassword() == null ? "" : existingUser.getPassword())
                .authorities(Collections.singleton(new SimpleGrantedAuthority(existingUser.getRole())))
                .disabled(!enabled)
                .build();
    }

    public String loadStoreId(String loginId) {
        return findAnyUser(loginId)
                .map(UserEntity::getStoreId)
                .filter(id -> id != null && !id.isBlank())
                .orElse("store-default");
    }

    public int loadAuthVersion(String loginId) {
        return findAnyUser(loginId)
                .map(UserEntity::getAuthVersion)
                .orElse(0);
    }

    public int loadAuthVersion(String loginId, String storeId) {
        return (storeId != null && !storeId.isBlank()
                ? userRepository.findByStoreIdAndEmailIgnoreCase(storeId, loginId)
                : Optional.<UserEntity>empty())
                .or(() -> userRepository.findByUserIdAndStoreId(loginId, storeId))
                .or(() -> findAnyUser(loginId))
                .map(UserEntity::getAuthVersion)
                .orElse(0);
    }

    public String findStoreIdForCredentials(
            String loginId,
            String rawPassword,
            org.springframework.security.crypto.password.PasswordEncoder passwordEncoder) {
        List<UserEntity> matches = userRepository.findAllByEmailIgnoreCase(loginId);
        if (matches.isEmpty()) {
            matches = userRepository.findByUserId(loginId).map(List::of).orElse(List.of());
        }
        if (matches.isEmpty()) {
            throw new UsernameNotFoundException("Account not found");
        }
        if (matches.size() == 1) {
            return matches.get(0).getStoreId();
        }
        List<UserEntity> passwordMatches = matches.stream()
                .filter(u -> Boolean.TRUE.equals(u.getAccessApproved())
                        && u.getPassword() != null
                        && rawPassword != null
                        && passwordEncoder.matches(rawPassword, u.getPassword()))
                .toList();
        if (passwordMatches.size() == 1) {
            return passwordMatches.get(0).getStoreId();
        }
        if (passwordMatches.size() > 1) {
            throw new IllegalStateException("Multiple stores match this email and password. Enter your Store Code to choose one.");
        }
        return matches.get(0).getStoreId();
    }

    public String loadStoreIdForAccount(String loginId, String storeId) {
        if (storeId != null && !storeId.isBlank()) {
            return storeId;
        }
        return loadStoreId(loginId);
    }

    public String loadRole(String loginId, String storeId) {
        return (storeId != null && !storeId.isBlank()
                ? userRepository.findByStoreIdAndEmailIgnoreCase(storeId, loginId)
                : Optional.<UserEntity>empty())
                .or(() -> userRepository.findByUserIdAndStoreId(loginId, storeId))
                .or(() -> findAnyUser(loginId))
                .map(UserEntity::getRole)
                .orElse("ROLE_USER");
    }
}
