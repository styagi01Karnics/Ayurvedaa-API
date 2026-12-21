package com.ayurveda.appointment.scheduler;

import com.ayurveda.appointment.client.AuthServiceClient;
import com.ayurveda.appointment.dto.TenantSchemaContext;
import com.ayurveda.appointment.entity.AppointmentBooking;
import com.ayurveda.appointment.enums.BookingStatus;
import com.ayurveda.appointment.enums.FollowUpStatus;
import com.ayurveda.appointment.repository.AppointmentBookingRepository;
import com.ayurveda.appointment.repository.FollowUpRepository;
import com.ayurveda.common.ApiResponse;
import com.ayurveda.common.tenant.TenantContext;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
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

    @Autowired
    AuthServiceClient authServiceClient;

    @Value("${internal.api-key}")
    String internalKey;

    @Scheduled(cron = "0 5 0 * * *")
    public void schedulerToUpdateUnvisitedAppointmentAndFollowUps(){

        ApiResponse<List<TenantSchemaContext>> schemas = authServiceClient.listSchemas(internalKey).getBody();
        if(schemas != null){
            for(TenantSchemaContext t: schemas.getData()){
                TenantContext.set(t.getId(), t.getTenantCode(), t.getSchemaName());
                int updatedBooking = appointmentBookingRepository.updateUnvisitedAppointments(BookingStatus.NOT_VISITED,
                        LocalDate.now(),
                        List.of(BookingStatus.SCHEDULED, BookingStatus.RESCHEDULED));
                log.info("{} bookings marked not visited for tenant with code : {}", updatedBooking, t.getTenantCode());

                int updateFollowUps = followUpRepository.updateUnvisitedFollowUps(FollowUpStatus.MISSED,
                        LocalDateTime.now(),
                        List.of(FollowUpStatus.UPCOMING));
                log.info("{} followUps marked missed for tenant with code {}", updateFollowUps, t.getTenantCode());
                TenantContext.clear();
            }
        }

    }

}
