package com.PasswordManager.Backend.util;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Request bodies for changing account details. */
public class UserUpdateRequests {

    /** Request body for changing the username. */
    @Data
    public static class ChangeUsername {
        @NotBlank
        private String newUsername;
    }

    /** Request body for changing your own password; the current password must be supplied. */
    @Data
    public static class ChangePassword {
        @NotBlank
        private String currentPassword;
        @NotBlank
        private String newPassword;
    }

    /** Request body for an administrator setting a new password for another user. */
    @Data
    public static class ResetPassword {
        @NotBlank
        private String newPassword;
    }
}
