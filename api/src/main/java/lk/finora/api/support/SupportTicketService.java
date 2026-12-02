package lk.finora.api.support;

import java.sql.Statement;
import java.util.List;
import lk.finora.api.common.error.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
class SupportTicketService {
    /** Open or in-progress requests one user may have at a time (T79). */
    static final int MAX_ACTIVE = 5;
    /** Messages per request after the first (T79). */
    static final int MAX_MESSAGES = 200;
    private final JdbcTemplate jdbc;

    SupportTicketService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    long create(long user, String subject, String body) {
        return create(user, subject, body, null);
    }

    long create(long user, String subject, String body, String errorCode) {
        SupportCopy option = SupportCopy.ticket(subject, body);
        String expected = switch (option) {
            case SIGN_IN -> "SIGN_IN_FAILED";
            case NAVIGATION -> "NAVIGATION_HELP";
            case SMS_PERMISSION -> "SMS_PERMISSION_DENIED";
            case LANGUAGE -> "LANGUAGE_UPDATE_FAILED";
        };
        if (errorCode != null && !expected.equals(errorCode)) {
            throw ApiException.badRequest("Unsupported help error code");
        }
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var insert = connection.prepareStatement(
                    "INSERT INTO support_tickets (user_id, subject, body, error_code) VALUES (?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            insert.setLong(1, user);
            insert.setString(2, option.subject);
            insert.setString(3, option.userBody);
            insert.setString(4, errorCode);
            return insert;
        }, key);
        return java.util.Objects.requireNonNull(key.getKey()).longValue();
    }

    List<Ticket> own(long user) {
        return read("SELECT id, subject, body, status, error_code FROM support_tickets WHERE user_id = ? ORDER BY id DESC LIMIT 100", user);
    }

    List<Ticket> staff(long staff) {
        return read("""
                SELECT id, IF(staff_id IS NULL, NULL, subject) AS subject,
                       IF(staff_id IS NULL, NULL, body) AS body,
                       IF(staff_id IS NULL, NULL, error_code) AS error_code, status
                FROM support_tickets
                WHERE (staff_id IS NULL AND status = 'OPEN') OR staff_id = ?
                ORDER BY id DESC LIMIT 100
                """, staff);
    }

    private List<Ticket> read(String sql, Object... args) {
        return jdbc.query(sql, (row, index) -> new Ticket(row.getLong("id"), row.getString("subject"),
                row.getString("body"), row.getString("status"), row.getString("error_code")), args);
    }

    void claim(long staff, long ticket) {
        if (jdbc.update("""
                UPDATE support_tickets SET staff_id = ?, status = 'IN_PROGRESS'
                WHERE id = ? AND staff_id IS NULL AND status = 'OPEN'
                """, staff, ticket) != 1) throw missing();
    }

    void close(long staff, long ticket) {
        if (jdbc.update("""
                UPDATE support_tickets SET status = 'CLOSED', closed_at = CURRENT_TIMESTAMP(6)
                WHERE id = ? AND staff_id = ? AND status = 'IN_PROGRESS'
                """, ticket, staff) != 1) throw missing();
    }

    @Transactional
    public long reply(long staff, long ticket, long revision, String language) {
        var assigned = jdbc.queryForList("""
                SELECT id FROM support_tickets
                WHERE id = ? AND staff_id = ? AND status = 'IN_PROGRESS' FOR UPDATE
                """, Long.class, ticket, staff);
        if (assigned.isEmpty()) throw missing();
        if (!"EN".equals(language) && !"SI".equals(language)) {
            throw ApiException.badRequest("Unsupported reply language");
        }
        var replies = jdbc.query("""
                SELECT english, sinhala FROM support_reply_revisions WHERE id = ? AND state = 'ACTIVE' FOR UPDATE
                """, (row, index) -> row.getString("EN".equals(language) ? "english" : "sinhala"), revision);
        if (replies.isEmpty()) throw missing();
        var body = replies.get(0);
        jdbc.update("INSERT INTO ticket_replies (ticket_id, author_id, body) VALUES (?, ?, ?)", ticket, staff, body);
        jdbc.update("UPDATE support_tickets SET updated_at = CURRENT_TIMESTAMP(6) WHERE id = ?", ticket);
        return owner(ticket);
    }

    // ---- T79 support chat (D84) ----

    /** "Something else": the user's own subject and message, checked by {@link SupportText}. */
    @Transactional
    public long createCustom(long user, String subject, String body) {
        String title = SupportText.subject(subject);
        String text = SupportText.body(body);
        jdbc.queryForList("SELECT id FROM users WHERE id = ? FOR UPDATE", Long.class, user);
        Integer active = jdbc.queryForObject(
                "SELECT COUNT(*) FROM support_tickets WHERE user_id = ? AND status <> 'CLOSED'", Integer.class, user);
        if (active != null && active >= MAX_ACTIVE) {
            throw new ApiException("CONFLICT", HttpStatus.CONFLICT, "Wait for an open request to be closed first");
        }
        var key = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            var insert = connection.prepareStatement(
                    "INSERT INTO support_tickets (user_id, subject, body) VALUES (?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            insert.setLong(1, user);
            insert.setString(2, title);
            insert.setString(3, text);
            return insert;
        }, key);
        return java.util.Objects.requireNonNull(key.getKey()).longValue();
    }

    /** The owner's view of a request; the first message is the request itself. Another user's request is 404. */
    Thread ownerThread(long owner, long ticket) {
        return thread("WHERE id = ? AND user_id = ?", ticket, owner);
    }

    /** Only the staff member who claimed the request can read it. */
    Thread staffThread(long staff, long ticket) {
        return thread("WHERE id = ? AND staff_id = ?", ticket, staff);
    }

    /** The owner can add messages until the request is closed. */
    @Transactional
    public void ownerMessage(long owner, long ticket, String body) {
        String text = SupportText.body(body);
        lockTicket("WHERE id = ? AND user_id = ? AND status <> 'CLOSED'", ticket, owner);
        insertMessage(ticket, owner, "USER", text);
    }

    /** The claiming staff member can write while the request is in progress. Returns the owner to notify. */
    @Transactional
    public long staffMessage(long staff, long ticket, String body) {
        String text = SupportText.body(body);
        lockTicket("WHERE id = ? AND staff_id = ? AND status = 'IN_PROGRESS'", ticket, staff);
        insertMessage(ticket, staff, "STAFF", text);
        return owner(ticket);
    }

    /** Erases closed requests and their messages 6 months after closing. Returns how many were erased. */
    @Transactional
    public int purgeClosed() {
        int erased = jdbc.update("""
                DELETE FROM support_tickets
                WHERE status = 'CLOSED' AND closed_at < CURRENT_TIMESTAMP(6) - INTERVAL 6 MONTH
                """);
        if (erased > 0) {
            // Only the count is kept: no ids, users or text (rule 4).
            jdbc.update("""
                    INSERT INTO audit_events (actor_id, action, target_type, target_id, reason)
                    VALUES (NULL, 'SUPPORT_PURGE', 'SUPPORT_TICKET', NULL, ?)
                    """, "Erased " + erased + " closed requests");
        }
        return erased;
    }

    private record Head(long id, String subject, String body, String status, long sentAt) {}

    private Thread thread(String where, long ticket, long party) {
        var heads = jdbc.query("SELECT id, subject, body, status, ROUND(UNIX_TIMESTAMP(created_at) * 1000) AS sent "
                + "FROM support_tickets " + where, (row, n) -> new Head(row.getLong("id"), row.getString("subject"),
                row.getString("body"), row.getString("status"), row.getLong("sent")), ticket, party);
        if (heads.isEmpty()) throw missing();
        var head = heads.get(0);
        var messages = new java.util.ArrayList<Message>();
        messages.add(new Message(0, "USER", head.body(), head.sentAt()));
        messages.addAll(jdbc.query("""
                SELECT id, author_role, body, ROUND(UNIX_TIMESTAMP(created_at) * 1000) AS sent
                FROM ticket_replies WHERE ticket_id = ? ORDER BY id LIMIT ?
                """, (row, n) -> new Message(row.getLong("id"), row.getString("author_role"),
                row.getString("body"), row.getLong("sent")), ticket, MAX_MESSAGES));
        return new Thread(head.id(), head.subject(), head.status(), messages);
    }

    private void lockTicket(String where, long ticket, long party) {
        if (jdbc.queryForList("SELECT id FROM support_tickets " + where + " FOR UPDATE", Long.class, ticket, party)
                .isEmpty()) throw missing();
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM ticket_replies WHERE ticket_id = ?",
                Integer.class, ticket);
        if (count != null && count >= MAX_MESSAGES) {
            throw new ApiException("CONFLICT", HttpStatus.CONFLICT, "This request is full. Start a new request");
        }
    }

    private void insertMessage(long ticket, long author, String role, String text) {
        jdbc.update("INSERT INTO ticket_replies (ticket_id, author_id, author_role, body) VALUES (?, ?, ?, ?)",
                ticket, author, role, text);
        jdbc.update("UPDATE support_tickets SET updated_at = CURRENT_TIMESTAMP(6) WHERE id = ?", ticket);
    }

    private long owner(long ticket) {
        return jdbc.queryForObject("SELECT user_id FROM support_tickets WHERE id = ?", Long.class, ticket);
    }

    List<Reply> replies(long owner, long ticket) {
        if (read("SELECT id, subject, body, status, error_code FROM support_tickets WHERE id = ? AND user_id = ?",
                ticket, owner).isEmpty()) throw missing();
        return jdbc.query("""
                SELECT r.body FROM ticket_replies r JOIN support_tickets t ON t.id = r.ticket_id
                WHERE t.id = ? AND t.user_id = ? AND r.author_role = 'STAFF' ORDER BY r.id LIMIT 100
                """, (row, n) -> new Reply(row.getString("body")), ticket, owner);
    }

    private static ApiException missing() { return ApiException.notFound("Support item unavailable"); }

    void draft(long staff, String topic) {
        var copy = SupportCopy.topic(topic);
        jdbc.update("INSERT INTO support_reply_revisions (topic, english, sinhala, draft_by) VALUES (?, ?, ?, ?)",
                copy.name(), copy.replyEn, copy.replySi, staff);
    }

    List<Revision> catalog() {
        return jdbc.query("""
                SELECT id, topic, state, english, sinhala FROM support_reply_revisions ORDER BY id DESC LIMIT 100
                """, (row, n) -> new Revision(row.getLong("id"), row.getString("topic"),
                        row.getString("state"), row.getString("english"), row.getString("sinhala")));
    }

    void review(long staff, long revision) {
        try {
            if (jdbc.update("""
                    UPDATE support_reply_revisions SET state = 'ACTIVE', reviewed_by = ?
                    WHERE id = ? AND state = 'DRAFT' AND draft_by <> ?
                    """, staff, revision, staff) != 1) throw missing();
        } catch (org.springframework.dao.DuplicateKeyException alreadyActive) {
            throw new ApiException("CONFLICT", HttpStatus.CONFLICT, "Retire the active revision first");
        }
    }

    void retire(long revision) {
        if (jdbc.update("UPDATE support_reply_revisions SET state = 'RETIRED' WHERE id = ? AND state <> 'RETIRED'",
                revision) != 1) throw missing();
    }

    record Ticket(long id, String subject, String body, String status,
            @com.fasterxml.jackson.annotation.JsonProperty("error_code") String errorCode) {}
    record Reply(String body) {}
    /** One chat message. author is USER or STAFF; sentAt is epoch milliseconds. */
    record Message(long id, String author, String body, long sentAt) {}
    record Thread(long id, String subject, String status, List<Message> messages) {}
    record Revision(long id, String topic, String state, String english, String sinhala) {}
}
