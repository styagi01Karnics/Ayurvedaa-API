package com.ayurveda.appointment.service.impl;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.ayurveda.appointment.client.NotificationServiceClient;
import com.ayurveda.appointment.dto.request.CreateNotificationRequest;
import com.ayurveda.appointment.enums.FollowUpStatus;
import com.ayurveda.appointment.enums.NotificationPriority;
import com.ayurveda.appointment.enums.NotificationType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import com.ayurveda.appointment.client.DoctorServiceClient;
import com.ayurveda.appointment.client.PatientServiceClient;
import com.ayurveda.appointment.common.Constants;
import com.ayurveda.appointment.dto.request.CreateAppointmentBookingRequest;
import com.ayurveda.appointment.dto.request.CreatePatientClientRequest;
import com.ayurveda.appointment.dto.request.RescheduleAppointmentBookingRequest;
import com.ayurveda.appointment.dto.response.AppointmentBookingResponse;
import com.ayurveda.appointment.dto.response.AppointmentStatsResponse;
import com.ayurveda.appointment.dto.response.ConsultationTypeItemResponse;
import com.ayurveda.appointment.dto.response.DashboardTodaysScheduleResponse;
import com.ayurveda.appointment.dto.response.DoctorSummaryResponse;
import com.ayurveda.appointment.dto.response.DoctorTodayScheduleResponse;
import com.ayurveda.appointment.dto.response.PatientAppointmentListItemResponse;
import com.ayurveda.appointment.dto.response.PatientSummaryResponse;
import com.ayurveda.appointment.entity.AppointmentAyurvedicAssessment;
import com.ayurveda.appointment.entity.AppointmentBooking;
import com.ayurveda.appointment.entity.AppointmentConsultationType;
import com.ayurveda.appointment.entity.AppointmentTherapy;
import com.ayurveda.appointment.entity.ConsultationTypeMaster;
import com.ayurveda.appointment.entity.DoshaMaster;
import com.ayurveda.appointment.entity.TreatmentCategoryMaster;
import com.ayurveda.appointment.enums.BookingStatus;
import com.ayurveda.appointment.enums.PatientListTab;
import com.ayurveda.appointment.mapper.AppointmentBookingMapper;
import com.ayurveda.appointment.mapper.ConsultationTypeMapper;
import com.ayurveda.appointment.repository.AppointmentAyurvedicAssessmentRepository;
import com.ayurveda.appointment.repository.AppointmentBookingRepository;
import com.ayurveda.appointment.repository.AppointmentConsultationTypeRepository;
import com.ayurveda.appointment.repository.AppointmentTherapyRepository;
import com.ayurveda.appointment.repository.ConsultationTypeMasterRepository;
import com.ayurveda.appointment.repository.DoshaMasterRepository;
import com.ayurveda.appointment.repository.FollowUpRepository;
import com.ayurveda.appointment.repository.TreatmentCategoryRepository;
import com.ayurveda.appointment.service.AppointmentBookingService;
import com.ayurveda.appointment.util.AppMessages;
import com.ayurveda.common.ApiResponse;
import com.ayurveda.common.DashboardPeriod;
import com.ayurveda.common.activity.ActivityActionType;
import com.ayurveda.common.activity.ActivityLogPublisher;
import com.ayurveda.common.constant.AppConstants;
import com.ayurveda.common.dto.PagedResponse;
import com.ayurveda.common.exception.BadRequestException;
import com.ayurveda.common.exception.ResourceNotFoundException;
import com.ayurveda.common.notification.EmailNotificationPublisher;
import com.ayurveda.common.util.PageRequests;
import com.ayurveda.common.validation.IdProofValidator;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

import static com.ayurveda.appointment.common.Constants.INDIA;

@Slf4j
@Service
@RequiredArgsConstructor
@Transactional
public class AppointmentBookingServiceImpl implements AppointmentBookingService {

    private final AppointmentBookingRepository appointmentBookingRepository;
    private final AppointmentBookingMapper appointmentBookingMapper;
    private final AppointmentConsultationTypeRepository appointmentConsultationTypeRepository;
    private final ConsultationTypeMasterRepository consultationTypeMasterRepository;
    private final ConsultationTypeMapper consultationTypeMapper;
    private final AppointmentTherapyRepository appointmentTherapyRepository;
    private final TreatmentCategoryRepository treatmentCategoryRepository;
    private final AppointmentAyurvedicAssessmentRepository appointmentAyurvedicAssessmentRepository;
    private final DoshaMasterRepository doshaMasterRepository;
    private final FollowUpRepository followUpRepository;
    private final PatientServiceClient patientServiceClient;
    private final DoctorServiceClient doctorServiceClient;
    private final ActivityLogPublisher activityLogPublisher;
    private final EmailNotificationPublisher emailNotificationPublisher;
    private final NotificationServiceClient notificationServiceClient;

    @Value("${appointment.first-slot}")
    LocalTime firstSlot;

    @Value("${appointment.last-slot}")
    LocalTime lastSlot;

    @Override
    @Transactional
    public ApiResponse<AppointmentBookingResponse> createAppointment(
            CreateAppointmentBookingRequest request) {

        log.info("Starting appointment booking for patient: {}",
                request.getPatient().getFullName());

        IdProofValidator.validate(
                request.getPatient().getIdProofType(),
                request.getPatient().getIdProofNumber());

        DoctorSummaryResponse doctor =
                fetchDoctor(request.getAssignedDoctorId());

        ensureDoctorSlotAvailable(
                request.getAssignedDoctorId(),
                request.getRegistrationDate(),
                request.getSlotTime(),
                null);

        validateDateAndSlotTime(request.getRegistrationDate(), request.getSlotTime());

        ApiResponse<PatientSummaryResponse> patientResponse =
                patientServiceClient.createPatient(
                        CreatePatientClientRequest.from(request.getPatient()));

        if (patientResponse == null
                || !patientResponse.isSuccess()
                || patientResponse.getData() == null) {

            String message = patientResponse != null && StringUtils.hasText(patientResponse.getMessage())
                    ? patientResponse.getMessage()
                    : AppConstants.UNABLE_TO_CREATE_PATIENT;
            throw new BadRequestException(message);
        }

        PatientSummaryResponse patient = patientResponse.getData();

        AppointmentBooking appointment =
                appointmentBookingMapper.toEntity(request, patient.getId());

        appointment.setBookingStatus(BookingStatus.SCHEDULED);

        AppointmentBooking savedAppointment =
                appointmentBookingRepository.save(appointment);

        List<ConsultationTypeItemResponse> consultationTypes =
                saveConsultationTypes(savedAppointment.getId(), request.getConsultationTypeIds());

        log.info("Appointment created successfully with id: {}",
                savedAppointment.getId());

        activityLogPublisher.record(
                "Appointments",
                ActivityActionType.CREATED,
                "Appointment " + savedAppointment.getId());

        AppointmentBookingResponse response =
                appointmentBookingMapper.toResponse(
                        savedAppointment,
                        patient,
                        doctor);

        response.setConsultationTypes(consultationTypes);

        emailAppointmentBooked(patient, doctor, savedAppointment);

        CreateNotificationRequest notificationRequestForAdmin = CreateNotificationRequest.builder()
                .type(NotificationType.APPOINTMENT)
                .priority(NotificationPriority.MEDIUM)
                .recipientRole("ADMIN")
                .title("Appointment Created")
                .message("Appointment was created for the doctor with id : "+ request.getAssignedDoctorId().toString() +" for date and time " +request.getRegistrationDate().toString() + " " + request.getSlotTime().toString() + ".")
                .build();

        CreateNotificationRequest notificationRequestForDoctor = CreateNotificationRequest.builder()
                .recipientUserId(request.getAssignedDoctorId())
                .type(NotificationType.APPOINTMENT)
                .priority(NotificationPriority.MEDIUM)
                .recipientRole("DOCTOR")
                .title("Appointment Created")
                .message("Appointment created on date and time : " + request.getRegistrationDate() + " - " + request.getSlotTime())
                .build();
        notificationServiceClient.createNotification(notificationRequestForAdmin);
        notificationServiceClient.createNotification(notificationRequestForDoctor);

        return ApiResponse.success(AppMessages.PATIENT_CREATED_AND_APPOINTMENT_BOOKED, response);
    }

    private void validateDateAndSlotTime(LocalDate registrationDate, LocalTime slotTime) {
        if(registrationDate.isBefore(LocalDate.now())){
            throw new BadRequestException(AppMessages.APPOINTMENT_DATE_IN_PAST);
        }
//        if(slotTime.isBefore(firstSlot) || slotTime.isAfter(lastSlot)){
//            throw new BadRequestException(String.format(AppMessages.APPOINTMENT_TIME_OUT_OF_RANGE, firstSlot, lastSlot));
//        }
        if(registrationDate.isBefore(LocalDate.now().plusDays(1)) && slotTime.isBefore(LocalTime.now())){
            throw new BadRequestException(AppMessages.APPOINTMENT_TIME_IN_PAST);
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<AppointmentBookingResponse> getAppointmentById(UUID bookingId) {

        log.info("Fetching appointment with id: {}", bookingId);

        AppointmentBooking appointment = findActiveBooking(bookingId);

        return ApiResponse.success(toResponse(appointment));
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<PatientAppointmentListItemResponse>> getPatientList(
            PatientListTab statusTab,
            String search,
            BookingStatus bookingStatus,
            UUID consultationTypeId,
            UUID doshaId,
            UUID doctorId,
            int page,
            int size) {

        log.info("Fetching {} patient list. status={}, visitTypeId={}, doshaId={}, doctorId={}, search={}, page={}, size={}",
                statusTab, bookingStatus, consultationTypeId, doshaId, doctorId, search, page, size);
        String status = getStatusValue(statusTab);
        List<PatientSummaryResponse> patients = getPatientByStatus(page, size, status);
        Set<UUID> patientIds = patients.stream()
                .map(PatientSummaryResponse::getId)
                .collect(Collectors.toSet());


        List<AppointmentBooking> bookings = appointmentBookingRepository.findPatientList(
                patientIds, doctorId, consultationTypeId, doshaId);


        if (bookings.isEmpty()) {
            return ApiResponse.success(
                    AppMessages.PATIENT_LIST_FETCHED, PagedResponse.of(List.of(), page, size, 0));
        }

        Map<UUID, List<ConsultationTypeItemResponse>> consultationTypesByBooking =
                loadConsultationTypes(bookings);
        Map<UUID, AppointmentAyurvedicAssessment> assessmentByPatient = loadAssessments(bookings);
        Map<UUID, String> doshaNameById = loadDoshaNames(assessmentByPatient.values());
        Map<UUID, PatientSummaryResponse> patientsById = mapPatientsToId(patients);
        Map<UUID, DoctorSummaryResponse> doctorsById = new HashMap<>();

        List<PatientAppointmentListItemResponse> items = new ArrayList<>();
        for (AppointmentBooking booking : bookings) {
            PatientSummaryResponse patient = patientsById.get(booking.getPatientId());
            DoctorSummaryResponse doctor = doctorsById.computeIfAbsent(
                    booking.getAssignedDoctorId(), this::fetchDoctorQuietly);

            if (!matchesPatientSearch(patient, search)) {
                continue;
            }

            AppointmentAyurvedicAssessment assessment =
                    assessmentByPatient.get(booking.getPatientId());

            items.add(PatientAppointmentListItemResponse.builder()
                    .bookingId(booking.getId())
                    .patientId(booking.getPatientId())
                    .patientCode(patient != null ? patient.getPatientCode() : null)
                    .patientFullName(patient != null ? patient.getFullName() : null)
                    .patientMobileNumber(patient != null ? patient.getMobileNumber() : null)
                    .assignedDoctorId(booking.getAssignedDoctorId())
                    .doctorName(doctor != null ? doctor.getDoctorName() : null)
                    .consultationTypes(consultationTypesByBooking.getOrDefault(booking.getId(), List.of()))
                    .appointmentDate(booking.getRegistrationDate())
                    .slotTime(booking.getSlotTime())
                    .bookingTime(resolveBookingDateTime(booking))
                    .doshaId(assessment != null ? assessment.getDoshaId() : null)
                    .doshaName(assessment != null
                            ? doshaNameById.get(assessment.getDoshaId())
                            : null)
                    .bookingStatus(booking.getBookingStatus())
                    .build());
        }

        long total = items.size();
        List<PatientAppointmentListItemResponse> pageItems = PageRequests.slice(items, page, size);
        return ApiResponse.success(
                AppMessages.PATIENT_LIST_FETCHED, PagedResponse.of(pageItems, page, size, total));
    }

    private Map<UUID, PatientSummaryResponse> mapPatientsToId(List<PatientSummaryResponse> patients) {
        Map<UUID, PatientSummaryResponse> responseMap = new HashMap<>();
        for(PatientSummaryResponse p: patients){
            responseMap.put(p.getId(), p);
        }
        return responseMap;
    }

    private List<PatientSummaryResponse> getPatientByStatus(int page, int size, String status) {
        try {
            ApiResponse<PagedResponse<PatientSummaryResponse>> response = patientServiceClient.getAllPatients(page, size, status);
            if (response == null || response.getData() == null || response.getData().getContent() == null) {
                throw new ResourceNotFoundException(AppConstants.FAILED_TO_FETCH_PATIENTS);
            }
            return response.getData().getContent();
        } catch (ResourceNotFoundException ex) {
            throw ex;
        } catch (feign.FeignException.NotFound ex) {
            throw new ResourceNotFoundException(AppConstants.FAILED_TO_FETCH_PATIENTS);
        }
    }

    private String getStatusValue(PatientListTab statusTab) {
        return switch (statusTab) {
            case PatientListTab.ACTIVE -> "ACTIVE";
            case PatientListTab.INACTIVE -> "INACTIVE";
            case PatientListTab.ALL -> null;
        };
    }

    private Set<BookingStatus> resolvePatientListStatuses(
            PatientListTab statusTab, BookingStatus bookingStatus) {

        Set<BookingStatus> tabStatuses = statusTab.getQueryStatuses();
        if (bookingStatus == null) {
            return tabStatuses;
        }
        if (!tabStatuses.contains(bookingStatus)) {
            throw new BadRequestException(AppMessages.INVALID_PATIENT_LIST_STATUS);
        }
        return EnumSet.of(bookingStatus);
    }

    /**
     * ACTIVE: open statuses, or closed (CANCELLED/COMPLETED) with a follow-up on this booking.
     * INACTIVE: closed statuses with no follow-up on this booking.
     */
    private List<AppointmentBooking> filterByFollowUpForPatientListTab(
            PatientListTab statusTab, List<AppointmentBooking> bookings) {

        if (bookings.isEmpty()) {
            return bookings;
        }

        Set<UUID> bookingIds = bookings.stream()
                .map(AppointmentBooking::getId)
                .collect(Collectors.toSet());

        Set<UUID> bookingIdsWithFollowUp = new HashSet<>(
                followUpRepository.findSourceBookingIdsWithFollowUp(bookingIds));

        return bookings.stream()
                .filter(booking -> matchesPatientListTab(statusTab, booking, bookingIdsWithFollowUp))
                .toList();
    }

    private boolean matchesPatientListTab(
            PatientListTab statusTab,
            AppointmentBooking booking,
            Set<UUID> bookingIdsWithFollowUp) {

        boolean closed = PatientListTab.closedStatuses().contains(booking.getBookingStatus());
        boolean hasFollowUp = bookingIdsWithFollowUp.contains(booking.getId());

        if (statusTab == PatientListTab.ACTIVE) {
            return !closed || hasFollowUp;
        } else if (statusTab == PatientListTab.ALL) {
            return true;
        }
        else if(statusTab == PatientListTab.ALL){
            return true;
        }
        return closed && !hasFollowUp;
    }

    private Map<UUID, List<ConsultationTypeItemResponse>> loadConsultationTypes(
            List<AppointmentBooking> bookings) {
        Set<UUID> bookingIds = bookings.stream()
                .map(AppointmentBooking::getId)
                .collect(Collectors.toSet());

        List<AppointmentConsultationType> mappings =
                appointmentConsultationTypeRepository.findByBookingIdIn(bookingIds);

        Set<UUID> typeIds = mappings.stream()
                .map(AppointmentConsultationType::getConsultationTypeId)
                .collect(Collectors.toSet());

        Map<UUID, ConsultationTypeMaster> mastersById = consultationTypeMasterRepository
                .findByIdInAndDeletedFalse(typeIds)
                .stream()
                .collect(Collectors.toMap(ConsultationTypeMaster::getId, Function.identity()));

        return mappings.stream()
                .collect(Collectors.groupingBy(
                        AppointmentConsultationType::getBookingId,
                        Collectors.mapping(
                                mapping -> {
                                    ConsultationTypeMaster master =
                                            mastersById.get(mapping.getConsultationTypeId());
                                    if (master == null) {
                                        return ConsultationTypeItemResponse.builder()
                                                .id(mapping.getConsultationTypeId())
                                                .name(null)
                                                .build();
                                    }
                                    return consultationTypeMapper.toItem(master);
                                },
                                Collectors.toList())));
    }

    private List<ConsultationTypeItemResponse> saveConsultationTypes(
            UUID bookingId, List<UUID> consultationTypeIds) {

        List<UUID> distinctIds = consultationTypeIds.stream().distinct().toList();
        List<ConsultationTypeMaster> masters =
                consultationTypeMasterRepository.findByIdInAndDeletedFalse(distinctIds);

        if (masters.size() != distinctIds.size()) {
            throw new BadRequestException(Constants.INVALID_CONSULTATION_TYPE_IDS);
        }

        Map<UUID, ConsultationTypeMaster> byId = masters.stream()
                .collect(Collectors.toMap(ConsultationTypeMaster::getId, Function.identity()));

        List<ConsultationTypeItemResponse> items = new ArrayList<>();
        for (UUID typeId : distinctIds) {
            ConsultationTypeMaster master = byId.get(typeId);
            AppointmentConsultationType consultation = AppointmentConsultationType.builder()
                    .bookingId(bookingId)
                    .consultationTypeId(typeId)
                    .build();
            appointmentConsultationTypeRepository.save(consultation);
            items.add(consultationTypeMapper.toItem(master));
        }
        return items;
    }

    private List<ConsultationTypeItemResponse> resolveConsultationTypes(UUID bookingId) {
        List<AppointmentConsultationType> mappings =
                appointmentConsultationTypeRepository.findByBookingId(bookingId);
        if (mappings.isEmpty()) {
            return List.of();
        }

        Set<UUID> typeIds = mappings.stream()
                .map(AppointmentConsultationType::getConsultationTypeId)
                .collect(Collectors.toSet());

        Map<UUID, ConsultationTypeMaster> mastersById = consultationTypeMasterRepository
                .findByIdInAndDeletedFalse(typeIds)
                .stream()
                .collect(Collectors.toMap(ConsultationTypeMaster::getId, Function.identity()));

        return mappings.stream()
                .map(mapping -> {
                    ConsultationTypeMaster master = mastersById.get(mapping.getConsultationTypeId());
                    if (master == null) {
                        return ConsultationTypeItemResponse.builder()
                                .id(mapping.getConsultationTypeId())
                                .name(null)
                                .build();
                    }
                    return consultationTypeMapper.toItem(master);
                })
                .toList();
    }

    private Map<UUID, AppointmentAyurvedicAssessment> loadAssessments(List<AppointmentBooking> bookings) {
        Set<UUID> patientIds = bookings.stream()
                .map(AppointmentBooking::getPatientId)
                .collect(Collectors.toSet());

        return appointmentAyurvedicAssessmentRepository
                .findByPatientIdInAndDeletedFalse(patientIds)
                .stream()
                .collect(Collectors.toMap(
                        AppointmentAyurvedicAssessment::getPatientId,
                        Function.identity(),
                        (left, right) -> left));
    }

    private Map<UUID, String> loadDoshaNames(Collection<AppointmentAyurvedicAssessment> assessments) {
        Set<UUID> doshaIds = assessments.stream()
                .map(AppointmentAyurvedicAssessment::getDoshaId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());

        if (doshaIds.isEmpty()) {
            return Map.of();
        }

        Map<UUID, String> names = new HashMap<>();
        for (UUID doshaId : doshaIds) {
            doshaMasterRepository.findByIdAndDeletedFalse(doshaId)
                    .map(DoshaMaster::getName)
                    .ifPresent(name -> names.put(doshaId, name));
        }
        return names;
    }

    private Set<UUID> bookingIdsForVisitType(List<AppointmentBooking> bookings, String visitType) {
        Set<UUID> bookingIds = bookings.stream()
                .map(AppointmentBooking::getId)
                .collect(Collectors.toSet());
        List<AppointmentConsultationType> mappings =
                appointmentConsultationTypeRepository.findByBookingIdIn(bookingIds);

        Set<UUID> typeIds = mappings.stream()
                .map(AppointmentConsultationType::getConsultationTypeId)
                .collect(Collectors.toSet());
        Map<UUID, String> typeNames = consultationTypeMasterRepository
                .findByIdInAndDeletedFalse(typeIds)
                .stream()
                .collect(Collectors.toMap(ConsultationTypeMaster::getId,
                        master -> String.valueOf(master.getName()).toUpperCase(Locale.ROOT),
                        (left, right) -> left));

        boolean therapy = "THERAPY".equalsIgnoreCase(visitType.trim());
        Set<UUID> therapyBookingIds = mappings.stream()
                .filter(mapping -> {
                    String name = typeNames.get(mapping.getConsultationTypeId());
                    return name != null && name.contains("THERAPY");
                })
                .map(AppointmentConsultationType::getBookingId)
                .collect(Collectors.toSet());
        if (therapy) {
            return therapyBookingIds;
        }
        return bookingIds.stream()
                .filter(id -> !therapyBookingIds.contains(id))
                .collect(Collectors.toSet());
    }

    private boolean matchesPatientSearch(PatientSummaryResponse patient, String search) {
        if (!StringUtils.hasText(search)) {
            return true;
        }
        if (patient == null) {
            return false;
        }

        String term = search.trim().toLowerCase(Locale.ROOT).replace("#", "");
        return containsIgnoreCase(patient.getPatientCode(), term)
                || containsIgnoreCase(patient.getFullName(), term)
                || containsIgnoreCase(patient.getMobileNumber(), term);
    }

    private boolean containsIgnoreCase(String value, String term) {
        if (!StringUtils.hasText(value)) {
            return false;
        }
        return value.toLowerCase(Locale.ROOT).replace("#", "").contains(term);
    }

    private PatientSummaryResponse fetchPatientQuietly(UUID patientId) {
        try {
            return fetchPatient(patientId);
        } catch (Exception ex) {
            log.warn("Unable to load patient {}: {}", patientId, ex.getMessage());
            return null;
        }
    }

    private DoctorSummaryResponse fetchDoctorQuietly(UUID doctorId) {
        try {
            return fetchDoctor(doctorId);
        } catch (Exception ex) {
            log.warn("Unable to load doctor {}: {}", doctorId, ex.getMessage());
            return null;
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<AppointmentBookingResponse>> getAppointmentsByPatientId(
            UUID patientId, int page, int size) {

        log.info("Fetching appointments for patient id: {} page={} size={}", patientId, page, size);

        List<AppointmentBooking> appointments =
                appointmentBookingRepository.findByPatientId(patientId);

        if (appointments.isEmpty()) {
            throw new ResourceNotFoundException(AppMessages.NO_APPOINTMENTS_FOR_PATIENT + patientId);
        }

        PatientSummaryResponse patient = fetchPatientQuietly(patientId);

        List<AppointmentBookingResponse> responses = appointments.stream().map(appointment -> {

            DoctorSummaryResponse doctor =
                    fetchDoctorQuietly(appointment.getAssignedDoctorId());
            Integer therapyDuration = appointmentTherapyRepository.findSessionDurationByPatientId(appointment.getPatientId());
            String duration = therapyDuration != null ? therapyDuration.toString() : "No Therapy";

            AppointmentBookingResponse response =
                    appointmentBookingMapper.toResponse(appointment, patient, doctor);

            response.setTherapyDuration(duration);

            response.setConsultationTypes(resolveConsultationTypes(appointment.getId()));

            return response;

        }).toList();

        long total = responses.size();
        return ApiResponse.success(
                AppMessages.APPOINTMENTS_FETCHED,
                PagedResponse.of(PageRequests.slice(responses, page, size), page, size, total));
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<AppointmentBookingResponse>> getAppointments(
            BookingStatus bookingStatus, int page, int size) {

        log.info("Listing appointments status={} page={} size={}",
                bookingStatus == null ? "ALL" : bookingStatus, page, size);

        Page<AppointmentBooking> result = appointmentBookingRepository.findTablePageByOptionalStatus(
                bookingStatus,
                PageRequests.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt")));

        if (result.isEmpty()) {
            return ApiResponse.success(
                    AppMessages.NO_APPOINTMENTS_AVAILABLE,
                    PagedResponse.of(result.map(this::toResponse)));
        }

        return ApiResponse.success(
                AppMessages.APPOINTMENTS_FETCHED,
                PagedResponse.of(result.map(this::toResponse)));
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<AppointmentBookingResponse>> getAppointmentsByBookingStatus(
            BookingStatus bookingStatus, String search, String visitType, LocalDate registrationDate,
            UUID doctorId, int page, int size) {

        log.info("Fetching appointments for booking status: {} search={} visitType={} date={} doctorId={} page={} size={}",
                bookingStatus == null ? "ALL" : bookingStatus, search, visitType,
                registrationDate, doctorId, page, size);

        List<AppointmentBooking> bookings = appointmentBookingRepository
                .findAllByOptionalStatusAndDeletedFalseOrderByCreatedAtDesc(
                        bookingStatus == BookingStatus.SCHEDULED ? null : bookingStatus);

        if (bookingStatus == BookingStatus.SCHEDULED) {
            // RESCHEDULED appointments are shown as "Scheduled" in the UI.
            bookings = bookings.stream()
                    .filter(booking -> booking.getBookingStatus() == BookingStatus.SCHEDULED
                            || booking.getBookingStatus() == BookingStatus.RESCHEDULED)
                    .toList();
        }

        if (registrationDate != null) {
            bookings = bookings.stream()
                    .filter(booking -> registrationDate.equals(booking.getRegistrationDate()))
                    .toList();
        }

        if (doctorId != null) {
            bookings = bookings.stream()
                    .filter(booking -> doctorId.equals(booking.getAssignedDoctorId()))
                    .toList();
        }

        if (StringUtils.hasText(visitType) && !bookings.isEmpty()) {
            Set<UUID> bookingIdsForVisitType = bookingIdsForVisitType(bookings, visitType);
            bookings = bookings.stream()
                    .filter(booking -> bookingIdsForVisitType.contains(booking.getId()))
                    .toList();
        }

        if (StringUtils.hasText(search)) {
            bookings = bookings.stream()
                    .filter(booking -> matchesPatientSearch(fetchPatientQuietly(booking.getPatientId()), search))
                    .toList();
        }

        if (bookings.isEmpty()) {
            log.info("No appointments available for status: {}",
                    bookingStatus == null ? "ALL" : bookingStatus);
            return ApiResponse.success(
                    AppMessages.NO_APPOINTMENTS_AVAILABLE,
                    PagedResponse.of(List.of(), page, size, 0));
        }

        long total = bookings.size();
        List<AppointmentBookingResponse> pageItems = PageRequests.slice(bookings, page, size)
                .stream()
                .map(this::toResponse)
                .toList();

        log.info("Fetched {} appointments successfully", total);
        return ApiResponse.success(
                AppMessages.APPOINTMENTS_FETCHED,
                PagedResponse.of(pageItems, page, size, total));
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<AppointmentBookingResponse>> getAppointmentsByDate(
            LocalDate registrationDate, int page, int size) {

        log.info("Fetching appointments for date: {} page={} size={}", registrationDate, page, size);

        List<AppointmentBooking> appointments =
                appointmentBookingRepository.findByRegistrationDateAndDeletedFalse(registrationDate);

        if (appointments.isEmpty()) {
            throw new ResourceNotFoundException(AppMessages.NO_APPOINTMENTS_FOR_DATE + registrationDate);
        }

        List<AppointmentBookingResponse> responses = appointments.stream()
                .map(this::toResponse)
                .toList();

        long total = responses.size();
        return ApiResponse.success(
                AppMessages.APPOINTMENTS_FETCHED,
                PagedResponse.of(PageRequests.slice(responses, page, size), page, size, total));
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<AppointmentStatsResponse> getAppointmentStats(DashboardPeriod period, UUID doctorId) {

        DashboardPeriod effectivePeriod = period == null ? DashboardPeriod.MONTHLY : period;
        LocalDate[] range = effectivePeriod.range();
        LocalDate periodStart = range[0];
        LocalDate periodEnd = range[1];
        LocalDate today = LocalDate.now();

        log.info("Fetching appointment stats for period {} ({} to {}), date {}, doctorId={}",
                effectivePeriod, periodStart, periodEnd, today, doctorId);

        long currentMonthCount = appointmentBookingRepository.countStatsBetweenExcluding(
                periodStart, periodEnd, BookingStatus.CANCELLED, doctorId);

        long completedCount = appointmentBookingRepository.countStatsBetweenWithStatus(
                periodStart, periodEnd, BookingStatus.COMPLETED, doctorId);

        long ongoingCount = currentMonthCount - completedCount;
        if (ongoingCount < 0) {
            ongoingCount = 0;
        }

        long todayCount = appointmentBookingRepository.countStatsOnDateExcluding(
                today, BookingStatus.CANCELLED, doctorId);

        AppointmentStatsResponse stats = AppointmentStatsResponse.builder()
                .currentMonthAppointmentCount(currentMonthCount)
                .completedCount(completedCount)
                .ongoingCount(ongoingCount)
                .todayAppointmentCount(todayCount)
                .build();

        return ApiResponse.success(AppMessages.APPOINTMENT_STATS_FETCHED, stats);
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<AppointmentBookingResponse>> getCancelledAppointments(
            int page, int size) {

        log.info("Fetching cancelled appointments with patient details page={} size={}", page, size);

        List<AppointmentBooking> appointments =
                appointmentBookingRepository.findByBookingStatusAndDeletedFalse(
                        BookingStatus.CANCELLED);

        List<AppointmentBookingResponse> responses = appointments.stream()
                .map(this::toResponse)
                .toList();

        long total = responses.size();
        return ApiResponse.success(
                AppMessages.CANCELLED_APPOINTMENTS_FETCHED,
                PagedResponse.of(PageRequests.slice(responses, page, size), page, size, total));
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<PagedResponse<AppointmentBookingResponse>> getTodayAppointmentsByConsultationType(
            UUID consultationTypeId, int page, int size) {

        LocalDate today = LocalDate.now();
        log.info("Fetching today's appointments for consultation type: {} page={} size={}",
                consultationTypeId, page, size);

        consultationTypeMasterRepository.findByIdAndDeletedFalse(consultationTypeId)
                .orElseThrow(() -> new ResourceNotFoundException(Constants.CONSULTATION_TYPE_NOT_FOUND));

        List<AppointmentBooking> appointments =
                appointmentBookingRepository.findByDateAndConsultationType(
                        today, consultationTypeId, BookingStatus.CANCELLED);

        List<AppointmentBookingResponse> responses = appointments.stream()
                .map(this::toResponse)
                .toList();

        long total = responses.size();
        return ApiResponse.success(
                AppMessages.TODAY_APPOINTMENTS_BY_CONSULTATION_TYPE_FETCHED + consultationTypeId + ".",
                PagedResponse.of(PageRequests.slice(responses, page, size), page, size, total));
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<DoctorTodayScheduleResponse> getDoctorTodaySchedule(
            UUID doctorId, int page, int size) {
        LocalDate today = LocalDate.now();
        log.info("Fetching today's schedule for doctor {} on {} (page={}, size={})",
                doctorId, today, page, size);

        // Ensure doctor exists
        fetchDoctor(doctorId);

        PageRequest pageable = toPageRequest(page, size);
        Page<AppointmentBooking> appointmentsPage =
                appointmentBookingRepository.findByDoctorAndDateExcludingCancelled(
                        doctorId, today, BookingStatus.CANCELLED, pageable);

        List<DoctorTodayScheduleResponse.DoctorTodayAppointmentResponse> appointments =
                appointmentsPage.getContent().stream()
                .map(this::toDoctorTodayAppointment)
                .toList();

        DoctorTodayScheduleResponse response = DoctorTodayScheduleResponse.builder()
                .doctorId(doctorId)
                .date(today)
                .totalAppointments(appointmentsPage.getTotalElements())
                .page(appointmentsPage.getNumber())
                .size(appointmentsPage.getSize())
                .totalPages(appointmentsPage.getTotalPages())
                .appointments(appointments)
                .build();

        return ApiResponse.success(AppMessages.DOCTOR_TODAY_APPOINTMENTS_FETCHED, response);
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<DoctorTodayScheduleResponse> getTodayAppointments(int page, int size) {
        LocalDate today = LocalDate.now();
        log.info("Fetching today's appointments for all doctors on {} (page={}, size={})",
                today, page, size);

        PageRequest pageable = toPageRequest(page, size);
        Page<AppointmentBooking> appointmentsPage =
                appointmentBookingRepository.findTodaySchedule(
                        today, BookingStatus.CANCELLED, null, pageable);

        List<DoctorTodayScheduleResponse.DoctorTodayAppointmentResponse> appointments =
                appointmentsPage.getContent().stream()
                .map(this::toDoctorTodayAppointment)
                .toList();

        DoctorTodayScheduleResponse response = DoctorTodayScheduleResponse.builder()
                .doctorId(null)
                .date(today)
                .totalAppointments(appointmentsPage.getTotalElements())
                .page(appointmentsPage.getNumber())
                .size(appointmentsPage.getSize())
                .totalPages(appointmentsPage.getTotalPages())
                .appointments(appointments)
                .build();

        log.info("Fetched {} today's appointments (page {} of {})",
                appointments.size(), response.getPage() + 1, response.getTotalPages());
        return ApiResponse.success(AppMessages.TODAY_APPOINTMENTS_FETCHED, response);
    }

    private DoctorTodayScheduleResponse.DoctorTodayAppointmentResponse toDoctorTodayAppointment(
            AppointmentBooking appointment) {
        PatientSummaryResponse patient = fetchPatientQuietly(appointment.getPatientId());
        List<ConsultationTypeItemResponse> consultationTypes =
                resolveConsultationTypes(appointment.getId());

        return DoctorTodayScheduleResponse.DoctorTodayAppointmentResponse.builder()
                .bookingId(appointment.getId())
                .assignedDoctorId(appointment.getAssignedDoctorId())
                .slotTime(appointment.getSlotTime())
                .bookingTime(resolveBookingDateTime(appointment))
                .bookingStatus(appointment.getBookingStatus())
                .patientId(appointment.getPatientId())
                .patientName(patient != null ? patient.getFullName() : null)
                .patientMobileNumber(patient != null ? patient.getMobileNumber() : null)
                .consultationTypes(consultationTypes)
                .build();
    }

    private PageRequest toPageRequest(int page, int size) {
        int safePage = Math.max(page, 0);
        int safeSize = size <= 0 ? 20 : Math.min(size, 100);
        return PageRequest.of(safePage, safeSize);
    }

    @Override
    @Transactional(readOnly = true)
    public ApiResponse<DashboardTodaysScheduleResponse> getDashboardTodaysSchedule(UUID doctorId) {
        LocalDate today = LocalDate.now();
        ZonedDateTime indiaDateTime = ZonedDateTime.now(ZoneId.of(INDIA));
        log.info("Fetching dashboard today's schedule for date {}, doctorId={}", today, doctorId);

        if (doctorId != null) {
            fetchDoctor(doctorId);
        }

        List<AppointmentBooking> todayAppointments =
                appointmentBookingRepository.findTodaySchedule(today, BookingStatus.CANCELLED, doctorId);

        AppointmentBooking ongoing = todayAppointments.stream()
                .filter(a -> a.getBookingStatus() == BookingStatus.IN_CONSULTATION)
                .findFirst()
                .orElse(null);

        AppointmentBooking next = todayAppointments.stream()
                .filter(a -> a.getBookingStatus() == BookingStatus.SCHEDULED
                        || a.getBookingStatus() == BookingStatus.RESCHEDULED)
                .filter(a -> ongoing == null || !a.getId().equals(ongoing.getId()))
                .min(Comparator.comparing(AppointmentBooking::getCreatedAt,
                        Comparator.nullsLast(Comparator.naturalOrder())))
                .orElse(null);

        long remainingToday = todayAppointments.stream()
                .filter(a -> a.getBookingStatus() == BookingStatus.SCHEDULED
                        || a.getBookingStatus() == BookingStatus.RESCHEDULED
                        || a.getBookingStatus() == BookingStatus.IN_CONSULTATION)
                .count();

        DashboardTodaysScheduleResponse response = DashboardTodaysScheduleResponse.builder()
                .date(today)
                .currentDateTime(LocalDateTime.now())
                .indianTimezoneOffset(indiaDateTime.getOffset())
                .ongoingAppointment(ongoing != null ? toScheduleItem(ongoing) : null)
                .nextAppointment(next != null ? toScheduleItem(next) : null)
                .remainingToday(remainingToday)
                .build();

        return ApiResponse.success(AppMessages.DASHBOARD_TODAY_SCHEDULE_FETCHED, response);
    }

    private DashboardTodaysScheduleResponse.ScheduleItemResponse toScheduleItem(AppointmentBooking appointment) {
        PatientSummaryResponse patient = fetchPatientQuietly(appointment.getPatientId());
        return DashboardTodaysScheduleResponse.ScheduleItemResponse.builder()
                .bookingId(appointment.getId())
                .patientId(appointment.getPatientId())
                .patientName(patient != null ? patient.getFullName() : null)
                .serviceType(resolveServiceType(appointment))
                .bookingStatus(appointment.getBookingStatus())
                .build();
    }

    private String resolveServiceType(AppointmentBooking appointment) {
        String categoryName = resolveTreatmentCategoryName(appointment.getPatientId());
        List<String> consultationTypes =
                resolveConsultationTypes(appointment.getId()).stream()
                        .map(ConsultationTypeItemResponse::getName)
                        .filter(StringUtils::hasText)
                        .map(this::formatConsultationTypeName)
                        .toList();

        if (StringUtils.hasText(categoryName) && !consultationTypes.isEmpty()) {
            return categoryName + " " + consultationTypes.get(0);
        }
        if (StringUtils.hasText(categoryName)) {
            return categoryName;
        }
        if (!consultationTypes.isEmpty()) {
            return String.join(" / ", consultationTypes);
        }
        return null;
    }

    private String resolveTreatmentCategoryName(UUID patientId) {
        List<AppointmentTherapy> therapies = appointmentTherapyRepository.findAllByPatientId(patientId);
        if (therapies == null || therapies.isEmpty()) {
            return null;
        }

        return therapies.stream()
                .filter(t -> !Boolean.TRUE.equals(t.getDeleted()))
                .sorted(Comparator.comparing(AppointmentTherapy::getCreatedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .map(AppointmentTherapy::getTreatmentCategoryId)
                .map(treatmentCategoryRepository::findById)
                .filter(java.util.Optional::isPresent)
                .map(java.util.Optional::get)
                .map(TreatmentCategoryMaster::getCategoryName)
                .filter(StringUtils::hasText)
                .findFirst()
                .orElse(null);
    }

    private String formatConsultationTypeName(String name) {
        if (!StringUtils.hasText(name)) {
            return null;
        }
        String lower = name.toLowerCase(Locale.ROOT).replace('_', ' ');
        return Character.toUpperCase(lower.charAt(0)) + lower.substring(1);
    }

    @Override
    public ApiResponse<AppointmentBookingResponse> rescheduleAppointment(
            UUID bookingId, RescheduleAppointmentBookingRequest request) {

        log.info("Rescheduling appointment with id: {}", bookingId);

        AppointmentBooking appointment = findActiveBooking(bookingId);

        BookingStatus currentStatus = appointment.getBookingStatus();
        // Allow SCHEDULED, RESCHEDULED, and CANCELLED → becomes RESCHEDULED (active again).
        if (currentStatus == BookingStatus.COMPLETED
                || currentStatus == BookingStatus.IN_CONSULTATION) {
            throw new BadRequestException(
                    AppMessages.APPOINTMENT_CANNOT_RESCHEDULE_FROM_STATUS + currentStatus);
        }

        UUID patientId = request.getPatientId() != null
                ? request.getPatientId()
                : appointment.getPatientId();
        if (!appointment.getPatientId().equals(patientId)) {
            throw new BadRequestException(AppMessages.PATIENT_ID_MISMATCH);
        }

        UUID doctorId = request.getAssignedDoctorId() != null
                ? request.getAssignedDoctorId()
                : appointment.getAssignedDoctorId();

        PatientSummaryResponse patient = fetchPatient(patientId);
        DoctorSummaryResponse doctor = fetchDoctor(doctorId);

        ensureDoctorSlotAvailable(
                doctorId,
                request.getRegistrationDate(),
                request.getSlotTime(),
                bookingId);

        appointment.setRegistrationDate(request.getRegistrationDate());
        appointment.setSlotTime(request.getSlotTime());
        appointment.setAssignedDoctorId(doctorId);
        appointment.setBookingStatus(BookingStatus.RESCHEDULED);

        AppointmentBooking saved = appointmentBookingRepository.save(appointment);

        List<ConsultationTypeItemResponse> consultationTypes;
        if (request.getConsultationTypeIds() != null && !request.getConsultationTypeIds().isEmpty()) {
            appointmentConsultationTypeRepository.deleteByBookingId(saved.getId());
            consultationTypes = saveConsultationTypes(saved.getId(), request.getConsultationTypeIds());
        } else {
            consultationTypes = loadConsultationTypes(List.of(saved))
                    .getOrDefault(saved.getId(), List.of());
        }

        AppointmentBookingResponse response =
                appointmentBookingMapper.toResponse(saved, patient, doctor);
        response.setConsultationTypes(consultationTypes);

        log.info("Appointment {} rescheduled successfully. Previous status: {}, new status: RESCHEDULED",
                bookingId, currentStatus);

        emailAppointmentRescheduled(patient, doctor, saved);

        return ApiResponse.success(AppMessages.APPOINTMENT_RESCHEDULED, response);
    }

    @Override
    public ApiResponse<AppointmentBookingResponse> cancelAppointment(UUID bookingId) {
        log.info("Cancelling appointment with id: {}", bookingId);

        AppointmentBooking appointment = findActiveBooking(bookingId);
        validateCancellable(appointment);

        appointment.setBookingStatus(BookingStatus.CANCELLED);
        AppointmentBooking saved = appointmentBookingRepository.save(appointment);

        activityLogPublisher.record(
                "Appointments",
                ActivityActionType.UPDATED,
                "Appointment " + bookingId,
                null,
                "CANCELLED");

        AppointmentBookingResponse response = toResponse(saved);
        emailAppointmentCancelled(response);

        return ApiResponse.success(AppMessages.APPOINTMENT_CANCELLED, response);
    }

    @Override
    public ApiResponse<Void> deleteAppointment(UUID bookingId) {
        log.info("Deleting (soft) appointment with id: {}", bookingId);

        AppointmentBooking appointment = findActiveBooking(bookingId);
        validateCancellable(appointment);

        appointment.setBookingStatus(BookingStatus.CANCELLED);
        appointment.setDeleted(true);
        appointmentBookingRepository.save(appointment);

        activityLogPublisher.record(
                "Appointments",
                ActivityActionType.DELETED,
                "Appointment " + bookingId);

        return ApiResponse.success(AppMessages.APPOINTMENT_DELETED, null);
    }

    @Override
    public ApiResponse<AppointmentBookingResponse> markInConsultation(UUID bookingId) {
        log.info("Marking appointment as in-consultation. id: {}", bookingId);

        AppointmentBooking appointment = findActiveBooking(bookingId);

        BookingStatus currentStatus = appointment.getBookingStatus();
        if (currentStatus != BookingStatus.SCHEDULED
                && currentStatus != BookingStatus.RESCHEDULED) {
            throw new BadRequestException(
                    AppMessages.APPOINTMENT_IN_CONSULTATION_INVALID_STATUS + currentStatus);
        }

        appointment.setBookingStatus(BookingStatus.IN_CONSULTATION);
        AppointmentBooking saved = appointmentBookingRepository.save(appointment);

        return ApiResponse.success(AppMessages.APPOINTMENT_MARKED_IN_CONSULTATION, toResponse(saved));
    }

    @Override
    public ApiResponse<AppointmentBookingResponse> markCompleted(UUID bookingId) {
        log.info("Marking appointment as completed. id: {}", bookingId);

        AppointmentBooking appointment = findActiveBooking(bookingId);

        if (appointment.getBookingStatus() != BookingStatus.IN_CONSULTATION) {
            throw new BadRequestException(
                    AppMessages.APPOINTMENT_COMPLETED_INVALID_STATUS + appointment.getBookingStatus());
        }

        appointment.setBookingStatus(BookingStatus.COMPLETED);
        AppointmentBooking saved = appointmentBookingRepository.save(appointment);

        return ApiResponse.success(AppMessages.APPOINTMENT_MARKED_COMPLETED, toResponse(saved));
    }

    private void validateCancellable(AppointmentBooking appointment) {
        BookingStatus status = appointment.getBookingStatus();
        if (status == BookingStatus.CANCELLED) {
            throw new BadRequestException(AppMessages.APPOINTMENT_ALREADY_CANCELLED);
        }
        if (status == BookingStatus.COMPLETED) {
            throw new BadRequestException(AppMessages.COMPLETED_APPOINTMENTS_CANNOT_BE_CANCELLED);
        }
    }

    private AppointmentBooking findActiveBooking(UUID bookingId) {
        AppointmentBooking appointment = appointmentBookingRepository.findById(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        AppMessages.APPOINTMENT_NOT_FOUND_WITH_ID + bookingId));

        if (Boolean.TRUE.equals(appointment.getDeleted())) {
            throw new ResourceNotFoundException(
                    AppMessages.APPOINTMENT_NOT_FOUND_WITH_ID + bookingId);
        }

        return appointment;
    }

    private AppointmentBookingResponse toResponse(AppointmentBooking appointment) {
        PatientSummaryResponse patient = fetchPatientQuietly(appointment.getPatientId());
        DoctorSummaryResponse doctor = fetchDoctorQuietly(appointment.getAssignedDoctorId());

        AppointmentBookingResponse response =
                appointmentBookingMapper.toResponse(appointment, patient, doctor);

        response.setConsultationTypes(resolveConsultationTypes(appointment.getId()));
        return response;
    }

    private void ensureDoctorSlotAvailable(
            UUID doctorId,
            LocalDate registrationDate,
            java.time.LocalTime slotTime,
            UUID excludeBookingId) {

        boolean conflict = appointmentBookingRepository.existsDoctorSlotConflict(
                doctorId,
                registrationDate,
                slotTime,
                BookingStatus.CANCELLED,
                excludeBookingId);

        if (conflict) {
            throw new BadRequestException(AppMessages.DOCTOR_SLOT_ALREADY_BOOKED);
        }
    }

    private LocalDateTime resolveBookingDateTime(AppointmentBooking booking) {
        if (booking.getRegistrationDate() != null && booking.getSlotTime() != null) {
            return LocalDateTime.of(booking.getRegistrationDate(), booking.getSlotTime());
        }
        return booking.getCreatedAt();
    }

    private void emailAppointmentBooked(
            PatientSummaryResponse patient,
            DoctorSummaryResponse doctor,
            AppointmentBooking appointment) {
        if (patient == null || !StringUtils.hasText(patient.getEmail())) {
            return;
        }
        String name = patientDisplayName(patient);
        String doctorName = doctorDisplayName(doctor);
        String when = formatAppointmentWhen(appointment.getRegistrationDate(), appointment.getSlotTime());
        String body = """
                Hello %s,

                Your appointment has been booked.

                Date / time: %s
                Doctor: %s
                Patient ID: %s

                Please arrive a few minutes early. Contact the hospital if you need to reschedule.
                """.formatted(name, when, doctorName, nullToDash(patient.getPatientCode()));
        emailNotificationPublisher.sendEmail(
                patient.getEmail(),
                "Appointment booked — Ayurvedaa",
                body);
    }

    private void emailAppointmentRescheduled(
            PatientSummaryResponse patient,
            DoctorSummaryResponse doctor,
            AppointmentBooking appointment) {
        if (patient == null || !StringUtils.hasText(patient.getEmail())) {
            return;
        }
        String name = patientDisplayName(patient);
        String doctorName = doctorDisplayName(doctor);
        String when = formatAppointmentWhen(appointment.getRegistrationDate(), appointment.getSlotTime());
        String body = """
                Hello %s,

                Your appointment has been rescheduled.

                New date / time: %s
                Doctor: %s
                Patient ID: %s

                Please contact the hospital if this timing does not work for you.
                """.formatted(name, when, doctorName, nullToDash(patient.getPatientCode()));
        emailNotificationPublisher.sendEmail(
                patient.getEmail(),
                "Appointment rescheduled — Ayurvedaa",
                body);
    }

    private void emailAppointmentCancelled(AppointmentBookingResponse response) {
        if (response == null || response.getPatient() == null
                || !StringUtils.hasText(response.getPatient().getEmail())) {
            return;
        }
        PatientSummaryResponse patient = response.getPatient();
        String name = patientDisplayName(patient);
        String doctorName = doctorDisplayName(response.getAssignedDoctor());
        String when = formatAppointmentWhen(response.getRegistrationDate(), response.getSlotTime());
        String body = """
                Hello %s,

                Your appointment has been cancelled.

                Was scheduled: %s
                Doctor: %s
                Patient ID: %s

                Contact the hospital to book a new slot if needed.
                """.formatted(name, when, doctorName, nullToDash(patient.getPatientCode()));
        emailNotificationPublisher.sendEmail(
                patient.getEmail(),
                "Appointment cancelled — Ayurvedaa",
                body);
    }

    private static String patientDisplayName(PatientSummaryResponse patient) {
        if (patient == null) {
            return "Patient";
        }
        return StringUtils.hasText(patient.getFullName()) ? patient.getFullName().trim() : "Patient";
    }

    private static String doctorDisplayName(DoctorSummaryResponse doctor) {
        if (doctor == null || !StringUtils.hasText(doctor.getName())) {
            return "your doctor";
        }
        return doctor.getName().trim();
    }

    private static String formatAppointmentWhen(LocalDate date, LocalTime time) {
        if (date == null && time == null) {
            return "to be confirmed";
        }
        if (date != null && time != null) {
            return date + " at " + time;
        }
        return date != null ? date.toString() : String.valueOf(time);
    }

    private static String nullToDash(String value) {
        return StringUtils.hasText(value) ? value.trim() : "-";
    }

    private PatientSummaryResponse fetchPatient(UUID patientId) {
        try {
            ApiResponse<PatientSummaryResponse> patientResponse = patientServiceClient.getPatientById(patientId);
            if (patientResponse == null || !patientResponse.isSuccess() || patientResponse.getData() == null) {
                throw new ResourceNotFoundException(AppConstants.PATIENT_NOT_FOUND_WITH_ID + patientId);
            }
            return patientResponse.getData();
        } catch (ResourceNotFoundException ex) {
            throw ex;
        } catch (feign.FeignException.NotFound ex) {
            throw new ResourceNotFoundException(AppConstants.PATIENT_NOT_FOUND_WITH_ID + patientId);
        }
    }

    private DoctorSummaryResponse fetchDoctor(UUID doctorId) {
        try {
            ApiResponse<DoctorSummaryResponse> doctorResponse = doctorServiceClient.getDoctorById(doctorId);
            if (doctorResponse == null || !doctorResponse.isSuccess() || doctorResponse.getData() == null) {
                throw new ResourceNotFoundException(AppConstants.DOCTOR_NOT_FOUND_WITH_ID + doctorId);
            }
            return doctorResponse.getData();
        } catch (ResourceNotFoundException ex) {
            throw ex;
        } catch (feign.FeignException.NotFound ex) {
            throw new ResourceNotFoundException(AppConstants.DOCTOR_NOT_FOUND_WITH_ID + doctorId);
        }
    }


}
