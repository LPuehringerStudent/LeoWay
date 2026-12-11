package at.leoway.api.domain;

import io.quarkus.hibernate.orm.panache.PanacheEntityBase;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;

/**
 * A student's last lesson on {@code lessonDate} as of the last sync (#119). {@code endAt} is null
 * if no lesson takes place that day; {@code plannedEndAt} counts cancelled lessons too, so an early
 * finish shows as a difference.
 */
@Entity
@Table(name = "last_lesson")
public class LastLessonCache extends PanacheEntityBase {
    @Id
    @Column(name = "student_id")
    public Long studentId;

    @Column(name = "lesson_date", nullable = false)
    public LocalDate lessonDate;

    @Column(name = "end_at")
    public Instant endAt;

    @Column(name = "planned_end_at")
    public Instant plannedEndAt;

    @Column(name = "synced_at", nullable = false)
    public Instant syncedAt;

    /**
     * Lessons end earlier than the timetable said (cancelled or shortened at the end of the day).
     */
    public boolean endsEarly() {
        return endAt != null && plannedEndAt != null && endAt.isBefore(plannedEndAt);
    }
}
