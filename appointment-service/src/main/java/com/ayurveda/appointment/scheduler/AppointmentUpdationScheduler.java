package com.ayurveda.appointment.scheduler;

import com.ayurveda.appointment.enums.BookingStatus;
import com.ayurveda.appointment.enums.FollowUpStatus;
import com.ayurveda.appointment.repository.AppointmentBookingRepository;
import com.ayurveda.appointment.repository.FollowUpRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

@Slf4j
@Component
public class AppointmentUpdationScheduler {

    @Autowired
    AppointmentBookingRepository appointmentBookingRepository;

    @Autowired
    FollowUpRepository followUpRepository;

    private static int test = 0;

    @Scheduled(cron = "0 5 0 * * *")
    public void schedulerToUpdateUnvisitedAppointmentAndFollowUps(){
        int updatedBooking = appointmentBookingRepository.updateUnvisitedAppointments(BookingStatus.NOT_VISITED,
                LocalDate.now(),
                List.of(BookingStatus.SCHEDULED, BookingStatus.RESCHEDULED));
        log.info("{} bookings marked not visited.", updatedBooking);

        int updateFollowUps = followUpRepository.updateUnvisitedFollowUps(FollowUpStatus.MISSED,
                LocalDateTime.now(),
                List.of(FollowUpStatus.UPCOMING));
        log.info("{} followUps marked missed.", updateFollowUps);
    }

}
