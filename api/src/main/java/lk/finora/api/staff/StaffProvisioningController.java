package lk.finora.api.staff;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lk.finora.api.common.error.ApiException;
import lk.finora.api.security.CurrentUser;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import tools.jackson.databind.JsonNode;

/** T72 (D66): ADMIN creates ACTIVE STAFF accounts with a password, lists them and disables/enables them. */
@RestController
final class StaffProvisioningController {
    private final StaffProvisioningService staff;

    StaffProvisioningController(StaffProvisioningService staff) { this.staff = staff; }

    @PostMapping("/api/v1/admin/staff")
    ResponseEntity<StaffProvisioningService.Staff> create(@Valid @RequestBody CreateStaff payload) {
        return ResponseEntity.status(HttpStatus.CREATED).cacheControl(CacheControl.noStore())
                .body(staff.create(CurrentUser.id(), payload.email(), payload.fullName(), payload.password()));
    }

    @GetMapping("/api/v1/admin/staff")
    List<StaffProvisioningService.Staff> list() { return staff.list(); }

    @PatchMapping("/api/v1/admin/staff/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void enable(@PathVariable long id, @RequestBody JsonNode payload) {
        if (!payload.isObject() || payload.size() != 1 || !payload.path("enabled").isBoolean()) {
            throw ApiException.badRequest("Expected an enabled boolean");
        }
        staff.setEnabled(id, payload.path("enabled").asBoolean());
    }

    /** D09 password rule, as at registration and for ADMIN creation (T59). */
    record CreateStaff(@NotBlank @Email @Size(max = 254) String email,
            @NotBlank @Size(max = 100) String fullName,
            @NotBlank @Size(min = 8, max = 72)
            @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*[0-9]).*$", message = "must contain at least one letter and one digit")
            String password) {
        @Override public String toString() { return "Staff creation request"; }
    }
}
