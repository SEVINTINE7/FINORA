package lk.finora.app.data.repo;

import java.util.Map;
import lk.finora.app.data.repo.AccountRepository.ProtectedRequests;
import okhttp3.Call;
import okhttp3.Request;

/** T72 (D66): ADMIN creates ACTIVE STAFF with a password, lists them and disables/enables them; ADMIN counts. */
public final class StaffProvisioningRepository {
    public record Staff(long id, String email, String fullName, String status) {}
    public record AdminCounts(Long activeUsers, Long disabledUsers, Long staff, Long openTickets, Long activeFormats) {}

    private final ProtectedRequests requests;
    public StaffProvisioningRepository(ProtectedRequests requests) { this.requests = requests; }

    public Call list() { return requests.call(admin("").build()); }
    public Call counts() {
        var url = requests.origin().newBuilder().encodedPath("/api/v1/admin/stats").build();
        return requests.call(new Request.Builder().url(url).build());
    }
    public Call create(String email, String fullName, String password) {
        return requests.call(admin("").post(AccountRepository.json(Map.of("email", email, "fullName", fullName,
                "password", password))).build());
    }
    public Call setEnabled(long id, boolean enabled) {
        return requests.call(admin("/" + id).patch(AccountRepository.json(Map.of("enabled", enabled))).build());
    }
    private Request.Builder admin(String path) {
        return new Request.Builder().url(requests.origin().newBuilder().encodedPath("/api/v1/admin/staff" + path).build());
    }
}
