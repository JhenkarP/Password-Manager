package com.PasswordManager.Backend.security;

import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import com.PasswordManager.Backend.model.User;
import com.PasswordManager.Backend.repository.UserRepository;

/** Finds the account Spring Security checks during sign-in. */
@Service
public class MyUserDetailsService implements UserDetailsService {

    private final UserRepository userRepository;

    /** Receives the repository used to look up users. */
    public MyUserDetailsService(UserRepository userRepository) {
        this.userRepository = userRepository;
    }

    /** Loads the account used to check a sign-in. Fails when the username does not exist. */
    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        User user = userRepository.findByUsername(username)
                .orElseThrow(() -> new UsernameNotFoundException("This user does not exist in the database"));

        return new UserPrincipal(user);
    }
}