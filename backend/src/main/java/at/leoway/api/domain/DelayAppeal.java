package at.leoway.api.domain;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * A delay appeal (#136, F07): one lateness entry, the delay record behind it and a verification token. Only the
 * token's SHA-256 hash is stored (S03). A revoked or expired appeal's link shows "Link not valid".
 */
@Entity
@Table(name = "delay_appeal")
public class DelayAppeal extends PanacheEntityBase {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    public Long id;

    @Column(name = "student_id", nullable = false)
    public Long studentId;

    @Column(name = "lateness_entry_id", nullable = false)
    public Long latenessEntryId;

    @Column(name = "delay_record_id", nullable = false)
    public Long delayRecordId;

    /** The record is the arrival at the school stop; false: the departure from the home stop. */
    @Column(name = "at_school", nullable = false)
    public boolean atSchool;

    @Column(name = "token_hash", nullable = false)
    public byte[] tokenHash;

    @Column(name = "created_at", nullable = false)
    public Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    public Instant expiresAt;

    @Column(name = "revoked_at")
    public Instant revokedAt;

    public boolean validAt(Instant now) {
        return revokedAt == null && now.isBefore(expiresAt);
    }
}
