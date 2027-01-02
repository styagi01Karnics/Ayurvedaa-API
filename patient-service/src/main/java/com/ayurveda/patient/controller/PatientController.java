package com.ayurveda.patient.controller;

import com.ayurveda.common.ApiResponse;
import com.ayurveda.common.DashboardPeriod;
import com.ayurveda.patient.dto.request.CreatePatientRequest;
import com.ayurveda.patient.dto.request.UpdatePatientEmailRequest;
import com.ayurveda.patient.dto.response.PatientCountResponse;
import com.ayurveda.patient.dto.response.PatientResponse;
import com.ayurveda.patient.enums.PatientStatus;
import com.ayurveda.patient.service.PatientService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@Slf4j
@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/patients")
@Tag(name = "Patient Management", description = "Patient Management APIs")
public class PatientController {

    private final PatientService patientService;

    @Operation(summary = "Create Patient")
    @PostMapping("/create-patient")
    public ResponseEntity<ApiResponse<PatientResponse>> createPatient(
            @Valid @RequestBody CreatePatientRequest request) {

        log.info("Received request to create patient.");

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(patientService.createPatient(request));
    }

    @Operation(summary = "Get Patient By ID")
    @GetMapping("/get-patient/{patientId}")
    public ResponseEntity<ApiResponse<PatientResponse>> getPatientById(
            @PathVariable UUID patientId) {

        log.info("Received request to fetch patient: {}", patientId);

        return ResponseEntity.ok(patientService.getPatientById(patientId));
    }

    @Operation(
            summary = "Get All Patients (paginated)",
            description = "Query params: page (default 0), size (default 20, max 100).")
    @GetMapping("/get-all-patients")
    public ResponseEntity<?> getAllPatients(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, @RequestParam PatientStatus status) {

        if (page < 0) {
            return ResponseEntity.badRequest().body("Page index must not be less than zero.");
        }

        if (size <= 0) {
            return ResponseEntity.badRequest().body("Page size must be greater than zero.");
        }

        if (size > 100) {
            return ResponseEntity.badRequest().body("Page size must not exceed 100.");
        }

        log.info("Received request to fetch patients page={}, size={}", page, size);

        return ResponseEntity.ok(patientService.getAllPatients(page, size, status));
    }

    @Operation(summary = "Get Patient Counts")
    @GetMapping("/get-patient-count")
    public ResponseEntity<ApiResponse<PatientCountResponse>> getTotalPatientCount(
            @RequestParam(required = false) DashboardPeriod period) {

        log.info("Received request to fetch patient counts. period={}", period);

        return ResponseEntity.ok(patientService.getTotalPatientCount(period));
    }

    @Operation(
            summary = "Update Patient Email",
            description = "Updates the email address of a patient by patient ID.")
    @PutMapping("/update-patient-email/{patientId}")
    public ResponseEntity<ApiResponse<PatientResponse>> updatePatientEmail(
            @PathVariable UUID patientId,
            @Valid @RequestBody UpdatePatientEmailRequest request) {

        log.info("Received request to update email for patient: {}", patientId);

        return ResponseEntity.ok(patientService.updatePatientEmail(patientId, request));
    }

    @Operation(
            summary = "Delete Patient",
            description = "Soft delete patient by patient ID."
    )
    @DeleteMapping("/delete-patient/{patientId}")
    public ResponseEntity<ApiResponse<Void>> deletePatient(
            @PathVariable UUID patientId) {

        log.info("Received request to delete patient. Patient ID: {}", patientId);

        return ResponseEntity.ok(
                patientService.deletePatient(patientId)
        );
    }

}
