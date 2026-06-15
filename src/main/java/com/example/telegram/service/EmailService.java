package com.example.telegram.service;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

@Service
public class EmailService {

    @Autowired
    private JavaMailSender mailSender;

    public void sendOtp(String email,String otp){

        SimpleMailMessage message=new SimpleMailMessage();
        message.setTo(email);
        message.setSubject("Telegram Bot Email Verification");
        message.setText("Your OTP: "+otp+"\nValid for 1 minute.");
        mailSender.send(message);
    }

}