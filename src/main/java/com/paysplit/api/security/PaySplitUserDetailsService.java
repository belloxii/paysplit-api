package com.paysplit.api.security;

import com.paysplit.api.user.AppUser;
import com.paysplit.api.user.AppUserRepository;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class PaySplitUserDetailsService implements UserDetailsService {
    private final AppUserRepository users;

    public PaySplitUserDetailsService(AppUserRepository users) {
        this.users = users;
    }

    @Override
    public UserDetails loadUserByUsername(String email) throws UsernameNotFoundException {
        AppUser user = users.findByEmailIgnoreCase(email)
                .orElseThrow(() -> new UsernameNotFoundException("Account not found."));
        return toUserDetails(user);
    }

    /** Builds the principal from an already-loaded account so callers need no second query. */
    public UserDetails toUserDetails(AppUser user) {
        return User.withUsername(user.getEmail())
                .password(user.getPasswordHash())
                .roles(user.getRole())
                .build();
    }
}
