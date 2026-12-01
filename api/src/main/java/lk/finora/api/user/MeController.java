package lk.finora.api.user;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import jakarta.validation.Valid;
import lk.finora.api.security.CurrentUser;
import lk.finora.api.user.dto.AlertSettings;
import lk.finora.api.user.dto.ChangeEmailRequest;
import lk.finora.api.user.dto.ChangePasswordRequest;
import lk.finora.api.user.dto.ConfirmEmailRequest;
import lk.finora.api.user.dto.MeResponse;
import lk.finora.api.user.dto.UpdateLanguageRequest;
import lk.finora.api.user.dto.UpdateMeRequest;
import lk.finora.api.user.dto.UpdateNameRequest;

/** The logged-in user's own account settings. USER role only (T06 rules). */
@RestController
@RequestMapping("/api/v1/me")
public class MeController {

    private final MeService meService;
    private final ProfileCredentialsService credentials;

    public MeController(MeService meService, ProfileCredentialsService credentials) {
        this.meService = meService;
        this.credentials = credentials;
    }

    @GetMapping
    public MeResponse getMe() {
        return meService.getMe(CurrentUser.id());
    }

    @PutMapping
    public MeResponse updateMe(@Valid @RequestBody UpdateMeRequest request) {
        return meService.updateMe(CurrentUser.id(), request);
    }

    /** D60: language-only update used by the app's language picker. */
    @PatchMapping
    public MeResponse updateLanguage(@Valid @RequestBody UpdateLanguageRequest request) {
        return meService.updateLanguage(CurrentUser.id(), request);
    }

    @PatchMapping("/name")
    public MeResponse updateName(@Valid @RequestBody UpdateNameRequest request) {
        return meService.updateName(CurrentUser.id(), request);
    }

    @PutMapping("/alerts")
    public MeResponse updateAlerts(@Valid @RequestBody AlertSettings request) {
        return meService.updateAlerts(CurrentUser.id(), request);
    }

    @PostMapping("/consent/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdrawConsent() {
        meService.withdrawConsent(CurrentUser.id());
    }

    /** T74/D78: signs the user out on every device, this one included. */
    @PostMapping("/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changePassword(@Valid @RequestBody ChangePasswordRequest request) {
        credentials.changePassword(CurrentUser.id(), request);
    }

    /** T74/D78: emails a 6-digit code to the new address. */
    @PostMapping("/email")
    @ResponseStatus(HttpStatus.ACCEPTED)
    public void requestEmailChange(@Valid @RequestBody ChangeEmailRequest request) {
        credentials.requestEmailChange(CurrentUser.id(), request);
    }

    /** T74/D78: saves the new email once the code matches; sessions stay valid. */
    @PostMapping("/email/confirm")
    public MeResponse confirmEmailChange(@Valid @RequestBody ConfirmEmailRequest request) {
        return credentials.confirmEmailChange(CurrentUser.id(), request);
    }
}
