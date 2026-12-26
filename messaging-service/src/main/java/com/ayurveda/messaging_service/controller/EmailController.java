package com.ayurveda.messaging_service.controller;

import com.ayurveda.messaging_service.dto.SendEmailRequestDto;
import com.ayurveda.messaging_service.service.EmailService;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("api/v1/message/email")
@Slf4j
public class EmailController {

    @Autowired
    EmailService emailService;

    @PostMapping
    public boolean sendEmail(@Valid @RequestBody SendEmailRequestDto requestDto){
        log.info("Request received to send e-mail to {}", requestDto.getRecipientList());
        return emailService.sendEmail(requestDto);
    }
}
