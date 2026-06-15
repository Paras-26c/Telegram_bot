package com.example.telegram.repository;

import com.example.telegram.entity.Otp;
import com.example.telegram.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface OtpRepository extends JpaRepository<Otp, Long> {

    // latest OTP for user
    Optional<Otp> findTopByClientIdOrderByIdDesc(Long clientId);
    void deleteByClientId(Long clientId);
}