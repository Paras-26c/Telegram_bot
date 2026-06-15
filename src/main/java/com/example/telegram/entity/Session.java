package com.example.telegram.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "session")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Session {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private LocalDateTime sessionStart;

    private LocalDateTime sessionExpiry;

    private LocalDateTime bannedUntil;

    @Column(name = "client_id")
    private Long clientId;
}