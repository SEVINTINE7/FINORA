-- T72 (D66, D74): staff sign in like every other role. STAFF still waiting for activation never signed in and
-- hold no data, so they are deleted; an ADMIN re-creates them with a password. Every foreign key to users
-- cascades or sets null.
DELETE u FROM users u
JOIN staff_activations a ON a.staff_id = u.id
WHERE u.role = 'STAFF';

DROP TABLE staff_activations;
