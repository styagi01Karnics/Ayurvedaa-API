package com.ayurveda.appointment.repository;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.ayurveda.appointment.entity.FollowUp;
import com.ayurveda.appointment.enums.FollowUpStatus;
import org.springframework.transaction.annotation.Transactional;

@Repository
public interface FollowUpRepository extends JpaRepository<FollowUp, UUID> {

    Optional<FollowUp> findByIdAndDeletedFalse(UUID id);

    List<FollowUp> findAllByDeletedFalseOrderByAppointmentDateAsc();

    List<FollowUp> findAllByPatientIdAndDeletedFalseOrderByAppointmentDateAsc(UUID patientId);

    List<FollowUp> findAllByAssignedDoctorIdAndDeletedFalseOrderByAppointmentDateAsc(UUID assignedDoctorId);

    @Query("""
            SELECT DISTINCT f.sourceBookingId
            FROM FollowUp f
            WHERE f.deleted = false
              AND f.sourceBookingId IS NOT NULL
              AND f.sourceBookingId IN :bookingIds
            """)
    List<UUID> findSourceBookingIdsWithFollowUp(@Param("bookingIds") Collection<UUID> bookingIds);

    @Query("""
            SELECT EXTRACT(MONTH FROM f.appointmentDate), COUNT(f)
            FROM FollowUp f
            WHERE f.deleted = false
              AND f.status <> :cancelled
              AND f.appointmentDate >= :from
              AND f.appointmentDate < :to
            GROUP BY EXTRACT(MONTH FROM f.appointmentDate)
            """)
    List<Object[]> countByAppointmentMonth(
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("cancelled") FollowUpStatus cancelled);

    @Query("""
            SELECT EXTRACT(MONTH FROM f.appointmentDate), COUNT(f)
            FROM FollowUp f
            WHERE f.deleted = false
              AND f.assignedDoctorId = :doctorId
              AND f.status <> :cancelled
              AND f.appointmentDate >= :from
              AND f.appointmentDate < :to
            GROUP BY EXTRACT(MONTH FROM f.appointmentDate)
            """)
    List<Object[]> countByAppointmentMonthForDoctor(
            @Param("doctorId") UUID doctorId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("cancelled") FollowUpStatus cancelled);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Transactional
    @Query("""
            Update FollowUp f
            SET f.status = :newStatus
            WHERE f.appointmentDate < :date
            AND f.status in :statusToUpdate
            """)
    int updateUnvisitedFollowUps(@Param("newStatus") FollowUpStatus newStatus, @Param("date") LocalDateTime date, @Param("statusToUpdate") List<FollowUpStatus> statusToUpdate);

    @Query("""
            Select f from FollowUp f
            WHERE f.assignedDoctorId = :doctorId
            AND f.appointmentDate = :date
            AND f.status IN :statuses
            """)
    List<FollowUp> findByDoctorIdAndDateTimeAndStatusIn(@Param("doctorId") UUID doctorId, @Param("date") LocalDateTime date, @Param("statuses") List<FollowUpStatus> statuses);

}
