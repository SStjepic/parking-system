package rs.ac.uns.sep.team15.psp.user;

import java.util.List;

import org.jspecify.annotations.NonNull;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class PspUserDetailsService implements UserDetailsService {

    private final PspUserRepository users;

    @Override
    @Transactional(readOnly = true)
    @NonNull
    public UserDetails loadUserByUsername(@NonNull String email) {
        return users.findByEmail(PspUser.normalizeEmail(email))
                .map(user -> new org.springframework.security.core.userdetails.User(
                        user.getEmail(), user.getPasswordHash(), List.of(
                                () -> "ROLE_" + user.getRole().name())))
                .orElseThrow(() -> new UsernameNotFoundException("Unknown user"));
    }
}
