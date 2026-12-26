package com.ayurveda.messaging_service.service;

import com.ayurveda.messaging_service.dto.SendEmailRequestDto;

public interface EmailService {

    boolean sendEmail(SendEmailRequestDto requestDto);
}
