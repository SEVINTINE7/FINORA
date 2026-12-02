package lk.finora.api.support;

import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** T79/D84: every night, erase support requests that were closed more than 6 months ago, with their messages. */
@Component
@Profile("!test")
@EnableScheduling
class SupportRetentionScheduler {
    private final SupportTicketService tickets;

    SupportRetentionScheduler(SupportTicketService tickets) {
        this.tickets = tickets;
    }

    @Scheduled(cron = "${finora.support.purge-cron:0 30 3 * * *}", zone = "Asia/Colombo")
    void purge() {
        int erased = tickets.purgeClosed();
        LoggerFactory.getLogger(SupportRetentionScheduler.class).info("Erased {} closed support requests", erased);
    }
}
