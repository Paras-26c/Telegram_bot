package com.example.telegram.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "Telegram_users")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class User {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(unique = true)
    private Long chatId;
    private String email;
    private Boolean emailVerified = false;
    private LocalDateTime createdAt = LocalDateTime.now();
    private Long clientId;
    private Long companyId;
    private Long botId;
}