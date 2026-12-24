package com.PasswordManager.Backend;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

/** Entry point of the password manager backend. */
@SpringBootApplication
@EnableJpaAuditing
public class BackendApplication {

	/** Starts the application. */
	public static void main(String[] args) {
		SpringApplication.run(BackendApplication.class, args);
	}

}