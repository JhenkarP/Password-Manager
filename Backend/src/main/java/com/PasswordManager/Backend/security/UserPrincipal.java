package com.PasswordManager.Backend.security;

import java.util.Collection;
import java.util.Collections;

import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;

import com.PasswordManager.Backend.model.User;

/** Adapts a stored user to the account details Spring Security expects during sign-in. */
public class UserPrincipal implements UserDetails {

    private User user;

    /** Wraps the stored user. */
    public UserPrincipal(User user) {
        this.user = user;
    }

    /** The user's single role, such as ROLE_USER or ROLE_ADMIN. */
    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return Collections.singleton(new SimpleGrantedAuthority(user.getRole()));

    }

    /** Returns the stored password hash. */
    @Override
    public String getPassword() {
        return user.getPassword();
    }

    /** Returns the account's username. */
    @Override
    public String getUsername() {
        return user.getUsername();
    }

    /** Always true: accounts do not expire. */
    @Override
    public boolean isAccountNonExpired() {
        return true;
    }

    /** Always true: temporary lockouts are handled by LoginAttemptService instead. */
    @Override
    public boolean isAccountNonLocked() {
        return true;
    }

    /** Always true: passwords do not expire. */
    @Override
    public boolean isCredentialsNonExpired() {
        return true;
    }

    /** Always true: accounts are never disabled, only locked for a while or deleted. */
    @Override
    public boolean isEnabled() {
        return true;
    }
}