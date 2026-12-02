package lk.finora.api.support;

import lk.finora.api.notification.AlertType;
import lk.finora.api.notification.DeviceService;
import lk.finora.api.notification.PushSender;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * T79: tells the user's phones that staff replied. The push carries only the type, so no message text,
 * subject or name leaves the server; the app shows a fixed sentence. Best effort: a failure never fails the reply.
 */
@Component
class SupportNotifier {
    private final DeviceService devices;
    private final PushSender push;

    SupportNotifier(DeviceService devices, PushSender push) {
        this.devices = devices;
        this.push = push;
    }

    void staffReplied(long owner) {
        try {
            var result = push.send(devices.tokens(owner), AlertType.SUPPORT_REPLY);
            if (!result.invalidTokens().isEmpty()) devices.forget(result.invalidTokens());
        } catch (RuntimeException failure) {
            LoggerFactory.getLogger(SupportNotifier.class).warn("Support reply push failed: {}",
                    failure.getClass().getSimpleName());
        }
    }
}
