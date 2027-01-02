package com.ayurveda.appointment.client;

import java.util.UUID;

import com.ayurveda.common.dto.PagedResponse;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;

import com.ayurveda.appointment.dto.request.CreatePatientClientRequest;
import com.ayurveda.appointment.dto.response.MonthlyNewPatientsClientResponse;
import com.ayurveda.appointment.dto.response.PatientSummaryResponse;
import com.ayurveda.common.ApiResponse;

@FeignClient(name = "patient-service", url = "${services.patient.url}")
public interface PatientServiceClient {

    @PostMapping("/api/v1/patients/create-patient")
    ApiResponse<PatientSummaryResponse> createPatient(@RequestBody CreatePatientClientRequest request);

    @GetMapping("/api/v1/patients/get-patient/{patientId}")
    ApiResponse<PatientSummaryResponse> getPatientById(@PathVariable("patientId") UUID patientId);

    @GetMapping("/api/v1/dashboard/new-patients-by-month")
    ApiResponse<MonthlyNewPatientsClientResponse> getNewPatientsByMonth(
            @RequestParam(value = "year", required = false) Integer year);

    @GetMapping("/api/v1/patients/get-all-patients")
    ApiResponse<PagedResponse<PatientSummaryResponse>> getAllPatients(@RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size, @RequestParam String status);

}
