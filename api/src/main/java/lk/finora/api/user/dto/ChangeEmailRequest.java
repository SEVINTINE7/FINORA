package lk.finora.api.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** T74: step 1 of an email change; the code goes to newEmail. */
public record ChangeEmailRequest(
        @NotBlank @Email @Size(max = 254) String newEmail,
        @NotBlank @Size(max = 72) String password) {
    @Override public String toString() { return "Change email request"; }
}
