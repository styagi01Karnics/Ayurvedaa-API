package com.ayurveda.messaging_service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class SendEmailRequestDto {

    @NotEmpty(message = "At least one destination email is required")
    private List<@NotBlank @Email String> recipientList;

    private List<@NotBlank @Email String> ccList;


    private List<@NotBlank @Email String> bccList;

    @NotNull(message = "Email must contain a subject")
    @Size(max = 100)
    private String subject;

    private String body;

}
