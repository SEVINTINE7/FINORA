package lk.finora.api.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** T74: step 2 of an email change. A malformed code is answered as INVALID_EMAIL_CODE, not a validation error. */
public record ConfirmEmailRequest(
        @NotBlank @Email @Size(max = 254) String newEmail,
        String code) {
    @Override public String toString() { return "Confirm email request"; }
}
