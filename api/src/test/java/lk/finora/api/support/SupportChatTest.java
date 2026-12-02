package lk.finora.api.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Map;
import lk.finora.api.user.Role;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;

/** T79/D84 support chat: free text both ways, privacy guard, read-only after close, 6-month erase. */
class SupportChatTest extends IntegrationTest {
    private static final String TICKETS = "/api/v1/support/tickets";
    private static final String STAFF = "/api/v1/staff/tickets";

    @Autowired private JdbcTemplate jdbc;
    @Autowired private SupportTicketService service;

    @Test void ownerAndClaimingStaffChatWhileOthersGet404() throws Exception {
        var owner = tokenFor(createUser(Role.USER));
        var otherUser = tokenFor(createUser(Role.USER));
        var staff = tokenFor(createUser(Role.STAFF));
        var otherStaff = tokenFor(createUser(Role.STAFF));
        long id = custom(owner, "Budget screen", "The budget screen shows the wrong month after I rotate the phone.");

        read(TICKETS + "/" + id + "/messages", owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.subject").value("Budget screen"))
                .andExpect(jsonPath("$.status").value("OPEN"))
                .andExpect(jsonPath("$.messages.length()").value(1))
                .andExpect(jsonPath("$.messages[0].author").value("USER"));
        read(TICKETS + "/" + id + "/messages", otherUser).andExpect(status().isNotFound());
        // Unclaimed: staff see neither the subject in the queue nor the thread
        read(STAFF, staff).andExpect(jsonPath("$[0].subject").isEmpty());
        read(STAFF + "/" + id + "/messages", staff).andExpect(status().isNotFound());
        send(STAFF + "/" + id + "/messages", staff, message("Hello")).andExpect(status().isNotFound());

        // The owner can add details before anyone claims it
        send(TICKETS + "/" + id + "/messages", owner, message("It happens on Android 14."))
                .andExpect(status().isNoContent());
        send(STAFF + "/" + id + "/claim", staff, "").andExpect(status().isNoContent());
        read(STAFF + "/" + id + "/messages", otherStaff).andExpect(status().isNotFound());
        send(STAFF + "/" + id + "/messages", otherStaff, message("Hi")).andExpect(status().isNotFound());
        send(STAFF + "/" + id + "/messages", staff, message("Thanks. Which month do you see after rotating?"))
                .andExpect(status().isNoContent());
        send(TICKETS + "/" + id + "/messages", owner, message("It jumps back to January."))
                .andExpect(status().isNoContent());
        send(TICKETS + "/" + id + "/messages", otherUser, message("Me too")).andExpect(status().isNotFound());

        var thread = jsonMapper.readTree(read(STAFF + "/" + id + "/messages", staff).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        assertThat(thread.get("subject").asString()).isEqualTo("Budget screen");
        assertThat(thread.get("status").asString()).isEqualTo("IN_PROGRESS");
        var authors = new java.util.ArrayList<String>();
        thread.get("messages").forEach(item -> {
            authors.add(item.get("author").asString());
            assertThat(item.propertyNames()).containsExactlyInAnyOrder("id", "author", "body", "sentAt");
            assertThat(item.get("sentAt").asLong()).isPositive();
        });
        assertThat(authors).containsExactly("USER", "USER", "STAFF", "USER");
        // The old replies endpoint still returns staff messages only
        read(TICKETS + "/" + id + "/replies", owner).andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].body").value("Thanks. Which month do you see after rotating?"));
    }

    @Test void closedRequestsAreReadOnlyAndOnlyStaffClose() throws Exception {
        var owner = tokenFor(createUser(Role.USER));
        var staff = tokenFor(createUser(Role.STAFF));
        long id = custom(owner, "Export", "Where can I find the export option?");
        send(STAFF + "/" + id + "/claim", staff, "").andExpect(status().isNoContent());
        send(STAFF + "/" + id + "/close", owner, "").andExpect(status().isForbidden());
        send(STAFF + "/" + id + "/close", staff, "").andExpect(status().isNoContent());
        assertThat(jdbc.queryForObject("SELECT closed_at IS NOT NULL FROM support_tickets WHERE id = ?",
                Boolean.class, id)).isTrue();
        send(TICKETS + "/" + id + "/messages", owner, message("One more thing")).andExpect(status().isNotFound());
        send(STAFF + "/" + id + "/messages", staff, message("Anything else?")).andExpect(status().isNotFound());
        read(TICKETS + "/" + id + "/messages", owner).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CLOSED"));
        read(STAFF + "/" + id + "/messages", staff).andExpect(status().isOk());
    }

    @Test void sensitiveTextIsRejectedAndNeverStored() throws Exception {
        var owner = tokenFor(createUser(Role.USER));
        var staff = tokenFor(createUser(Role.STAFF));
        long id = custom(owner, "Help", "I have a question about budgets.");
        send(STAFF + "/" + id + "/claim", staff, "").andExpect(status().isNoContent());
        Integer before = jdbc.queryForObject("SELECT COUNT(*) FROM ticket_replies WHERE ticket_id = ?",
                Integer.class, id);
        for (String unsafe : List.of("My account is 0012 3456 7890", "card 4111-1111-1111-1111",
                "The OTP is 482913", "my pin: 1234", "password: hunter2", "Password is secret",
                "Rs. 2,500.00 debited from A/C XX1234", "Avl Bal LKR 10,000.00", "582913 is my OTP",
                "Call me on 0771234567")) {
            send(TICKETS + "/" + id + "/messages", owner, message(unsafe)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("SENSITIVE_TEXT"));
            send(STAFF + "/" + id + "/messages", staff, message(unsafe)).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value("SENSITIVE_TEXT"));
            send(TICKETS, owner, json(Map.of("custom", true, "subject", "Help", "body", unsafe)))
                    .andExpect(status().isBadRequest());
        }
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ticket_replies WHERE ticket_id = ?",
                Integer.class, id)).isEqualTo(before);
        for (String safe : List.of("The app crashed on 12/11 at 9 pm", "I forgot my password, what should I do?",
                "Budget for Rs 500 is not saving", "Error 404 on the bills screen", "Line one\nLine two")) {
            send(TICKETS + "/" + id + "/messages", owner, message(safe)).andExpect(status().isNoContent());
        }
        for (String invalid : List.of("", "   ", "x".repeat(SupportText.MAX_BODY + 1), "bell\u0007")) {
            send(TICKETS + "/" + id + "/messages", owner, message(invalid)).andExpect(status().isBadRequest());
        }
        send(TICKETS + "/" + id + "/messages", owner, "{\"body\":\"hi\",\"extra\":1}").andExpect(status().isBadRequest());
        send(TICKETS, owner, json(Map.of("custom", true, "subject", "x".repeat(SupportText.MAX_SUBJECT + 1),
                "body", "Hello"))).andExpect(status().isBadRequest());
        send(TICKETS, owner, json(Map.of("custom", false, "subject", "Help", "body", "Hello")))
                .andExpect(status().isBadRequest());
    }

    @Test void canonicalTopicsStillWorkAndActiveRequestsAreCapped() throws Exception {
        var owner = tokenFor(createUser(Role.USER));
        send(TICKETS, owner, "{\"subject\":\"Sign-in\",\"body\":\"I need help signing in.\"}")
                .andExpect(status().isCreated());
        for (int i = 1; i < SupportTicketService.MAX_ACTIVE; i++) custom(owner, "Question " + i, "Hello there");
        send(TICKETS, owner, json(Map.of("custom", true, "subject", "One more", "body", "Hello")))
                .andExpect(status().isConflict());
    }

    @Test void closedRequestsAreErasedSixMonthsAfterClosing() throws Exception {
        long user = createUser(Role.USER).getId();
        // closed_at = now - 6 months - 1 day (due) and now - 6 months + 1 day (not yet)
        long old = insertClosed(user, "INTERVAL 6 MONTH - INTERVAL 1 DAY");
        long recent = insertClosed(user, "INTERVAL 6 MONTH + INTERVAL 1 DAY");
        long open = custom(tokenFor(userRepository.findById(user).orElseThrow()), "Still open", "Hello");
        jdbc.update("UPDATE support_tickets SET created_at = CURRENT_TIMESTAMP(6) - INTERVAL 2 YEAR WHERE id = ?", open);
        jdbc.update("INSERT INTO ticket_replies (ticket_id, author_role, body) VALUES (?, 'STAFF', 'Done')", old);

        // Other committed test data may also be due, so only a lower bound is exact here
        assertThat(service.purgeClosed()).isGreaterThanOrEqualTo(1);
        var left = jdbc.queryForList("SELECT id FROM support_tickets WHERE user_id = ?", Long.class, user);
        assertThat(left).containsExactlyInAnyOrder(recent, open);
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM ticket_replies WHERE ticket_id = ?", Integer.class, old))
                .isZero();
        assertThat(jdbc.queryForObject("""
                SELECT reason FROM audit_events WHERE action = 'SUPPORT_PURGE' ORDER BY id DESC LIMIT 1
                """, String.class)).matches("Erased [0-9]+ closed requests");
        assertThat(service.purgeClosed()).isZero();
    }

    private long insertClosed(long user, String age) {
        jdbc.update("""
                INSERT INTO support_tickets (user_id, subject, body, status, closed_at)
                VALUES (?, 'Old', 'Old request', 'CLOSED', CURRENT_TIMESTAMP(6) - %s)
                """.formatted(age), user);
        return jdbc.queryForObject("SELECT MAX(id) FROM support_tickets WHERE user_id = ?", Long.class, user);
    }

    private long custom(String token, String subject, String body) throws Exception {
        var created = send(TICKETS, token, json(Map.of("custom", true, "subject", subject, "body", body)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return jsonMapper.readTree(created).get("id").asLong();
    }

    private String message(String body) {
        return json(Map.of("body", body));
    }

    private ResultActions read(String path, String token) throws Exception {
        return mockMvc.perform(get(path).header("Authorization", "Bearer " + token));
    }

    private ResultActions send(String path, String token, String body) throws Exception {
        return mockMvc.perform(post(path).header("Authorization", "Bearer " + token)
                .contentType("application/json").content(body));
    }
}
