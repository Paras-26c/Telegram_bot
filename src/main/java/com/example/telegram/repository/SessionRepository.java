package com.example.telegram.repository;

import com.example.telegram.entity.Session;
import com.example.telegram.entity.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface SessionRepository extends JpaRepository<Session, Long> {

    // latest session for user
    Optional<Session> findTopByClientIdOrderByIdDesc(Long clientId);
    void deleteByClientId(Long clientId);
}