package com.example.telegram.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "otp")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Otp {   // ✅🔥 THIS WAS MISSING

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String otp;

    private LocalDateTime otpExpiry;

    private Integer otpAttempts = 0;

    @Column(name = "client_id")
    private Long clientId;
}