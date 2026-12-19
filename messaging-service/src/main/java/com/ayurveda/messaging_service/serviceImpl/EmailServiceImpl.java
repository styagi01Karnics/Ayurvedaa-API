package com.ayurveda.messaging_service.serviceImpl;

import com.ayurveda.messaging_service.dto.SendEmailRequestDto;
import com.ayurveda.messaging_service.service.EmailService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
@Slf4j
public class EmailServiceImpl implements EmailService {

    @Autowired
    JavaMailSender javaMailSender;

    @Value("${spring.mail.username}")
    String from;

    @Override
    public boolean sendEmail(SendEmailRequestDto requestDto){
        SimpleMailMessage message = new SimpleMailMessage();

        message.setFrom(from);
        message.setTo(requestDto.getRecipientList().toArray(new String[0]));
        if(requestDto.getCcList() != null){
            message.setCc(requestDto.getCcList().toArray(new String[0]));
        }
        if(requestDto.getBccList() != null){
            message.setBcc(requestDto.getBccList().toArray(new String[0]));
        }
        message.setSubject(requestDto.getSubject());
        message.setText(requestDto.getBody());
        try{
            javaMailSender.send(message);
            return true;
        }
        catch (Exception ex){
            log.error("Some error occurred.\n");
            log.info(ex.toString());
            return false;
        }
    }
}
